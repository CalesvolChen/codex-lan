use anyhow::Result;
use iroh::{
    Endpoint, EndpointId,
    endpoint::{Connection, presets},
};
use std::{collections::HashMap, sync::OnceLock, time::Duration};
use tokio::{
    net::{TcpListener, TcpStream},
    sync::Mutex,
    time::timeout,
};

pub const ALPN: &[u8] = b"codex-lan/https/1";

pub async fn bridge(
    mut tcp: TcpStream,
    (send, recv): (iroh::endpoint::SendStream, iroh::endpoint::RecvStream),
) -> Result<()> {
    let mut quic = tokio::io::join(recv, send);
    tokio::io::copy_bidirectional(&mut tcp, &mut quic).await?;
    Ok(())
}

pub fn builder(profile: &str) -> Result<iroh::endpoint::Builder> {
    if profile.is_empty() {
        return Ok(Endpoint::builder(presets::N0));
    }
    use rustls::pki_types::{CertificateDer, pem::PemObject};
    let (url, pem) = profile
        .split_once('\n')
        .ok_or_else(|| anyhow::anyhow!("invalid relay profile"))?;
    let url: iroh::RelayUrl = url.trim().parse()?;
    anyhow::ensure!(url.scheme() == "https" && url.domain().is_some());
    let quic = iroh_relay::RelayQuicConfig::new(url.port_or_known_default().unwrap());
    let relay = iroh_relay::RelayConfig::new(url, Some(quic));
    let root = CertificateDer::from_pem_slice(pem.as_bytes())?;
    Ok(Endpoint::builder(presets::Minimal)
        .ca_tls_config(iroh_relay::tls::CaTlsConfig::embedded().with_extra_roots([root]))
        .relay_mode(iroh::RelayMode::Custom(relay.into())))
}

#[derive(Default)]
struct Peer {
    endpoint: Option<Endpoint>,
    connection: Option<Connection>,
    config: [u8; 32],
}
type Pool = Mutex<HashMap<EndpointId, std::sync::Arc<Mutex<Peer>>>>;
static POOL: OnceLock<Pool> = OnceLock::new();

pub async fn tunnel(id: EndpointId) -> Result<i32> {
    configured(id, "", "").await
}

// Keep the deployed per-pair identity identical for dialing and enrollment.
fn mobile_key(device_hash: &str) -> Result<iroh::SecretKey> {
    use sha2::{Digest, Sha256};
    anyhow::ensure!(device_hash.len() == 64 && device_hash.bytes().all(|b| b.is_ascii_hexdigit()));
    let seed = Sha256::new()
        .chain_update(b"codex-lan-mobile-v1")
        .chain_update(device_hash)
        .finalize();
    Ok(iroh::SecretKey::from_bytes(&seed.into()))
}

#[test]
fn legacy_mobile_identity() {
    use sha2::{Digest, Sha256};
    let hash = "ab".repeat(32);
    let old = Sha256::new()
        .chain_update(b"codex-lan-mobile-v1")
        .chain_update(&hash)
        .finalize();
    let previous = iroh::SecretKey::from_bytes(&old.into()).public();
    assert_eq!(previous, mobile_key(&hash).unwrap().public());
    assert_eq!(previous.to_string().len(), 64);
    assert!(mobile_key("").is_err());
}

#[cfg(target_os = "android")]
#[unsafe(no_mangle)]
pub extern "system" fn Java_lan_codex_mobile_Iroh_endpoint(
    mut env: jni::JNIEnv,
    _: jni::objects::JClass,
    hash: jni::objects::JString,
) -> jni::sys::jstring {
    let Ok(hash) = env.get_string(&hash).map(String::from) else {
        return std::ptr::null_mut();
    };
    let Ok(key) = mobile_key(&hash) else {
        return std::ptr::null_mut();
    };
    env.new_string(key.public().to_string())
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

async fn configured(id: EndpointId, profile: &str, device_hash: &str) -> Result<i32> {
    use sha2::{Digest, Sha256};
    let slot = {
        let mut pool = POOL.get_or_init(Default::default).lock().await;
        pool.entry(id).or_default().clone()
    };
    let mut guard = slot.lock().await;
    let config: [u8; 32] = Sha256::new()
        .chain_update(profile)
        .chain_update(device_hash)
        .finalize()
        .into();
    if guard.endpoint.is_none() || guard.config != config {
        let mut b = builder(profile)?;
        if !profile.is_empty() {
            b = b.secret_key(mobile_key(device_hash)?);
        }
        *guard = Peer {
            endpoint: Some(b.bind().await?),
            connection: None,
            config,
        };
    }
    if guard
        .connection
        .as_ref()
        .is_none_or(|c| c.close_reason().is_some())
    {
        let mut addr = iroh::EndpointAddr::new(id);
        if !profile.is_empty() {
            addr = addr.with_relay_url(profile.lines().next().unwrap().trim().parse()?);
        }
        let connection = guard.endpoint.as_ref().unwrap().connect(addr, ALPN).await?;
        // Allow direct path validation before opening the first application stream.
        for _ in 0..8 {
            if connection
                .paths()
                .iter()
                .any(|p| p.is_selected() && p.is_ip())
            {
                break;
            }
            tokio::time::sleep(Duration::from_millis(100)).await;
        }
        guard.connection = Some(connection);
    }
    let conn = guard.connection.as_ref().unwrap().clone();
    drop(guard);
    let listener = TcpListener::bind(("127.0.0.1", 0)).await?;
    let port = listener.local_addr()?.port();
    let relay = conn.paths().iter().any(|p| p.is_selected() && p.is_relay());
    tokio::spawn(async move {
        if let Ok(Ok((tcp, _))) = timeout(Duration::from_secs(8), listener.accept()).await {
            if let Ok(stream) = conn.open_bi().await {
                let _ = bridge(tcp, stream).await;
            }
        }
    });
    Ok(if relay { -(port as i32) } else { port as i32 })
}

// Four Java longs encode the 32-byte public key, big endian. No JVM objects retained.
#[cfg(target_os = "android")]
#[unsafe(no_mangle)]
pub extern "system" fn Java_lan_codex_mobile_Iroh_open(
    mut env: jni::JNIEnv,
    _: jni::objects::JClass,
    a: i64,
    b: i64,
    c: i64,
    d: i64,
    profile: jni::objects::JString,
    hash: jni::objects::JString,
) -> i32 {
    static RT: OnceLock<tokio::runtime::Runtime> = OnceLock::new();
    let Ok(profile) = env.get_string(&profile).map(String::from) else {
        return 0;
    };
    let Ok(hash) = env.get_string(&hash).map(String::from) else {
        return 0;
    };
    std::panic::catch_unwind(|| {
        let mut key = [0; 32];
        for (out, v) in key.chunks_exact_mut(8).zip([a, b, c, d]) {
            out.copy_from_slice(&v.to_be_bytes());
        }
        let Ok(id) = EndpointId::from_bytes(&key) else {
            return 0;
        };
        RT.get_or_init(|| {
            tokio::runtime::Builder::new_multi_thread()
                .worker_threads(2)
                .enable_all()
                .build()
                .unwrap()
        })
        .block_on(async {
            timeout(Duration::from_secs(14), configured(id, &profile, &hash))
                .await
                .ok()
                .and_then(Result::ok)
                .unwrap_or(0)
        })
    })
    .unwrap_or(0)
}

#[cfg(target_os = "android")]
#[unsafe(no_mangle)]
pub extern "system" fn Java_lan_codex_mobile_Iroh_init(
    env: jni::JNIEnv,
    _: jni::objects::JClass,
    app: jni::objects::JObject,
) -> u8 {
    static CONTEXT: OnceLock<jni::objects::GlobalRef> = OnceLock::new();
    if app.is_null() {
        return 0;
    }
    let (Ok(vm), Ok(reference)) = (env.get_java_vm(), env.new_global_ref(app)) else {
        return 0;
    };
    CONTEXT.get_or_init(|| {
        // VM and Application global reference live for the entire process.
        unsafe {
            ndk_context::initialize_android_context(
                vm.get_java_vm_pointer().cast(),
                reference.as_obj().as_raw().cast(),
            );
        }
        reference
    });
    1
}
