"""Local engineering helpers. Run with Python 3.10+ from the repository."""
import argparse
import collections
import json
import os
from pathlib import Path
import re
import subprocess as sp
import sys
import tempfile
import xml.etree.ElementTree as ET
import devices

ROOT = Path(__file__).resolve().parents[2]
HERE = Path(__file__).resolve().parent
OUT = ROOT / "work" / "agent-kit"
JAVA = "AnswerState EnterGate FileFilter HandoffText Handover KeyboardSwipe PanelText PopupBounds ProjectGuard ReceiptPolicy RoutePolicy SkillQuery TextHead".split()
# Explicit fast paths for small leaves. Unknown changes run the full portable suite.
LEAVES = {
    "desktop/continuity.mjs": ("continuity", "HandoffText"),
    "desktop/creators.mjs": ("creators", ""),
    "desktop/answers.mjs": ("questions answer-receipts", "AnswerState"),
    "desktop/revocations.mjs": ("revocations access reliability", "ReceiptPolicy"),
    "desktop/queue.mjs": ("reliability revocations", "ReceiptPolicy"),
    "desktop/send-recovery.mjs": ("send-recovery reliability", "ReceiptPolicy"),
    "desktop/visualization.mjs": ("visualization", ""),
    "desktop/access.mjs": ("access revocations", ""),
    "desktop/composer-sync.mjs": ("composer-sync", ""),
}


def changes():
    paths = set()
    for args in (["diff", "--name-only", "--no-renames", "HEAD"],
                 ["ls-files", "--others", "--exclude-standard"]):
        paths.update(sp.check_output(["git", *args, "-z"], cwd=ROOT).decode().split("\0"))
    return sorted(paths - {""})


def plan(paths):
    nodes, java = set(), set()
    available = {p.name.removesuffix(".test.mjs") for p in (ROOT / "tests").glob("*.test.mjs")}
    for path in paths:
        if path in LEAVES:
            n, j = LEAVES[path]
            nodes.update(n.split())
            java.update(j.split())
        elif path in {f"android/{s}.java" for s in JAVA}:
            java.add(Path(path).stem)
        elif path in {f"tests/{s}Test.java" for s in JAVA}:
            java.add(Path(path).stem[:-4])
        elif path in {f"tests/{s}.test.mjs" for s in available}:
            nodes.add(Path(path).name.removesuffix(".test.mjs"))
        else:
            return sorted(available), JAVA
    return (sorted(nodes), sorted(java)) if paths else (sorted(available), JAVA)


def tests(args):
    n, j = plan([] if args.all else args.paths or changes())
    if args.all and args.paths:
        raise SystemExit("Use paths or --all, not both")
    if not n and not j:
        raise SystemExit("No tests discovered")
    print("Node:", len(n), "Java:", len(j), "Python: agent_kit_test, devices_test, device_gate_test")
    if args.plan:
        print(" ".join(n + j))
        return
    OUT.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=OUT, suffix=".log", delete=False) as log:
        def run(*cmd):
            log.write(("> " + " ".join(cmd) + "\n").encode())
            log.flush()
            exe = cmd[0]
            if exe in ("java", "javac") and os.getenv("JAVA_HOME"):
                exe = str(Path(os.environ["JAVA_HOME"]) / "bin" / exe)
            if sp.run([exe, *cmd[1:]], stdout=log, stderr=sp.STDOUT, cwd=ROOT, timeout=180).returncode:
                raise SystemExit("FAILED: " + cmd[0] + " | " + log.name)
        run(sys.executable, "-B", "tests/agent_kit_test.py")
        run(sys.executable, "-B", "tests/devices_test.py")
        run(sys.executable, "-B", "tests/device_gate_test.py")
        if n:
            run("node", "--test", "--test-reporter=spec", *(f"tests/{s}.test.mjs" for s in n))
        if j:
            with tempfile.TemporaryDirectory(dir=OUT) as out:
                run("javac", "-encoding", "UTF-8", "--release", "11", "-cp", "lib/*", "-d", out, "android/Changes.java",
                    *(p for s in j for p in (f"android/{s}.java", f"tests/{s}Test.java")))
                for s in j:
                    run("java", "-ea", "-cp", out + os.pathsep + "lib/*", "lan.codex.mobile." + s + "Test")
    print("PASS |", Path(log.name).relative_to(ROOT))


def usage(file):
    totals, calls, sizes = {}, {}, collections.Counter()
    stage, stages, samples = "other", collections.Counter(), 0
    with file.open(encoding="utf-8") as lines:
        for i, line in enumerate(lines):
            try:
                row = json.loads(line)
            except ValueError:
                if i == 0:
                    return
                continue
            p = row.get("payload") or {}
            if not isinstance(p, dict):
                return
            if i == 0:
                if row.get("type") != "session_meta" or Path(p.get("cwd", "")).resolve() != ROOT or not p.get("cwd"):
                    return
            if row.get("type") == "event_msg" and p.get("type") == "token_count":
                u = (p.get("info") or {}).get("total_token_usage")
                if u and u.get("total_tokens", 0) >= totals.get("total_tokens", 0):
                    delta = u["total_tokens"] - totals.get("total_tokens", 0)
                    stages[stage] += delta
                    samples += 1
                    totals = u
                    stage = "other"
            if row.get("type") != "response_item":
                continue
            if p.get("type") in ("function_call", "custom_tool_call"):
                name = p.get("name", "")
                calls[p.get("call_id")] = name if re.fullmatch(r"[a-zA-Z0-9_.-]{1,100}", name) else "other"
            if p.get("type") in ("function_call_output", "custom_tool_call_output"):
                name = calls.pop(p.get("call_id"), "other")
                output = str(p.get("output", ""))
                sizes[name] += len(output)
                # Only a coarse bucket. The cumulative event can cover several tools.
                if re.search(r"\b(test|tests|pytest|javac|PASS|FAIL)\b", output[:400]):
                    stage = "test/build"
                elif stage == "other":
                    stage = "tools"
    if totals:
        return dict(session=file.stem[-12:], samples=samples,
                    **{k: totals.get(k, 0) for k in ("input_tokens", "cached_input_tokens",
                       "output_tokens", "reasoning_output_tokens", "total_tokens")},
                    tool_chars=dict(sizes.most_common(8)), approximate_stage_tokens=dict(stages))


def tokens(args):
    base = Path(os.environ.get("CODEX_HOME") or Path.home() / ".codex") / "sessions"
    files = sorted(base.glob("*/*/*/rollout-*.jsonl"), key=lambda f: f.stat().st_mtime, reverse=True)
    count = 0
    for f in files:
        if not re.fullmatch(r"rollout-.*-[a-fA-F0-9]{12}", f.stem):
            continue
        if f.is_symlink() or not f.resolve().is_relative_to(base.resolve()):
            continue
        row = usage(f)
        if row:
            print(json.dumps(row))
            count += 1
            if count >= args.limit:
                break
    if not count:
        raise SystemExit("No project token records found")


def check_ui(xml, expected):
    root = ET.fromstring(xml)
    rows = [e for e in root.iter("node") if e.get("package") == "lan.codex.mobile"]
    if not rows:
        raise SystemExit("Codex LAN is not visible")
    if expected and not any(expected in (e.get("text", ""), e.get("content-desc", "")) for e in rows):
        raise SystemExit("Expected control missing")
    return {"nodes": len(rows), "clickable": sum(e.get("clickable") == "true" for e in rows),
            "rotation": root.get("rotation"), "expected_matched": bool(expected)}


def ui(args):
    adb, number = devices.test_target(args.transport)
    def device(*cmd):
        return sp.check_output([adb, "-t", str(number), *cmd], timeout=30)
    if not re.search(rb"mCurrentFocus=.*\blan\.codex\.mobile/", device("shell", "dumpsys", "window")):
        raise SystemExit("Codex LAN must already be in the foreground")
    data = device("exec-out", "uiautomator", "dump", "/dev/tty")
    end = data.rfind(b"</hierarchy>")
    if end < 0:
        raise SystemExit("No UI hierarchy returned")
    print(json.dumps(check_ui(data[data.index(b"<hierarchy"):end+12], args.expect)))


def refs(args):
    if not re.fullmatch(r"[a-zA-Z_]\w*", args.symbol):
        raise SystemExit("Expected one identifier")
    hits = collections.defaultdict(list)
    for folder, ext in (("android", "*.java"), ("desktop", "*.mjs"), ("tests", "*.java"), ("tests", "*.mjs")):
        for path in (ROOT / folder).rglob(ext):
            if path.is_symlink() or not path.resolve().is_relative_to(ROOT):
                continue
            for i, line in enumerate(path.read_text(encoding="utf-8-sig").splitlines(), 1):
                if re.search(r"\b" + args.symbol + r"\b", line):
                    hits[path.relative_to(ROOT).as_posix()].append(i)
    for name in sorted(hits):
        print(name, ",".join(map(str, hits[name][:12])), "..." if len(hits[name]) > 12 else "")


def assist(args):
    import symbols
    try:
        if args.action == "impact" and ":" not in args.symbol:
            symbols.impact(args.symbol, plan)
            return
        py = symbols.BASE / "venv/Scripts/python.exe"
        if not py.is_file():
            raise SystemExit("Run tools/agent/setup.ps1 first")
        if args.action == "impact":
            cmd = [HERE / "serena_bridge.py", "--impact", *args.symbol.split(":", 1)]
        elif args.action == "doctor":
            data, state = symbols.index(refresh=args.refresh)
            symbols.java_health(data)
            print("PASS Android SDK 36, Java index:", state, flush=True)
            cmd = [HERE / "serena_bridge.py", "--doctor"]
        else:
            cmd = [HERE / "output.py"]
        OUT.mkdir(parents=True, exist_ok=True)
        with tempfile.NamedTemporaryFile(dir=OUT, suffix=".log", delete=False) as log:
            result = sp.run([py, "-B", *cmd], cwd=ROOT, stderr=log,
                            env={**os.environ, "PYTHONUTF8": "1"}, timeout=240)
        if result.returncode:
            raise SystemExit("FAILED | " + log.name)
        Path(log.name).unlink(missing_ok=True)
    except (OSError, sp.SubprocessError, symbols.Unavailable) as exc:
        raise SystemExit(f"Unverified: {exc}. Use refs and confirm against source.") from exc


def main():
    if not sys.stdout.isatty() and hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(required=True)
    devices.register(sub)
    t = sub.add_parser("test")
    t.add_argument("--all", action="store_true")
    t.add_argument("--plan", action="store_true")
    t.add_argument("paths", nargs="*")
    t.set_defaults(run=tests)
    u = sub.add_parser("ui")
    u.add_argument("--transport", type=int, required=True)
    u.add_argument("--expect")
    u.set_defaults(run=ui)
    s = sub.add_parser("tokens")
    s.add_argument("--limit", type=int, default=3, choices=range(1, 21))
    s.set_defaults(run=tokens)
    k = sub.add_parser("learn")
    k.add_argument("word")
    k.set_defaults(run=lambda a: print("\n".join(
        row for row in (HERE / "lessons.md").read_text(encoding="utf8").splitlines()
        if row.startswith("- ") and a.word.casefold() in row.casefold()) or "No matches"))
    r = sub.add_parser("git")
    r.add_argument("action", choices=["status", "diff", "log"])
    r.set_defaults(run=lambda a: sp.run([str(ROOT / ".local/agent-kit/rtk.exe"), "git", a.action],
                                      cwd=ROOT, check=True))
    x = sub.add_parser("refs")
    x.add_argument("symbol")
    x.set_defaults(run=refs)
    for action in ("impact", "doctor", "compare"):
        cmd = sub.add_parser(action)
        cmd.set_defaults(run=assist, action=action)
        if action == "impact":
            cmd.add_argument("symbol", help="Android Class.method, Class or desktop/file.mjs:symbol")
        if action == "doctor":
            cmd.add_argument("--refresh", action="store_true")
    args = parser.parse_args()
    try:
        if sys.argv[1] in ("deploy", "acceptance", "test", "ui") and not getattr(args, "plan", False):
            import timing
            with timing.measure(sys.argv[1]):
                args.run(args)
        else:
            args.run(args)
    except (OSError, ValueError, ET.ParseError) as exc:
        raise SystemExit(f"{type(exc).__name__}: check files and configuration") from None


if __name__ == "__main__":
    main()
