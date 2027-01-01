// The only allowed network is the disposable TLS relay on IPv4 loopback.
// Hosts and mobile endpoints have separate identities. No production ALPN.

use iroh::{
    EndpointAddr, SecretKey,
    dns::{BoxIter, DnsError, DnsResolver, Resolver, TxtRecordData},
};
use std::{
    future::Future,
    io::Read,
    net::{Ipv4Addr, Ipv6Addr},
    pin::Pin,
    time::Duration,
};
#[derive(Clone, Debug)]
struct Local;
type Lookup<T> = Pin<Box<dyn Future<Output = Result<BoxIter<T>, DnsError>> + Send>>;
fn reply<T: Send + 'static>(values: Vec<T>) -> Lookup<T> {
    let it: BoxIter<T> = Box::new(values.into_iter());
    Box::pin(async move { Ok(it) })
}
impl Resolver for Local {
    fn lookup_ipv4(&self, _: String) -> Lookup<Ipv4Addr> {
        reply(vec![Ipv4Addr::LOCALHOST])
    }
    fn lookup_ipv6(&self, _: String) -> Lookup<Ipv6Addr> {
        reply(vec![])
    }
    fn lookup_txt(&self, _: String) -> Lookup<TxtRecordData> {
        reply(vec![])
    }
    fn clear_cache(&self) {}
    fn reset(&self) -> Box<dyn Resolver> {
        Box::new(Local)
    }
}

use std::io::{BufRead, Write};
const ALPN: &[u8] = b"codex-lan/lab/1";

fn emit(line: &str) -> anyhow::Result<()> {
    anyhow::ensure!(!line.contains(['\n', '\r']));
    writeln!(std::io::stdout(), "{line}")?;
    std::io::stdout().flush()?;
    Ok(())
}

#[tokio::main(worker_threads = 2)]
async fn main() -> anyhow::Result<()> {
    let profile = std::env::var("CODEX_LAN_RELAY_PROFILE")?;
    let url = profile.lines().next().unwrap_or_default();
    let port: u16 = url
        .strip_prefix("https://peer.invalid:")
        .unwrap_or_default()
        .parse()?;
    anyhow::ensure!(port > 1024);
    let mut input = std::io::stdin().lock();
    let mut endpoints = Vec::new();
    for _ in 0..4 {
        let mut seed = [0; 32];
        input.read_exact(&mut seed)?;
        let ep = codex_iroh::builder(&profile)?
            .clear_ip_transports()
            .dns_resolver(DnsResolver::custom(Local))
            .secret_key(SecretKey::from_bytes(&seed))
            .alpns(vec![ALPN.to_vec()])
            .bind()
            .await?;
        endpoints.push(ep);
    }
    for ep in &endpoints {
        tokio::time::timeout(Duration::from_secs(12), ep.online()).await?;
        if std::env::args().nth(1).as_deref() == Some("--audit") {
            emit("online")?;
        }
    }
    emit("ready")?;
    // The local harness submits one transaction at a time. Both request and
    // response must cross a verified relay path, including after reconnects.
    let mut lines = input.lines();
    while let Some(line) = lines.next() {
        let line = line?;
        let mut parts = line.splitn(3, ' ');
        let h: usize = parts.next().unwrap_or_default().parse()?;
        let c: usize = parts.next().unwrap_or_default().parse()?;
        let data = parts.next().unwrap_or_default();
        anyhow::ensure!(h < 2 && (2..4).contains(&c) && data.len() <= 65536);
        let host = &endpoints[h];
        let client = &endpoints[c];
        let target = EndpointAddr::new(host.id()).with_relay_url(url.parse()?);
        let call = async {
            let conn = client.connect(target, ALPN).await?;
            anyhow::ensure!(conn.remote_id() == host.id());
            let (mut tx, mut rx) = conn.open_bi().await?;
            tx.write_all(data.as_bytes()).await?;
            tx.finish()?;
            let result = rx.read_to_end(65536).await?;
            anyhow::ensure!(conn.paths().iter().any(|p| p.is_selected() && p.is_relay()));
            emit(std::str::from_utf8(&result)?)
        };
        let serve = async {
            let conn = host
                .accept()
                .await
                .ok_or_else(|| anyhow::anyhow!("closed"))?
                .await?;
            anyhow::ensure!(conn.remote_id() == client.id());
            let (mut tx, mut rx) = conn.accept_bi().await?;
            let body = rx.read_to_end(65536).await?;
            emit(&format!(
                "{} {}",
                conn.remote_id(),
                std::str::from_utf8(&body)?
            ))?;
            let response = lines.next().ok_or_else(|| anyhow::anyhow!("closed"))??;
            tx.write_all(response.as_bytes()).await?;
            tx.finish()?;
            let _ = tx.stopped().await;
            anyhow::Ok(())
        };
        tokio::time::timeout(Duration::from_secs(15), async {
            tokio::try_join!(call, serve)
        })
        .await??;
    }
    for ep in endpoints {
        ep.close().await;
    }
    Ok(())
}
