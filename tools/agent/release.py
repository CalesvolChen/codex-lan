"""Codex LAN adapter for CLS. Coordination never replaces CLS claims or authorizes deployment."""
import contextlib
import json
from pathlib import Path
import subprocess
import sys
import argparse
import copy
import time

import snapshot
from snapshot import ROOT, head, checked, fingerprint

sys.path.insert(0, str(ROOT / "skills/cls/scripts"))
import batch
from batch import require, git

MANIFEST = "android/AndroidManifest.xml"
EXTRA = {"README.md", "aoci.txt", "aoci.meta.txt", "aoci.code.txt", ".aoci/baseline.json"}
batch.DATABASE = "lan.db"


def folder_for(candidate):
    folder = checked(ROOT, "work/" + batch.token(candidate["folder"]))
    require(fingerprint(checked(folder, "snapshot.json")) == candidate["record"], "Snapshot record drift")
    return folder


def verify(candidate, committed=False):
    folder = folder_for(candidate)
    if not committed:
        snapshot.verify(folder, False)
    else:
        src = checked(folder, "src")
        data = json.loads((folder / "snapshot.json").read_bytes())
        require(snapshot.inputs(src) == data["inputs"], "Snapshot changed after testing")
        for path in data["files"]:
            require(fingerprint(checked(ROOT, path)) == data["inputs"].get(path), "Working input changed")
    return folder


def acceptance(folder):
    apk = checked(folder, "src/dist/Codex-LAN.apk")
    sha = batch.digest(apk)
    info = json.loads(subprocess.check_output(
        [sys.executable, "-B", "tools/agent/kit.py", "acceptance", "--dist", str(apk.parent),
         "--sha256", sha], text=True, cwd=ROOT))
    require(info["ordered"] and info["ready"] and len(info["tests"]) >= 2
            and info["sha256"].lower() == sha, "Ordered device acceptance incomplete")
    return sha


def operate(state, args):
    active = state["active"]
    names = active["names"]
    jobs = state["jobs"]
    if args.cmd == "freeze":
        base = batch.verify_inputs(active, jobs)
        files = [p for n in names for p in jobs[n]["files"]]
        require(not ({MANIFEST, *EXTRA} & set(files)), "Reserve shared files for the leader")
        folder = checked(ROOT, "work/" + batch.token(args.folder))
        snapshot.create(folder, files + [MANIFEST])
        require(base == batch.verify_inputs(active, jobs), "Rebuild after baseline change")
        active["candidate"] = dict(folder=args.folder, base=base,
                                   record=batch.digest(folder / "snapshot.json"))
        return active
    c = active.get("candidate")
    require(c, "Freeze a fresh candidate first")
    folder = verify(c, args.cmd == "finish")
    if args.cmd == "regress":
        require(args.record == c["record"], "Candidate changed during tests")
        c["regression"] = True
        return c
    require(c.get("regression"), "Run regress on this candidate first")
    if args.cmd == "seal":
        require(len(args.passed) == len(names) and set(args.passed) == set(names),
                "Report every feature only after its phone and tablet checks pass")
        c["sha"] = acceptance(folder)
        verify(c)
        return c
    require(c.get("sha") and c["sha"] == batch.digest(checked(folder, "src/dist/Codex-LAN.apk"))
            == batch.digest(checked(ROOT, "dist/Codex-LAN.apk")), "Unsealed or different APK")
    require(checked(ROOT, "dist/Codex-LAN.sha256").read_bytes()
            == checked(folder, "src/dist/Codex-LAN.sha256").read_bytes(), "Different sidecar")
    commit = head()
    files = set(json.loads((folder / "snapshot.json").read_bytes())["files"])
    if args.cmd == "preflight":
        staged = snapshot.names("diff", "--cached", "--name-only", "--no-renames", "-z", commit)
        require(files | {"README.md"} <= staged <= files | EXTRA, "Unexpected staged scope")
        require(not git("diff", "--name-only", "--", *files), "Staged source differs")
        return dict(batch=args.batch, sha=c["sha"], staged=sorted(staged))
    require(git("rev-parse", commit + "^") == c["base"]
            and git("rev-parse", "origin/main") == commit
            and git("branch", "--show-current") == "main", "Check pushed main and candidate parent")
    changed = snapshot.names("diff", "--name-only", "--no-renames", "-z", c["base"], commit)
    require(files | {"README.md"} <= changed <= files | EXTRA, "Unexpected commit scope")
    require(not git("diff", "--name-only", commit, "--", *files), "Committed input differs")
    require(head() == commit, "HEAD moved")
    return batch.close(state, result=dict(commit=commit, sha=c["sha"]))


def transition(args):
    # Snapshot creation, two complete input walks and APK checks can take minutes.
    # Keep the queue available to waiters. Publish only to the same generation.
    state = batch.run(argparse.Namespace(cmd="status"))
    prior = copy.deepcopy(state.get("active", {}).get("candidate"))
    result = batch.operate(state, args, time.time(), operate)

    def publish(live, command):
        require(live["active"].get("candidate") == prior, "Candidate replaced; review again")
        if command.cmd == "finish":
            require(head() == result["result"]["commit"], "HEAD changed")
            return batch.close(live, result=result["result"])
        candidate = state["active"]["candidate"]
        require(head() == candidate["base"], "HEAD changed")
        live["active"]["candidate"] = candidate
        return result

    return batch.run(args, publish)


def main():
    require(Path.cwd().resolve() == ROOT, "Run at the Codex LAN root")
    p, sub = batch.parser(generic=False)
    for action in ("freeze", "regress", "seal", "preflight", "finish"):
        cmd = sub.add_parser(action)
        cmd.add_argument("batch")
        if action == "freeze":
            cmd.add_argument("folder")
        if action == "seal":
            cmd.add_argument("passed", nargs="+")
    args = p.parse_args()
    try:
        if args.cmd == "wait":
            require(0 <= args.window <= 90 and 0 <= args.seconds <= 1200, "Invalid wait")
        if args.cmd == "regress":
            info = batch.run(argparse.Namespace(cmd="inspect", batch=args.batch))
            c = info["batch"].get("candidate")
            require(c, "Freeze a fresh candidate first")
            with contextlib.redirect_stdout(sys.stderr):
                folder = verify(c)
            args.record = c["record"]
            subprocess.run([sys.executable, "-B", str(folder / "src/tools/agent/kit.py"),
                            "test", "--all"], cwd=ROOT, check=True, stdout=sys.stderr)
        with contextlib.redirect_stdout(sys.stderr):
            if args.cmd in ("freeze", "regress", "seal", "preflight", "finish"):
                result = transition(args)
            else:
                result = batch.run(args)
        print(json.dumps(result, ensure_ascii=False))
    except (ValueError, KeyError, OSError, batch.sqlite3.Error, subprocess.CalledProcessError) as error:
        p.error(str(error))


if __name__ == "__main__":
    main()
