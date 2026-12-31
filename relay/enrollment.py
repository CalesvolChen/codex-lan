"""Private relay operator console. Never accepts secrets as command arguments."""
import argparse
import getpass
import hashlib
import hmac
import json
import os
from pathlib import Path
import re
import secrets
import sys
import tempfile
import time


def update(path, operation):
    # A separate lock survives replacement of the data file.
    with path.with_suffix(path.suffix + ".lock").open("a+b") as lock:
        if os.name == "nt":
            import msvcrt
            lock.seek(0)
            msvcrt.locking(lock.fileno(), msvcrt.LK_LOCK, 1)
        else:
            import fcntl
            fcntl.flock(lock, fcntl.LOCK_EX)
        db = json.loads(path.read_bytes()) if path.exists() else {"version": 1, "invites": {}}
        if db["version"] != 1 or not isinstance(db["invites"], dict):
            raise ValueError("unsupported enrollment file")
        result = operation(db["invites"], int(time.time()))
        data = json.dumps(db, separators=(",", ":")).encode()
        if len(data) > 1048576:
            raise ValueError("enrollment file full")
        fd, tmp = tempfile.mkstemp(dir=path.parent)
        try:
            with os.fdopen(fd, "wb") as stream:
                stream.write(data)
                stream.flush()
                os.fsync(stream.fileno())
            os.replace(tmp, path)
        finally:
            Path(tmp).unlink(missing_ok=True)
        return result


def digest(code):
    return hashlib.sha256(code.encode()).hexdigest()


def issue(rows, now, kind, minutes=15, days=30):
    if kind not in ("computer", "mobile") or not 1 <= minutes <= 1440 or not 1 <= days <= 365:
        raise ValueError("invalid limits")
    key = secrets.token_hex(8)
    if key in rows:
        raise ValueError("retry issuance")
    code = key + "." + secrets.token_urlsafe(32)
    rows[key] = dict(kind=kind, digest=digest(code), expires=now + minutes * 60,
                     days=days, revoked=False)
    return code


def redeem(rows, now, code, endpoint, kind):
    key = code.partition(".")[0]
    row = rows.get(key)
    if (not row or row["revoked"] or row["kind"] != kind or now >= row["expires"]
            or "endpoint" in row or not secrets.compare_digest(row["digest"], digest(code))):
        raise ValueError("invalid or expired invite")
    return bind(rows, now, key, endpoint)


def approve(rows, now, request):
    if not re.fullmatch(r"CL1\.mobile\.[0-9a-f]{16}\.[0-9a-f]{64}\.[0-9a-f]{64}", request):
        raise ValueError("invalid request")
    _, kind, key, endpoint, proof = request.split(".")
    row = rows.get(key)
    if (not row or row["revoked"] or row["kind"] != kind or now >= row["expires"]
            or "endpoint" in row):
        raise ValueError("unavailable invite")
    body = request.rsplit(".", 1)[0].encode("ascii")
    expected = hmac.digest(bytes.fromhex(row["digest"]), body, "sha256").hex()
    if not secrets.compare_digest(expected, proof):
        raise ValueError("invalid proof")
    return bind(rows, now, key, endpoint)


def bind(rows, now, key, endpoint):
    row = rows[key]
    if not re.fullmatch("[0-9a-f]{64}", endpoint) or any(
            r.get("endpoint") == endpoint and not r["revoked"] and r["until"] > now
            for r in rows.values()):
        raise ValueError("invalid or already enrolled endpoint")
    del row["digest"]
    row.update(endpoint=endpoint, used=now, until=now + row["days"] * 86400)
    return key


def revoke(rows, key):
    rows[key]["revoked"] = True
    rows[key].pop("digest", None)
    return key


def listing(path):
    if not path.exists():
        print("暂无记录")
        return
    for key, row in json.loads(path.read_bytes())["invites"].items():
        end = row.get("until", row["expires"])
        state = ("已撤销" if row["revoked"] else "已到期" if end <= time.time() else
                 "已兑换" if "endpoint" in row else "待兑换")
        print(key, row["kind"], state, time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(end)))


def console(path):
    while True:
        print("\n中继邀请  ·  不授予项目访问权")
        choice = input("1 生成邀请   2 手动登记   3 查看记录   4 撤销   5 确认手机申请   0 退出\n> ").strip()
        try:
            if choice == "0":
                return
            if choice == "3":
                listing(path)
            elif choice == "5":
                request = getpass.getpass("移动端申请串 ").strip()
                if not re.fullmatch(r"CL1\.mobile\.[0-9a-f]{16}\.[0-9a-f]{64}\.[0-9a-f]{64}", request):
                    raise ValueError("invalid request")
                if input("确认登记邀请 " + request.split(".")[2] + "？输入 y 继续 ") == "y":
                    print("已登记", update(path, lambda rows, now: approve(rows, now, request)))
            elif choice == "4":
                key = input("要撤销的记录编号（留空取消） ").strip()
                if key and input("确认撤销？输入 y 继续 ") == "y":
                    print("已撤销", update(path, lambda rows, now: revoke(rows, key)))
            elif choice in ("1", "2"):
                kind = {"1": "mobile", "2": "computer"}[input("1 手机或平板   2 电脑\n> ")]
                if choice == "1":
                    days = int(input("使用天数 1–365（默认 30） ") or "30")
                    print("一次性邀请码，15 分钟内有效，仅显示一次")
                    print(update(path, lambda rows, now: issue(rows, now, kind, 15, days)))
                else:
                    endpoint = input("已核实的 Iroh 端点公钥 ").strip()
                    code = getpass.getpass("邀请码 ").strip()
                    print("已绑定", update(path, lambda rows, now: redeem(rows, now, code, endpoint, kind)))
        except (ValueError, KeyError):
            print("操作未完成，请核对输入、类型、有效期和兑换状态。")


def main():
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest="action", required=True)
    create = sub.add_parser("issue")
    create.add_argument("--minutes", type=int, default=15)
    create.add_argument("--days", type=int, default=30)
    for cmd in (create, sub.add_parser("redeem")):
        cmd.add_argument("kind", choices=("mobile", "computer"))
    sub.add_parser("list")
    sub.add_parser("console")
    sub.add_parser("revoke").add_argument("id")
    args = parser.parse_args()
    path = Path(os.environ.get("CODEX_LAN_ENROLLMENT", ""))
    if not path.is_absolute() or path.is_symlink() or path.resolve().is_relative_to(Path(__file__).resolve().parents[1]):
        parser.error("set CODEX_LAN_ENROLLMENT to a dedicated absolute file outside checkout")
    if args.action == "console":
        if not sys.stdin.isatty() or not sys.stdout.isatty():
            parser.error("console requires an interactive terminal")
        console(path)
    elif args.action == "list":
        listing(path)
    elif args.action == "issue":
        if not sys.stdout.isatty():
            parser.error("issue requires an interactive terminal")
        print(update(path, lambda rows, now: issue(rows, now, args.kind, args.minutes, args.days)))
    elif args.action == "redeem":
        if not sys.stdin.isatty():
            parser.error("redeem requires an interactive terminal")
        endpoint = input("Iroh public endpoint ID: ").strip()
        code = getpass.getpass("Invite: ").strip()
        print(update(path, lambda rows, now: redeem(rows, now, code, endpoint, args.kind)))
    else:
        print(update(path, lambda rows, now: revoke(rows, args.id)))


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, OSError, TypeError) as error:
        sys.exit("Enrollment operation failed: " + type(error).__name__)
