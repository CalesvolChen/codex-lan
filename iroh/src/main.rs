use anyhow::Result;
use codex_iroh::{ALPN, bridge};
use iroh::SecretKey;
use std::io::Read;
use tokio::net::TcpStream;

#[tokio::main]
async fn main() -> Result<()> {
    let port: u16 = std::env::args().nth(1).unwrap().parse()?;
    let mut seed = [0; 32];
    std::io::stdin().read_exact(&mut seed)?;
    let mut builder =
        codex_iroh::builder(&std::env::var("CODEX_LAN_RELAY_PROFILE").unwrap_or_default())?;
    if std::env::var("CODEX_LAN_TEST_RELAY_ONLY").as_deref() == Ok("1") {
        builder = builder.clear_ip_transports();
    }
    std::thread::spawn(|| {
        let _ = std::io::stdin().read_exact(&mut [0]);
        std::process::exit(0);
    });
    let ep = builder
        .secret_key(SecretKey::from_bytes(&seed))
        .alpns(vec![ALPN.to_vec()])
        .bind()
        .await?;
    println!("{}", ep.id());
    let slots = std::sync::Arc::new(tokio::sync::Semaphore::new(48));
    while let Some(incoming) = ep.accept().await {
        let Ok(permit) = slots.clone().try_acquire_owned() else {
            continue;
        };
        let slots = slots.clone();
        tokio::spawn(async move {
            let _permit = permit;
            let Ok(conn) = incoming.await else { return };
            while let Ok(stream) = conn.accept_bi().await {
                let Ok(permit) = slots.clone().try_acquire_owned() else {
                    break;
                };
                tokio::spawn(async move {
                    let _permit = permit;
                    if let Ok(tcp) = TcpStream::connect(("127.0.0.1", port)).await {
                        let _ = bridge(tcp, stream).await;
                    }
                });
            }
        });
    }
    Ok(())
}
