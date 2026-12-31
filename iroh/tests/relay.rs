use codex_iroh::{ALPN, tunnel};
use iroh::{Endpoint, endpoint::presets};
use tokio::{
    io::{AsyncReadExt, AsyncWriteExt},
    net::TcpStream,
    time::{Duration, timeout},
};

// Explicit opt-in: publishes a temporary endpoint and sends synthetic bytes via n0.
#[tokio::test]
#[ignore]
async fn public_relay_only() {
    timeout(Duration::from_secs(60), async {
        let server = Endpoint::builder(presets::N0)
            .clear_ip_transports()
            .alpns(vec![ALPN.to_vec()])
            .bind()
            .await
            .unwrap();
        server.online().await;
        tokio::time::sleep(Duration::from_secs(5)).await;
        let id = server.id();
        let responder = tokio::spawn(async move {
            let conn = server.accept().await.unwrap().await.unwrap();
            let (mut send, mut recv) = conn.accept_bi().await.unwrap();
            assert_eq!(recv.read_to_end(16).await.unwrap(), b"hello");
            send.write_all(b"ok").await.unwrap();
            send.finish().unwrap();
            let _ = send.stopped().await;
            server.close().await;
        });
        let port = tunnel(id).await.unwrap();
        assert!(port < 0, "expected relay");
        let mut tcp = TcpStream::connect(("127.0.0.1", (-port) as u16))
            .await
            .unwrap();
        tcp.write_all(b"hello").await.unwrap();
        tcp.shutdown().await.unwrap();
        let mut reply = [0; 2];
        tcp.read_exact(&mut reply).await.unwrap();
        assert_eq!(&reply, b"ok");
        responder.await.unwrap();
    })
    .await
    .unwrap()
}
