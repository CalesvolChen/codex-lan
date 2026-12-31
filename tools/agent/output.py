"""Project-only RTK routing and offline output comparisons."""
import json
import os
from pathlib import Path
import subprocess as sp
import sys

ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / ".local/agent-kit"
RTK = BASE / "rtk.exe"
# Command text is never interpolated into a shell program.
ROUTES = {"git status": "status", "git log -10": "log"}


def rewrite(event):
    if (event.get("hook_event_name") != "PreToolUse" or event.get("tool_name") != "Bash"
            or not event.get("cwd") or Path(event["cwd"]).resolve() != ROOT or not RTK.is_file()):
        return {}
    args = event.get("tool_input") or {}
    mode = ROUTES.get(args.get("command"))
    if not mode or args.get("sandbox_permissions") == "require_escalated" or args.get("workdir"):
        return {}
    return {"hookSpecificOutput": {"hookEventName": "PreToolUse", "permissionDecision": "allow",
            "updatedInput": {"command": "./.local/agent-kit/rtk.exe git " +
                                        {"status": "status", "log": "log -10"}[mode]}}}


def compare():
    os.environ["TIKTOKEN_CACHE_DIR"] = str(BASE / "token-cache")
    import tiktoken
    enc = tiktoken.get_encoding("o200k_base")
    def count(cmd):
        p = sp.run(cmd, cwd=ROOT, capture_output=True, timeout=30, check=True)
        return len(enc.encode_ordinary((p.stdout + p.stderr).decode("utf8", "replace")))
    for arg in (["status"], ["log", "-10"], ["diff"]):
        raw = count(["git", *arg])
        compact = count([str(RTK), "git", *arg])
        print(json.dumps(dict(command="git " + " ".join(arg), encoding=enc.name,
                              raw=raw, rtk=compact, saved=raw-compact)))
    # Same task: inspect the two call sites without loading the complete recovery classes.
    from symbols import references
    result = references(dict(relative_path="android/ReceiptPolicy.java", name_path="ReceiptPolicy/resolve"))
    paths = sorted({row[0] for d in result["declarations"].values() for row in d["uses"]})
    raw = sum(len(enc.encode_ordinary((ROOT / path).read_text(encoding="utf-8-sig"))) for path in paths)
    print(json.dumps(dict(task="ReceiptPolicy.resolve", encoding=enc.name, caller_files=raw,
                          locations_only=len(enc.encode_ordinary(json.dumps(result))))))


if __name__ == "__main__":
    if "--hook" in sys.argv:
        try:
            print(json.dumps(rewrite(json.load(sys.stdin.buffer))))
        except (ValueError, TypeError, AttributeError, OSError):
            print("{}")
    else:
        compare()
