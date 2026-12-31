"""Materialize HEAD plus explicitly selected whole files without touching the Git index."""
import argparse
from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path, PurePosixPath
import re
import subprocess
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]


def git(*args):
    return subprocess.check_output(["git", "--literal-pathspecs", *args], cwd=ROOT)


def head():
    return git("rev-parse", "--verify", "HEAD").decode("ascii").strip()


def names(*args):
    return set(git(*args).decode("utf-8").split("\0")) - {""}


def checked(root, name):
    key = PurePosixPath(name)
    if (not key.parts or key.as_posix() != name or key.is_absolute() or ".." in key.parts
            or ":" in name or "\\" in name or any(x.lower() == ".git" for x in key.parts)):
        raise ValueError(f"Invalid relative file: {name}")
    file = root / name
    if file.resolve() != file or file.is_symlink() or not file.resolve().is_relative_to(root):
        raise ValueError(f"Redirected path: {name}")
    return file


def fingerprint(file):
    return sha256(file.read_bytes()).hexdigest() if file.exists() else None


def inputs(root):
    # Generated test logs, build outputs and compiler caches are not inputs.
    result = {}
    for file in root.rglob("*"):
        path = file.relative_to(root).as_posix()
        if path.startswith(("work/", "dist/", "iroh/target/")) or "__pycache__" in file.parts:
            continue
        if file.is_file():
            result[path] = fingerprint(checked(root, path))
    return result


def create(folder, files):
    base = head()
    src = folder / "src"
    visible = names("ls-files", "-z", "--cached", "--others", "--exclude-standard")
    tracked = names("ls-tree", "-r", "-z", "--name-only", base)
    selected = {}
    for name in files:
        file = checked(ROOT, name)
        if name not in visible | tracked or (not file.is_file() and name not in tracked):
            raise ValueError(f"Not a source file or ignored: {name}")
        selected[name] = file.read_bytes() if file.exists() else None
    folder.mkdir(parents=True, exist_ok=False)
    src.mkdir()
    with ZipFile(BytesIO(git("archive", "--format=zip", base))) as archive:
        for item in archive.infolist():
            if item.is_dir() or item.filename in selected:
                continue
            if (item.external_attr >> 16) & 0o170000 == 0o120000:
                raise ValueError("Symbolic links are not supported")
            target = checked(src, item.filename)
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(archive.read(item))
    for name, content in selected.items():
        if content is not None:
            target = checked(src, name)
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(content)
    if (ROOT / ".local/iroh.enabled").is_file():
        (src / ".local").mkdir(exist_ok=True)
        (src / ".local/iroh.enabled").touch()
    record = dict(base=base, files=sorted(selected), inputs=inputs(src))
    (folder / "snapshot.json").write_text(json.dumps(record, indent=2), encoding="utf-8")
    verify(folder, False)


def verify(folder, staged):
    record = json.loads(checked(folder, "snapshot.json").read_text(encoding="utf-8"))
    src = checked(folder, "src")
    selected = record["files"]
    if inputs(src) != record["inputs"]:
        raise ValueError("Snapshot input changed. Recreate and retest.")
    if (ROOT / ".local/iroh.enabled").is_file() != (src / ".local/iroh.enabled").is_file():
        raise ValueError("Iroh build setting changed")
    for name in selected:
        if fingerprint(checked(ROOT, name)) != record["inputs"].get(name):
            raise ValueError(f"Working file changed: {name}")
    if staged:
        pending = names("diff", "--cached", "--name-only", "--no-renames", "-z", "HEAD")
        if not pending or pending != set(selected) or git("diff", "--name-only", "-z", "--", *selected):
            raise ValueError("Staged changes do not match selected whole files")
    if record["base"] != head():
        raise ValueError("HEAD changed. Recreate on the new base and retest.")
    print("Verified", record["base"], src.relative_to(ROOT), len(selected), "selected files")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="action", required=True)
    for action in ("create", "verify"):
        command = sub.add_parser(action)
        command.add_argument("name", help="Unique, new subdirectory of work/")
        if action == "create":
            command.add_argument("files", nargs="+", help="Repository-relative whole files, use /")
        else:
            command.add_argument("--staged", action="store_true", help="Also match the complete staged set")
    args = parser.parse_args()
    if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9_-]{0,62}", args.name):
        parser.error("Use a simple work directory name")
    try:
        if Path(git("rev-parse", "--show-toplevel").decode().strip()).resolve() != ROOT:
            raise ValueError("Run from the original repository")
        folder = checked(ROOT, "work/" + args.name)
        if args.action == "create":
            create(folder, args.files)
        else:
            verify(folder, args.staged)
    except (ValueError, OSError, subprocess.CalledProcessError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()
