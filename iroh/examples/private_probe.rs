// Test a private relay with two authorized endpoints. Read seeds from an
// anonymous pipe. Never log the identities or put credentials in argv.
use codex_iroh::ALPN;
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
#[tokio::main]
async fn main() -> anyhow::Result<()> {
    tokio::time::timeout(Duration::from_secs(30), probe()).await?
}
async fn probe() -> anyhow::Result<()> {
    let profile = std::env::var("CODEX_LAN_RELAY_PROFILE")?;
    let mut keys = [[0u8; 32]; 2];
    for k in &mut keys {
        std::io::stdin().read_exact(k)?;
    }
    let make = |k| -> anyhow::Result<_> {
        let mut b = codex_iroh::builder(&profile)?
            .clear_ip_transports()
            .secret_key(SecretKey::from_bytes(k))
            .alpns(vec![ALPN.to_vec()]);
        if std::env::args().any(|a| a == "--local-forward") {
            b = b.dns_resolver(DnsResolver::custom(Local));
        }
        Ok(b)
    };
    let server = make(&keys[0])?.bind().await?;
    let client = make(&keys[1])?.bind().await?;
    tokio::join!(server.online(), client.online());
    println!("both admitted");
    let addr =
        EndpointAddr::new(server.id()).with_relay_url(profile.lines().next().unwrap().parse()?);
    let response = async {
        let c = server.accept().await.unwrap().await?;
        let (mut tx, mut rx) = c.accept_bi().await?;
        anyhow::ensure!(rx.read_to_end(8).await? == b"ping");
        tx.write_all(b"pong").await?;
        tx.finish()?;
        let _ = tx.stopped().await;
        anyhow::Ok(())
    };
    let request = async {
        let c = client.connect(addr, ALPN).await?;
        let (mut tx, mut rx) = c.open_bi().await?;
        tx.write_all(b"ping").await?;
        tx.finish()?;
        anyhow::ensure!(rx.read_to_end(8).await? == b"pong");
        anyhow::ensure!(c.paths().iter().any(|p| p.is_selected() && p.is_relay()));
        anyhow::Ok(())
    };
    tokio::try_join!(response, request)?;
    println!("relay-only bidirectional roundtrip OK");
    Ok(())
}
