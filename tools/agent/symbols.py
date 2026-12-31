"""Read-only, compiler-bound production Android references, shared by CLI and MCP."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess as sp
import tempfile

ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / ".local/agent-kit"
SOURCE = Path(__file__).with_name("AndroidIndex.java")


class Unavailable(Exception):
    pass


def inputs(root):
    sdk = os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT")
    if not sdk:
        sdk = (root / ".local/android-sdk.txt").read_text(encoding="utf-8-sig").strip()
    jar = Path(sdk) / "platforms/android-36/android.jar"
    if not jar.is_file():
        raise Unavailable("Android SDK 36 not found")
    java = shutil.which("java", path=str(Path(os.environ["JAVA_HOME"]) / "bin")
                        if os.getenv("JAVA_HOME") else None)
    if not java:
        raise Unavailable("Set JAVA_HOME to JDK 21")
    sources = sorted((root / "android").glob("*.java"))
    libs = [jar, *sorted((root / "lib").glob("*.jar"))]
    fingerprint = hashlib.sha256()
    for path in [SOURCE, *sources, *libs, Path(java)]:
        fingerprint.update(str(path).encode())
        fingerprint.update(hashlib.sha256(path.read_bytes()).digest())
    return fingerprint.hexdigest(), [java, "-Dfile.encoding=UTF-8", str(SOURCE),
                                      os.pathsep.join(map(str, libs)), *map(str, sources)]


def index(root=ROOT, refresh=False):
    key, cmd = inputs(root)
    cache = root / ".local/agent-kit/java-index.tsv"
    if not refresh and cache.exists():
        with cache.open(encoding="utf8") as f:
            if f.readline().strip() == key:
                return f.read(), "hit"
    p = sp.run(cmd, cwd=root, capture_output=True, encoding="utf8", errors="replace", timeout=90)
    if p.returncode or not p.stdout.startswith("D\t"):
        raise Unavailable("javac analysis failed: " + p.stderr[:600])
    if inputs(root)[0] != key:
        raise Unavailable("Sources changed during analysis; retry")
    cache.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=cache.parent, mode="w", encoding="utf8", delete=False) as out:
        out.write(key + "\n" + p.stdout)
    try:
        os.replace(out.name, cache)
    finally:
        Path(out.name).unlink(missing_ok=True)
    return p.stdout, "rebuilt"


def lookup(data, symbol, path=None, relation="R"):
    """Match the whole owner path and keep overloads separate. Lines and columns start at 1."""
    key = symbol.strip("/").replace("/", ".")
    if path and "." not in key and key != Path(path).stem:
        key = Path(path).stem + "." + key
    rows = [s.split("\t") for s in data.splitlines() if s[2:].startswith(key + "\t")]
    defs = {sig: dict(file=f, line=int(line), kind=kind, uses=[])
            for tag, _, sig, f, line, col, kind in rows if tag == "D" and (not path or path == f)}
    if not defs:
        raise Unavailable("No exact declaration. Use Class/method or kit.py refs; do not infer zero callers")
    for tag, _, sig, f, line, col, caller in rows:
        if tag == relation and sig in defs:
            defs[sig]["uses"].append([f, int(line), int(col), caller])
    return defs


def java_health(data):
    callers = {tuple(use[::3]) for val in lookup(data, "ReceiptPolicy.resolve").values()
               for use in val["uses"]}
    if not {("android/QuickRecovery.java", "QuickRecovery.poll"),
            ("android/SendRecovery.java", "SendRecovery.settle")} <= callers:
        raise Unavailable("ReceiptPolicy canary missing; verify with kit.py refs")


def references(args, implementations=False):
    path = args["relative_path"].replace("\\", "/").removeprefix("./")
    if args.get("include_kinds") or args.get("exclude_kinds"):
        raise Unavailable("Java compiler queries do not support kind filters; omit filters")
    data, state = index()
    java_health(data)
    result = lookup(data, args["name_path"], path, "I" if implementations else "R")
    return {"source": "javac android/*.java", "cache": state,
            "relation": "implementations/overrides" if implementations else "references",
            "location": "[file,line,column,caller] 1-based; excludes tests and reflection",
            "declarations": result}


def impact(symbol, plan):
    data, state = index()
    java_health(data)
    defs = lookup(data, symbol)
    owner = symbol.split(".")[0]
    nodes, java = plan([v["file"] for v in defs.values()])
    if owner in ("ReceiptPolicy", "DeliveryRetry", "SendRecovery", "QuickRecovery"):
        nodes = sorted(set(nodes) | {"send-recovery", "reliability"})
    print(json.dumps(dict(cache=state, declarations=defs, node=nodes, java=java,
                          scope="direct Android source references; review protocol and runtime separately"),
                     ensure_ascii=False))
