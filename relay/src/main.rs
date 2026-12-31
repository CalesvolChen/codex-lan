use iroh_relay::server::{
    Access, AccessControl, CertConfig, ClientRequest, QuicConfig, RelayConfig, Server,
    ServerConfig, TlsConfig,
};
use rustls::pki_types::{CertificateDer, PrivateKeyDer, pem::PemObject};
use std::sync::Arc;
#[derive(Debug)]
struct Members(Vec<String>);
impl AccessControl for Members {
    async fn on_connect(&self, r: &ClientRequest) -> Access {
        if self.0.contains(&r.endpoint_id().to_string()) {
            eprintln!("member connected");
            Access::Allow
        } else {
            eprintln!("unregistered endpoint denied");
            Access::Deny { reason: None }
        }
    }
}
#[tokio::main]
async fn main() -> anyhow::Result<()> {
    let crypto = Arc::new(rustls::crypto::ring::default_provider());
    let server_config = rustls::ServerConfig::builder_with_provider(crypto)
        .with_protocol_versions(&[&rustls::version::TLS13])?
        .with_no_client_auth()
        .with_single_cert(
            CertificateDer::pem_file_iter("chain.pem")?.collect::<Result<Vec<_>, _>>()?,
            PrivateKeyDer::from_pem_file("key.pem")?,
        )?;
    let addr: std::net::SocketAddr = std::env::args().nth(1).unwrap().parse()?;
    let mut service = RelayConfig::new(([127, 0, 0, 1], 0));
    service.tls = Some(TlsConfig::new(addr, CertConfig::Manual { server_config }));
    let ids = std::fs::read_to_string("members")?;
    service.access = Arc::new(Members(ids.lines().map(String::from).collect()));
    let mut config = ServerConfig::default();
    config.relay = Some(service);
    config.quic = Some(QuicConfig::new(addr));
    let mut server = Server::spawn(config).await?;
    server.join().await??;
    Ok(())
}
