import json
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools/agent"))
import kit


class KitTest(unittest.TestCase):
    def test_select(self):
        n, j = kit.plan(["desktop/queue.mjs", "android/EnterGate.java"])
        self.assertIn("revocations", n)
        self.assertIn("ReceiptPolicy", j)
        self.assertIn("EnterGate", j)
        self.assertEqual(kit.plan(["desktop/server.mjs"]), kit.plan([]))
        self.assertEqual(kit.plan(["tests/EnterGateTest.java"]), ([], ["EnterGate"]))

    def test_ui(self):
        xml = '<hierarchy rotation="1"><node package="lan.codex.mobile" clickable="true" text="example"/></hierarchy>'
        self.assertEqual(kit.check_ui(xml, "example")["clickable"], 1)
        with self.assertRaises(SystemExit):
            kit.check_ui(xml, "missing")
        with self.assertRaises(SystemExit):
            kit.check_ui(xml.replace("lan.codex.mobile", "foreign"), None)

    def test_usage(self):
        with tempfile.TemporaryDirectory() as d:
            f = Path(d) / "rollout-0123456789ab.jsonl"
            def write(root):
                rows = [
                    ("session_meta", dict(cwd=str(root))),
                    ("response_item", dict(type="function_call", name="exec", call_id="1")),
                    ("response_item", dict(type="function_call_output", call_id="1", output="private")),
                ] + [("event_msg", dict(type="token_count", info=dict(total_token_usage=dict(
                    input_tokens=8, cached_input_tokens=5, output_tokens=2, total_tokens=10))))] * 2
                f.write_text("\n".join(json.dumps(dict(type=k, payload=p)) for k, p in rows), encoding="utf8")
            write(d)
            self.assertIsNone(kit.usage(f))
            write(kit.ROOT)
            row = kit.usage(f)
            self.assertEqual(row["total_tokens"], 10)
            self.assertEqual(row["tool_chars"], {"exec": 7})
            self.assertNotIn("private", str(row))


if __name__ == "__main__":
    unittest.main()
