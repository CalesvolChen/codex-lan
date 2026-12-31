use anyhow::Result;
use iroh::{
    Endpoint, EndpointId,
    endpoint::{Connection, presets},
};
use std::{collections::HashMap, sync::OnceLock, time::Duration};
use tokio::{
    net::{TcpListener, TcpStream},
    sync::{Mutex, OnceCell},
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

static ENDPOINT: OnceCell<Endpoint> = OnceCell::const_new();
type Pool = Mutex<HashMap<EndpointId, std::sync::Arc<Mutex<Option<Connection>>>>>;
static POOL: OnceLock<Pool> = OnceLock::new();

pub async fn tunnel(id: EndpointId) -> Result<i32> {
    let ep = ENDPOINT
        .get_or_try_init(|| Endpoint::bind(presets::N0))
        .await?;
    let slot = {
        let mut pool = POOL.get_or_init(Default::default).lock().await;
        pool.entry(id).or_default().clone()
    };
    let mut guard = slot.lock().await;
    if guard.as_ref().is_none_or(|c| c.close_reason().is_some()) {
        let connection = ep.connect(id, ALPN).await?;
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
        *guard = Some(connection);
    }
    let conn = guard.as_ref().unwrap().clone();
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
#[unsafe(no_mangle)]
pub extern "system" fn Java_lan_codex_mobile_Iroh_open(
    _: usize,
    _: usize,
    a: i64,
    b: i64,
    c: i64,
    d: i64,
) -> i32 {
    static RT: OnceLock<tokio::runtime::Runtime> = OnceLock::new();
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
            timeout(Duration::from_secs(14), tunnel(id))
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
