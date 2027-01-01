"""Per-Windows-user development policy. Discovery never enrolls a device."""
import hashlib
from functools import wraps
import json
import os
from pathlib import Path
import re
import shutil
import subprocess as sp
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
OFFICIAL = {"https://github.com/CalesvolChen/codex-lan", "git@github.com:CalesvolChen/codex-lan"}
FIELDS = ("marketname", "model", "device")


def home():
    if not os.getenv("LOCALAPPDATA"):
        raise SystemExit("Windows LOCALAPPDATA required")
    return Path(os.environ["LOCALAPPDATA"]) / "CodexLAN/development"


def digest(data):
    return hashlib.sha256(data).hexdigest().upper()


def check(ok, reason):
    if not ok:
        raise SystemExit(reason)


def policy():
    path = home() / "policy.json"
    try:
        rules = json.loads(path.read_bytes())
    except FileNotFoundError:
        return {}
    keys = {"orderedAcceptance", "acceptedDownloadsOnly", "publisherRequiresSigning"}
    check(isinstance(rules, dict) and rules.get("schema") == 1
          and rules.keys() == keys | {"schema"} and all(type(rules[k]) is bool for k in keys)
          and (not rules["acceptedDownloadsOnly"] or rules["orderedAcceptance"]), "Invalid PC policy")
    return rules


def validate(p):
    check(isinstance(p, dict) and p.get("schema") == 1 and p.get("role") in ("maintainer", "contributor")
          and isinstance(p.get("devices"), list), "Invalid development profile")
    ids = set()
    primary = False
    for d in p["devices"]:
        check(isinstance(d, dict) and d.get("role") in ("test", "primary")
              and all(isinstance(d.get(k), str) for k in FIELDS)
              and d["model"] and d["device"] and type(d.get("emulator")) is bool
              and re.fullmatch("[A-F0-9]{64}", str(d.get("id"))) and d["id"] not in ids
              and not primary, "Bad device binding, duplicate, or primary not last")
        ids.add(d["id"])
        primary = d["role"] == "primary"
        check(not primary or not d["emulator"], "A primary device must be physical")
    if p["role"] == "maintainer" and (p["devices"] or policy().get("publisherRequiresSigning")):
        check(re.fullmatch("[A-F0-9]{64}", str(p.get("certificate"))) and tests(p)
              and not any(d["emulator"] for d in tests(p)), "Official acceptance needs physical devices and signing")


def tests(p):
    return [d for d in p["devices"] if d["role"] == "test"]


def load():
    path = home() / "profile.json"
    check(path.is_file(), "No PC profile. Run kit.py devices and choose kit.py init options first.")
    raw = path.read_bytes()
    p = json.loads(raw)
    validate(p)
    return p, digest(raw)


def sdk_path(root=ROOT, explicit=None):
    if explicit:
        return Path(explicit).resolve()
    env = os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT")
    if env:
        return Path(env)
    if os.getenv("LOCALAPPDATA") and (home() / "profile.json").is_file():
        sdk = load()[0].get("sdk")
        if sdk:
            return Path(sdk)
    hint = root / ".local/android-sdk.txt"
    if hint.is_file():
        return Path(hint.read_text(encoding="utf-8-sig").strip())
    return Path(os.getenv("LOCALAPPDATA", str(Path.home()))) / "Android/Sdk"


def adb_path(sdk):
    exe = sdk / "platform-tools/adb.exe"
    return str(exe) if exe.is_file() else shutil.which("adb")


def command(*args, timeout=20):
    try:
        return sp.check_output(args, timeout=timeout, stderr=sp.PIPE).decode("utf-8").strip()
    except (OSError, sp.SubprocessError, UnicodeError):
        raise SystemExit("Command failed: " + Path(args[0]).name + ". Check connection, permissions and tools.") from None


def connections(adb):
    rows = {}
    for line in command(adb, "devices", "-l").splitlines():
        m = re.fullmatch(r"(\S+)\s+device\s+.*\btransport_id:(\d+)\s*", line)
        if m:
            number = int(m[2])
            check(number not in rows and m[1] not in rows.values(), "Ambiguous ADB connection")
            rows[number] = m[1]
    return rows


def identify(adb, number, serial):
    def prop(name):
        return command(adb, "-t", str(number), "shell", "getprop", name)
    info = {key: prop("ro.product." + key) for key in FIELDS}
    check(info["model"] and info["device"], "Incomplete device identity")
    info["emulator"] = serial.startswith("emulator-") or prop("ro.kernel.qemu") == "1"
    # Wireless ADB names and emulator ports are transient. Never persist raw serials.
    if info["emulator"]:
        identity = "avd:" + (prop("ro.boot.qemu.avd_name") or serial)
    else:
        identity = prop("ro.serialno")
        check(identity and identity.lower() != "unknown", "Physical device identity unavailable")
    info["id"] = digest(json.dumps([identity, info["model"], info["device"]]).encode())
    check(connections(adb).get(number) == serial, "Device reconnected, rediscover")
    return info


def scan(adb):
    devices = {n: identify(adb, n, s) for n, s in connections(adb).items()}
    check(len({d["id"] for d in devices.values()}) == len(devices), "Use one ADB connection per device")
    return devices


def resolve(adb, number, profile, role="test", serial=None):
    check(adb, "ADB unavailable")
    rows = connections(adb)
    if serial:
        number = next((i for i, s in rows.items() if s == serial), None)
    check(number in rows, "Authorized target missing")
    from device_gate import device_key, require_claims
    require_claims([device_key(number)])
    device = identify(adb, number, rows[number])
    binding = next((d for d in profile["devices"] if d["id"] == device["id"] and d["role"] == role), None)
    # A successful empty market name at enrollment may be filled by the exact model.
    if binding and not binding["marketname"] and device["marketname"] == device["model"]:
        device["marketname"] = ""
    check(binding == dict(device, role=role), "Unregistered device, identity changed or role forbidden")
    return number, device


def test_target(number, adb=None, serial=None):
    p, _ = load()
    adb = adb or adb_path(sdk_path())
    if not policy().get("orderedAcceptance"):
        p = dict(p, devices=[dict(d, role="test") for d in p["devices"]])
    return adb, resolve(adb, number, p, serial=serial)[0]


def describe(args):
    sdk = sdk_path(explicit=args.sdk)
    adb = adb_path(sdk)
    key = home().parent / "mobile.p12"
    result = dict(tools={k: bool(shutil.which(k)) for k in ("git", "javac", "java", "node", "pwsh", "keytool")},
                  sdk36=(sdk / "platforms/android-36/android.jar").is_file(),
                  buildTools=(sdk / "build-tools/36.0.0/apksigner.bat").is_file(),
                  signingPair=key.is_file() and key.with_suffix(".p12.pass").is_file(),
                  adb=bool(adb), configured=False, policy=policy())
    if result["tools"]["git"] and (ROOT / ".git").exists():
        try:
            target = command("git", "-C", str(ROOT), "remote", "get-url", "--push", "--all", "origin")
            result["officialOrigin"] = target.removesuffix(".git") in OFFICIAL
            result["main"] = command("git", "-C", str(ROOT), "branch", "--show-current") == "main"
        except SystemExit:
            result["officialOrigin"] = False
    if (home() / "profile.json").exists():
        p, revision = load()
        registered = p["devices"]
        result.update(configured=True, role=p["role"], revision=revision[:12],
                      bindings=[summary(d) for d in registered])
    if adb and not args.offline:
        try:
            result["online"] = [dict(summary(d), transport=n) for n, d in scan(adb).items()]
        except SystemExit as exc:
            result["discoveryError"] = str(exc)
    print(json.dumps(result, ensure_ascii=False, indent=2))


def summary(d):
    return dict(pick=d["id"][:12], name=d["marketname"] or d["model"],
                model=d["model"], device=d["device"], emulator=d["emulator"], role=d.get("role"))


def official():
    def git(*args):
        return command("git", "-C", str(ROOT), *args)
    check(git("remote", "get-url", "--push", "--all", "origin").removesuffix(".git") in OFFICIAL
          and git("branch", "--show-current") == "main", "Official main and a single official push target required")
    git("push", "--dry-run", "origin", "HEAD:refs/heads/main")


def signer(sdk, apk):
    output = command(sdk / "build-tools/36.0.0/apksigner.bat", "verify", "--print-certs", apk)
    matches = re.findall(r"certificate SHA-256 digest:\s*([0-9a-fA-F]{64})", output)
    check(len(matches) == 1, "Expected one verified APK certificate")
    return matches[0].upper()


def certificate():
    key = home().parent / "mobile.p12"
    try:
        public = sp.check_output(["keytool", "-exportcert", "-keystore", key, "-storepass:file",
                                  key.with_suffix(".p12.pass"), "-alias", "lan"], stderr=sp.PIPE, timeout=15)
    except (OSError, sp.SubprocessError):
        raise SystemExit("Cannot verify existing signing pair") from None
    return digest(public)


def publisher(args):
    p, _ = load()
    check(p["role"] == "maintainer", "Maintainer profile required")
    if policy().get("publisherRequiresSigning"):
        check(certificate() == p["certificate"], "Maintainer signing identity required")
        print("Maintainer signing identity verified")
    official()
    print("Maintainer, origin, main and push dry-run verified")


def save(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as f:
        f.write(json.dumps(data, ensure_ascii=False, indent=2).encode())
    Path(f.name).replace(path)


def exclusive(fn):
    """Serialize setup, result changes and installs across checkouts on this PC."""
    @wraps(fn)
    def run(args):
        if os.name != "nt":
            return fn(args)
        import msvcrt
        home().parent.mkdir(parents=True, exist_ok=True)
        with (home().parent / "development.lock").open("a+b") as lock:
            lock.seek(0)
            try:
                msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
            except OSError:
                raise SystemExit("Another PC configuration or deployment operation is running") from None
            return fn(args)
    return run


@exclusive
def initialize(args):
    path = home() / "profile.json"
    previous = load() if path.exists() else None
    check((previous[1][:12] if previous else None) == args.replace, "Check current profile with devices before replacing")
    sdk = sdk_path(explicit=args.sdk)
    picks = args.test + ([args.primary] if args.primary else [])
    check(len(set(picks)) == len(picks), "Each selected device must have exactly one role")
    check(bool(picks) != args.none, "Select devices or explicitly choose --none")
    adb = adb_path(sdk)
    check(not picks or adb, "ADB unavailable")
    online = list(scan(adb).values()) if picks else []
    p = dict(schema=1, role="maintainer" if args.maintainer else "contributor",
             sdk=str(sdk) if sdk.is_dir() else None, devices=[])
    for pick in picks:
        found = [d for d in online if d["id"][:12] == pick]
        check(len(found) == 1, "Selection changed or ambiguous. Run devices again.")
        p["devices"].append(dict(found[0], role="primary" if pick == args.primary else "test"))
    if args.maintainer:
        official()
    if args.maintainer and (picks or policy().get("publisherRequiresSigning")):
        p["certificate"] = certificate()
        check(p["certificate"] == signer(sdk, ROOT / "dist/Codex-LAN.apk"), "Existing build and signing pair differ")
        if previous and previous[0].get("certificate"):
            check(previous[0]["certificate"] == p["certificate"], "Signing identity changed")
    validate(p)
    check((load() if path.exists() else None) == previous, "Profile changed during setup")
    save(path, p)
    print("Saved", p["role"], "profile.", len(tests(p)), "required test devices.")


def candidate(folder, p, expected=None):
    apk = folder / "Codex-LAN.apk"
    sha = digest(apk.read_bytes())
    version, code, listed = (folder / "Codex-LAN.sha256").read_text("ascii").split()
    manifest = ET.parse(ROOT / "android/AndroidManifest.xml").getroot()
    ns = "{http://schemas.android.com/apk/res/android}"
    check([version, code, listed] == [manifest.get(ns+"versionName"), manifest.get(ns+"versionCode"), sha]
          and (expected is None or expected.upper() == sha), "APK, version or SHA-256 mismatch")
    package = command(sdk_path() / "build-tools/36.0.0/aapt2.exe", "dump", "badging", apk).partition("\n")[0]
    check(package.startswith("package: name='lan.codex.mobile' ")
          and f"versionCode='{code}'" in package and f"versionName='{version}'" in package,
          "Unexpected package or embedded version")
    if p["role"] == "maintainer":
        check(p.get("certificate"), "APK verification requires a signing identity")
        check(signer(sdk_path(), apk) == p["certificate"], "Unexpected signing certificate")
    return apk, sha, version, code


def installed(adb, n, sha):
    base = (adb, "-t", str(n), "shell")
    path = command(*base, "pm", "path", "lan.codex.mobile").removeprefix("package:")
    check(re.fullmatch(r"/[a-zA-Z0-9_+=./~-]+/base\.apk", path), "Expected installed single APK")
    check(command(*base, "sha256sum", path).split(" ")[0].upper() == sha, "Installed APK differs")


@exclusive
def process(args):
    check(args.transport is not None or not (args.passed or args.failed), "Select a test transport for results")
    p, rev = load()
    apk, sha, version, code = candidate(args.dist, p, args.sha256)
    rules = policy()
    ordered = rules.get("orderedAcceptance", False)
    # Independent checks must never count as ordered release evidence.
    path = home() / ("acceptance" if ordered else "checks") / (sha + ".json")
    required = [d["id"] for d in tests(p)]
    record = dict(profile=rev, apk=sha, version=version, code=code, passed=[])
    if path.exists():
        prior = json.loads(path.read_bytes())
        if prior.get("profile") == rev:
            passed = prior.get("passed")
            check(isinstance(passed, list) and passed == [key for key in required if key in passed]
                  and (not ordered or passed == required[:len(passed)])
                  and prior == dict(record, passed=passed), "Invalid acceptance record")
            record = prior
    passed = record["passed"]
    ready = bool(required) and passed == required
    if args.transport is None:
        print(json.dumps(dict(version=version, code=code, sha256=sha, ready=ready, ordered=ordered,
                              tests=[dict(summary(d), passed=d["id"] in passed) for d in tests(p)]),
                         ensure_ascii=False))
        return
    adb = adb_path(sdk_path())
    role = "primary" if args.primary else "test"
    n, d = resolve(adb, args.transport, p, role)
    if args.primary:
        check(not ordered or ready, "All required devices must pass first")
    else:
        index = required.index(d["id"])
        check(not ordered or index <= len(passed), "Complete earlier tests first")
        remaining = passed[:index] if ordered else [key for key in passed if key != d["id"]]
    check(args.sha256, "Supply the reviewed APK --sha256")
    if args.deploy:
        # Keep the verified bytes stable even when another build replaces dist.
        with tempfile.TemporaryDirectory() as tmp:
            copy = Path(tmp) / apk.name
            copy.write_bytes(apk.read_bytes())
            check(digest(copy.read_bytes()) == sha, "APK changed")
            check(load()[1] == rev and policy() == rules, "Profile or policy changed")
            if args.primary and ordered:
                check(json.loads(path.read_bytes()) == record, "Acceptance changed")
            elif not args.primary and remaining != passed:
                record["passed"] = remaining
                save(path, record)
            check(resolve(adb, n, p, role) == (n, d), "Selected device changed before installation")
            result = command(adb, "-t", str(n), "install", "-r", copy, timeout=180)
            check("Success" in result.splitlines(), "Install failed. Keep existing application data.")
            installed(adb, n, sha)
            print("Installed and verified", version, role)
        return
    check(args.passed or args.failed, "Record an explicit --passed or --failed result")
    if args.passed:
        installed(adb, n, sha)
        check(resolve(adb, n, p) == (n, d), "Selected device changed during verification")
    check(load()[1] == rev and policy() == rules, "Profile or policy changed")
    record["passed"] = [key for key in required if key in remaining or (args.passed and key == d["id"])]
    save(path, record)
    print("Accepted" if args.passed else "Invalidated", version, str(len(record["passed"]))+"/"+str(len(required)))


def register(sub):
    sub.add_parser("publisher", help="Preflight official Git publication without pushing").set_defaults(run=publisher)
    d = sub.add_parser("devices", help="Discover tools and authorized devices without enrollment")
    d.add_argument("--offline", action="store_true", help="Read profile without ADB")
    d.add_argument("--sdk")
    d.set_defaults(run=describe)
    i = sub.add_parser("init", help="Enroll selected pick codes in test order, or --none")
    i.add_argument("--test", action="append", default=[])
    i.add_argument("--primary")
    i.add_argument("--none", action="store_true")
    i.add_argument("--sdk")
    i.add_argument("--maintainer", action="store_true")
    i.add_argument("--replace", help="Current revision shown by devices")
    i.set_defaults(run=initialize)
    for deploy in (False, True):
        c = sub.add_parser("deploy" if deploy else "acceptance")
        c.add_argument("--dist", type=Path, default=ROOT / "dist")
        c.add_argument("--transport", type=int, required=deploy)
        c.add_argument("--sha256", required=deploy)
        if deploy:
            c.add_argument("--primary", action="store_true")
        else:
            outcome = c.add_mutually_exclusive_group()
            outcome.add_argument("--passed", action="store_true")
            outcome.add_argument("--failed", action="store_true")
        c.set_defaults(run=process, deploy=deploy, primary=False, passed=False, failed=False)
