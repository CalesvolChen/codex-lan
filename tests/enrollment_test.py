import concurrent.futures
import json
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "relay"))
import enrollment as e


class Enrollment(unittest.TestCase):
    def test_mobile_proof(self):
        key = "0"*16
        rows = {key: dict(kind="mobile", digest=e.digest(key+"."+"X"*43), expires=60, days=1, revoked=False)}
        request = "CL1.mobile." + key + "." + "a"*64 + ".120db23242cb9abfa1a8d76681b5e8d668e61ba90c845e5287386a04a4df8bbb"
        with self.assertRaises(ValueError):
            e.approve(rows, 1, request.replace("a"*64, "b"*64))
        with self.assertRaises(ValueError):
            e.approve(rows, 60, request)
        self.assertEqual(e.approve(rows, 1, request), key)
        with self.assertRaises(ValueError):
            e.approve(rows, 1, request)
        self.assertEqual(rows[key]["endpoint"], "a"*64)

    def test_expiry_kind_and_revocation(self):
        rows = {}
        code = e.issue(rows, 0, "mobile", 1, 2)
        for t, value, kind in [(60, code, "mobile"), (1, code, "computer"), (1, code+"x", "mobile")]:
            with self.assertRaises(ValueError):
                e.redeem(rows, t, value, "a"*64, kind)
        e.revoke(rows, code.split(".")[0])
        with self.assertRaises(ValueError):
            e.redeem(rows, 1, code, "a"*64, "mobile")

    def test_atomic_consumption(self):
        with tempfile.TemporaryDirectory() as tmp:
            file = Path(tmp) / "state"
            code = e.update(file, lambda r, t: e.issue(r, t, "computer"))
            self.assertNotIn(code.split(".")[1], file.read_text())

            def claim(endpoint):
                try:
                    return e.update(file, lambda r, t: e.redeem(r, t, code, endpoint, "computer"))
                except ValueError:
                    return None

            with concurrent.futures.ThreadPoolExecutor(2) as pool:
                results = list(pool.map(claim, ["b"*64, "c"*64]))
            self.assertEqual(results.count(None), 1)
            key = next(x for x in results if x)
            row = json.loads(file.read_bytes())["invites"][key]
            self.assertNotIn("digest", row)
            self.assertEqual(row["until"] - row["used"], 30*86400)
            self.assertIsNone(claim("a"*64))
            e.update(file, lambda r, t: e.revoke(r, key))
            self.assertTrue(json.loads(file.read_bytes())["invites"][key]["revoked"])


if __name__ == "__main__":
    unittest.main()
