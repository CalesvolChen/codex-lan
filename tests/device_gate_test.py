import hashlib
import json
import os
from pathlib import Path
import sqlite3
import sys
import tempfile
import time
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools/agent"))
from device_gate import device_key, require_claims


class Gate(unittest.TestCase):
    def test_registered_device(self):
        with tempfile.TemporaryDirectory() as name, patch.dict(os.environ, CODEX_THREAD_ID="mine"):
            root = Path(name).resolve()
            storage = root / "state"
            key = hashlib.sha256(os.path.normcase(str(root)).encode()).hexdigest()
            (storage / "projects").mkdir(parents=True)
            (storage / "projects" / (key+".json")).write_text(json.dumps({"root": str(root), "global": True}))
            db = sqlite3.connect(storage / (key+".sqlite"))
            try:
                db.execute("CREATE TABLE jobs (session TEXT PRIMARY KEY,doc TEXT)")
                def check():
                    require_claims([device_key(1)], root / "work" / "lab", storage, mandatory=True)
                now = time.time()*1000
                for owner, active, when, transport in [
                        ("other", True, now, 1), ("mine", False, now, 1),
                        ("mine", True, now-1900000, 1), ("mine", True, now, 3),
                        ("mine", True, now, 1)]:
                    doc = dict(active=active, at=when, files=[device_key(transport)])
                    db.execute("INSERT OR REPLACE INTO jobs VALUES (?,?)", (owner, json.dumps(doc)))
                    db.commit()
                    if owner == "mine" and active and when == now and transport == 1:
                        check()
                    else:
                        with self.assertRaises(SystemExit):
                            check()
            finally:
                db.close()


if __name__ == "__main__":
    unittest.main()
