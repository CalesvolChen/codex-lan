from pathlib import Path
import datetime as dt, sys
from cryptography import x509
from cryptography.hazmat.primitives import hashes,serialization
from cryptography.hazmat.primitives.asymmetric import ec
root=Path(sys.argv[1])
key=ec.generate_private_key(ec.SECP256R1())
name=x509.Name([x509.NameAttribute(x509.NameOID.COMMON_NAME,"Codex LAN")])
now=dt.datetime.now(dt.timezone.utc)
cert=(x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(key.public_key())
      .serial_number(x509.random_serial_number()).not_valid_before(now-dt.timedelta(minutes=5))
      .not_valid_after(now+dt.timedelta(days=730)).sign(key,hashes.SHA256()))
(root/'tls.pem').write_bytes(key.private_bytes(serialization.Encoding.PEM,serialization.PrivateFormat.PKCS8,serialization.NoEncryption())+cert.public_bytes(serialization.Encoding.PEM))
