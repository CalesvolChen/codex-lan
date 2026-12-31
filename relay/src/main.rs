use iroh_relay::server::{
    Access, AccessControl, CertConfig, ClientRequest, QuicConfig, RelayConfig, Server,
    ServerConfig, TlsConfig,
};
use rustls::pki_types::{CertificateDer, PrivateKeyDer, pem::PemObject};
use std::{path::PathBuf, sync::Arc, time::SystemTime};
#[derive(Debug)]
struct Members(Vec<String>, Option<PathBuf>);

fn enrolled(data: &[u8], id: &str, now: u64) -> bool {
    let Ok(db) = serde_json::from_slice::<serde_json::Value>(data) else {
        return false;
    };
    db["version"] == 1
        && db["invites"].as_object().is_some_and(|rows| {
            rows.values().any(|row| {
                row["endpoint"] == id
                    && row["revoked"] == false
                    && row["until"].as_u64().is_some_and(|until| now < until)
            })
        })
}

impl Members {
    async fn allows(&self, id: String) -> bool {
        if self.0.contains(&id) {
            return true;
        }
        let Some(path) = self.1.clone() else {
            return false;
        };
        tokio::task::spawn_blocking(move || {
            use std::io::Read;
            let Ok(file) = std::fs::File::open(path) else {
                return false;
            };
            let mut data = Vec::new();
            let Ok(now) = SystemTime::now().duration_since(SystemTime::UNIX_EPOCH) else {
                return false;
            };
            file.take(1048577).read_to_end(&mut data).is_ok()
                && data.len() <= 1048576
                && enrolled(&data, &id, now.as_secs())
        })
        .await
        .unwrap_or(false)
    }
}
impl AccessControl for Members {
    async fn on_connect(&self, r: &ClientRequest) -> Access {
        if self.allows(r.endpoint_id().to_string()).await {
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
    let managed = std::env::var_os("CODEX_LAN_ENROLLMENT").map(PathBuf::from);
    if let Some(path) = &managed {
        anyhow::ensure!(path.is_absolute(), "expected absolute enrollment path");
    }
    service.access = Arc::new(Members(ids.lines().map(String::from).collect(), managed));
    let mut config = ServerConfig::default();
    config.relay = Some(service);
    config.quic = Some(QuicConfig::new(addr));
    let mut server = Server::spawn(config).await?;
    server.join().await??;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn legacy_is_independent() {
        let members = Members(vec!["old".into()], None);
        assert!(members.allows("old".into()).await);
        assert!(!members.allows("new".into()).await);
    }

    #[test]
    fn managed_expiry() {
        let data =
            br#"{"version":1,"invites":{"example":{"endpoint":"new","until":10,"revoked":false}}}"#;
        assert!(enrolled(data, "new", 9));
        assert!(!enrolled(data, "new", 10));
        assert!(!enrolled(data, "other", 9));
        assert!(!enrolled(&data[..30], "new", 9));
        assert!(!enrolled(
            br#"{"version":1,"invites":{"x":{"endpoint":"new","until":10,"revoked":true}}}"#,
            "new",
            9
        ));
    }
}
