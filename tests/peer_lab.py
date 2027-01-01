"""Run a private relay and four fresh endpoints with no production configuration."""
import datetime
import json
import os
from pathlib import Path
import shutil
import socket
import subprocess
import sys
import tempfile
import time

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization as enc
from cryptography.hazmat.primitives.asymmetric import ec, ed25519
from cryptography.x509.oid import NameOID

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "relay"))
import enrollment


def certificate(directory):
    now = datetime.datetime.now(datetime.timezone.utc)
    def create(subject, issuer=None, signing=None):
        key = ec.generate_private_key(ec.SECP256R1())
        name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, subject)])
        cert = (x509.CertificateBuilder().subject_name(name).issuer_name(issuer or name)
                .serial_number(x509.random_serial_number()).public_key(key.public_key())
                .not_valid_before(now - datetime.timedelta(minutes=1))
                .not_valid_after(now + datetime.timedelta(hours=1))
                .add_extension(x509.BasicConstraints(ca=not issuer, path_length=None), True)
                .add_extension(x509.SubjectAlternativeName([x509.DNSName(subject)]), False)
                .sign(signing or key, hashes.SHA256()))
        return key, cert
    ca, root = create("ephemeral.invalid")
    key, cert = create("peer.invalid", root.subject, ca)
    (directory / "chain.pem").write_bytes(cert.public_bytes(enc.Encoding.PEM))
    (directory / "key.pem").write_bytes(key.private_bytes(
        enc.Encoding.PEM, enc.PrivateFormat.PKCS8, enc.NoEncryption()))
    return root.public_bytes(enc.Encoding.PEM).decode()


def run(directory, binary):
    suffix = ".exe" if os.name == "nt" else ""
    relay = binary / ("codex-lan-relay" + suffix)
    lab = binary / "examples" / ("peer_lab" + suffix)
    if not relay.is_file() or not lab.is_file():
        raise RuntimeError("Build relay and peer_lab first")
    ca = certificate(directory)
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    seeds = [os.urandom(32) for _ in range(4)]
    ids = [ed25519.Ed25519PrivateKey.from_private_bytes(seed).public_key().public_bytes(
        enc.Encoding.Raw, enc.PublicFormat.Raw).hex() for seed in seeds]
    (directory / "members").write_text(ids[0] + "\n", encoding="ascii")
    state = directory / "managed.json"
    env = {k: os.environ[k] for k in ("SYSTEMROOT", "WINDIR", "PATH") if k in os.environ}
    for key in ("HOME", "USERPROFILE", "LOCALAPPDATA", "APPDATA", "TEMP", "TMP", "TMPDIR"):
        env[key] = str(directory)
    def jdk(tool):
        if os.environ.get("JAVA_HOME"):
            return Path(os.environ["JAVA_HOME"]) / "bin" / (tool + suffix)
        return shutil.which(tool)
    subprocess.run([jdk("javac"), "-proc:none", "--release", "11", "-encoding", "UTF-8",
                    "-d", directory, ROOT / "android/ComputerPolicy.java",
                    ROOT / "android/RoutePolicy.java", ROOT / "tests/PeerEnrollment.java"],
                   cwd=directory, env=env, check=True, timeout=30)
    enrollment.update(state, lambda rows, now: enrollment.redeem(
        rows, now, enrollment.issue(rows, now, "computer"), ids[1], "computer"))
    for endpoint in ids[2:]:
        code = enrollment.update(state, lambda rows, now: enrollment.issue(rows, now, "mobile"))
        result = subprocess.run([jdk("java"), "-cp", directory, "lan.codex.mobile.PeerEnrollment"],
                                cwd=directory, env=env, input=(code+"\n"+endpoint+"\n").encode(),
                                capture_output=True, check=True, timeout=15)
        last = enrollment.update(state, lambda rows, now: enrollment.approve(
            rows, now, result.stdout.decode("ascii")))
    print("PASS Android invitation proof verified by relay enrollment", flush=True)
    service = subprocess.Popen([relay, f"127.0.0.1:{port}"], cwd=directory,
                               env=dict(env, CODEX_LAN_ENROLLMENT=str(state)),
                               stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                               stderr=subprocess.PIPE)
    try:
        for _ in range(100):
            if service.poll() is not None:
                raise RuntimeError("Isolated relay failed to start")
            try:
                with socket.create_connection(("127.0.0.1", port), timeout=.1):
                    break
            except OSError:
                time.sleep(.05)
        else:
            raise TimeoutError("Isolated relay did not listen")
        profile = f"https://peer.invalid:{port}\n" + ca
        payload = json.dumps(dict(ids=ids, seeds=[s.hex() for s in seeds])).encode()
        result = subprocess.run([shutil.which("node"), ROOT / "tests/peer-network.mjs", lab],
                                cwd=directory, env=dict(env, CODEX_LAN_RELAY_PROFILE=profile),
                                input=payload, timeout=90)
        if result.returncode:
            raise RuntimeError("Network fixture failed")
        enrollment.update(state, lambda rows, now: enrollment.revoke(rows, last))
        # A fresh connection must now be rejected even with the same keys.
        probe = subprocess.run([lab, "--audit"], cwd=directory, env=dict(env, CODEX_LAN_RELAY_PROFILE=profile),
                               input=b"".join(seeds), capture_output=True, timeout=24)
        if (service.poll() is not None or probe.returncode == 0 or b"deadline" not in probe.stderr
                or probe.stdout.splitlines() != [b"online"] * 3):
            raise RuntimeError("Unexpected post-revocation result")
    finally:
        if service.poll() is None:
            service.terminate()
        _, audit = service.communicate(timeout=10)
    if b"unregistered endpoint denied" not in audit:
        raise RuntimeError("No explicit relay denial")
    print("PASS revoked mobile denied by relay, other three endpoints online")


if __name__ == "__main__":
    with tempfile.TemporaryDirectory(prefix="peer-lab-") as directory:
        run(Path(directory), Path(sys.argv[1]).resolve())
