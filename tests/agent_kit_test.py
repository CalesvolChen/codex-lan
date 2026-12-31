import json
import os
from unittest.mock import patch
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools/agent"))
import kit
import symbols
import output


class KitTest(unittest.TestCase):
    def test_hook_scope(self):
        event = dict(tool_name="Bash", hook_event_name="PreToolUse", cwd=str(kit.ROOT))
        with patch.object(output, "RTK", Path(__file__)):
            for command in ["git status", "git log -10"]:
                event["tool_input"] = dict(command=command)
                rewritten = output.rewrite(event)["hookSpecificOutput"]["updatedInput"]["command"]
                self.assertEqual(rewritten, "./.local/agent-kit/rtk.exe " + command)
                self.assertFalse(output.rewrite(dict(event, cwd=str(kit.ROOT.parent))))
                self.assertFalse(output.rewrite(dict(event, tool_name="apply_patch")))
                event["tool_input"]["sandbox_permissions"] = "require_escalated"
                self.assertFalse(output.rewrite(event))
            for command in ["git diff", "git status; git push", "git status | more", "git status --porcelain",
                            "git log -10 >file", "git commit", "git status\n", "git status && exit"]:
                self.assertFalse(output.rewrite(dict(event, tool_input=dict(command=command))))

    def test_java_ambiguity(self):
        data = "D\tA.run\trun(int)\tandroid/A.java\t2\t1\tMETHOD\n"
        with self.assertRaises(symbols.Unavailable):
            symbols.lookup(data, "B/run")
        with self.assertRaises(symbols.Unavailable):
            symbols.java_health(data)

    def test_compiler_and_cache(self):
        sdk = os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT")
        hint = kit.ROOT / ".local/android-sdk.txt"
        if not sdk and hint.exists():
            sdk = hint.read_text(encoding="utf-8-sig").strip()
        if not sdk or not (Path(sdk) / "platforms/android-36/android.jar").is_file():
            self.skipTest("requires Android SDK 36")
        with tempfile.TemporaryDirectory() as d, patch.dict(os.environ, {"ANDROID_HOME": sdk}):
            root = Path(d)
            (root / "android").mkdir()
            f = root / "android/A.java"
            f.write_text("""package lan.codex.mobile;
                interface Base {void run(int i);}
                class A implements Base {
                    public void run(int i) {}
                    void run(String s) {}
                    void test(){run(2);run("run(0)");new B().run(2);}
                }
                class B {void run(int i){}}
                """, encoding="utf8")
            data, state = symbols.index(root)
            self.assertEqual(state, "rebuilt")
            self.assertEqual(symbols.index(root)[1], "hit")
            matches = symbols.lookup(data, "A/run")
            self.assertEqual(set(matches), {"run(int)", "run(java.lang.String)"})
            self.assertEqual([len(x["uses"]) for x in matches.values()], [1, 1])
            self.assertEqual(symbols.lookup(data, "Base.run", relation="I")["run(int)"]["uses"][0][-1], "A.run")
            f.write_text("class A { void bad(){ missing(); } }", encoding="utf8")
            with self.assertRaises(symbols.Unavailable):
                symbols.index(root)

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
