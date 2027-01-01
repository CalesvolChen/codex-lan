"""Read CLS ownership without reading tickets or changing another turn's claims."""
import hashlib
import json
import os
from pathlib import Path
import sqlite3
import time


def require_claims(keys, root=None, storage=None, *, mandatory=False):
    root = root or Path(__file__).resolve().parents[2]
    storage = storage or Path.home() / ".codex-lan" / "steward"
    session = os.getenv("CODEX_THREAD_ID")
    if not session:  # Ordinary manual CLI, outside a Codex turn.
        if mandatory:
            raise SystemExit("CLS turn required")
        return
    for folder in (root, *root.parents):
        digest = hashlib.sha256(os.path.normcase(str(folder)).encode()).hexdigest()
        registration = storage / "projects" / (digest + ".json")
        if not registration.exists():
            if (folder / ".git").exists():
                break
            continue
        meta = json.loads(registration.read_bytes())
        if meta.get("global") is not True or Path(meta["root"]) != folder:
            raise SystemExit("Invalid CLS registration")
        db = sqlite3.connect((storage / (digest + ".sqlite")).as_uri() + "?mode=ro", uri=True)
        try:
            row = db.execute("""SELECT json_extract(doc,'$.active'), json_extract(doc,'$.at'),
                json_extract(doc,'$.files') FROM jobs WHERE session=?""", (session,)).fetchone()
        finally:
            db.close()
        if not (row and row[0] and -1000 <= time.time()*1000-row[1] < 1800000
                and set(keys) <= set(json.loads(row[2]))):
            raise SystemExit("CLS: acquire and verify current ownership first: " + ", ".join(keys))
        return
    if mandatory:
        raise SystemExit("CLS registration required")


def device_key(number):
    if not isinstance(number, int) or number <= 0:
        raise ValueError("Invalid transport")
    return f"@设备/transport-{number}"
