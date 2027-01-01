"""Codex LAN adapter for CLS. Coordination never replaces CLS claims or authorizes deployment."""
import contextlib
import json
from pathlib import Path
import subprocess
import sys
import argparse
import copy
import hashlib
import time

import snapshot
import timing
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
        require(not active.get("candidate", {}).get("sha"), "Sealed candidate; review delivery first")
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
    folder = verify(c, args.cmd in ("finish", "pending_push"))
    if args.cmd == "regress":
        require(args.record == c["record"], "Candidate changed during tests")
        c["regression"] = True
        return c
    require(c.get("regression"), "Run regress on this candidate first")
    if args.cmd == "seal":
        from device_gate import require_claims
        require_claims(["@发布"])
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
    require(git("rev-list", "--parents", "-1", commit).split() == [commit, c["base"]]
            and (args.cmd == "pending_push" or git("rev-parse", "origin/main") == commit)
            and git("branch", "--show-current") == "main", "Check pushed main and candidate parent")
    changed = snapshot.names("diff", "--name-only", "--no-renames", "-z", c["base"], commit)
    require(files | {"README.md"} <= changed <= files | EXTRA, "Unexpected commit scope")
    require(not git("diff", "--name-only", commit, "--", *files), "Committed input differs")
    require(head() == commit, "HEAD moved")
    if args.cmd == "pending_push":
        return commit
    return batch.close(state, result=dict(commit=commit, sha=c["sha"]))


def remote_main():
    official = "https://github.com/CalesvolChen/codex-lan.git"
    require(git("remote", "get-url", "--all", "origin") == official
            and git("remote", "get-url", "--push", "--all", "origin") == official,
            "Check official origin")
    ref = git("ls-remote", "origin", "refs/heads/main").split()
    require(len(ref) == 2 and ref[1] == "refs/heads/main", "Missing remote main")
    return ref[0]


def resume(args, automatic=False):
    batch.who()
    state = batch.run(argparse.Namespace(cmd="status"))
    prior = state.get("active")
    require(prior and prior["id"] == args.batch and (automatic or args.reviewed), "Review current batch first")
    require(batch.departed(prior) if automatic else
            prior.get("paused") or time.time() - prior["seen"] > batch.STALE,
            "Leader still active")
    c = prior.get("candidate")
    require(c and git("branch", "--show-current") == "main", "Check candidate and main")
    commit = head()
    def staged_digest():
        return hashlib.sha256(subprocess.check_output(
            ["git", "diff", "--cached", "--binary", "--no-ext-diff"], cwd=ROOT)).digest()

    tree = staged_digest()
    staged = git("diff", "--cached", "--name-only")
    require(all(batch.valid(state["jobs"][n]) for n in prior["names"]), "Inputs changed")
    if commit == c["base"]:
        folder = verify(c)
        if staged:
            operate(state, argparse.Namespace(cmd="preflight", batch=args.batch))
    else:
        require(not staged, "Review staged changes first")
        operate(state, argparse.Namespace(cmd="pending_push"))
        folder = folder_for(c)
    if c.get("sha"):
        require(acceptance(folder) == c["sha"], "Receipt changed")
    remote = remote_main()
    if automatic and commit != c["base"] and remote == commit:
        args.cmd, args.commit = "reconcile", commit
        return reconcile(args, expected=prior)
    require(remote == c["base"], "Remote main moved; check reconcile")

    def transfer(live, command):
        require(live["active"] == prior and head() == commit
                and staged_digest() == tree, "Delivery changed; review again")
        active = live["active"]
        if automatic:
            require(batch.departed(active), "Owner or claims changed")
        batch.elect(active, time.time())
        if commit != c["base"]:
            active["phase"] = "pending_push"
        return active

    return batch.run(args, transfer)


def reconcile(args, expected=None):
    """Confirm an existing delivery without impersonating the previous leader."""
    reviewer = batch.who()
    state = batch.run(argparse.Namespace(cmd="status"))
    prior = copy.deepcopy(state.get("active"))
    require(prior and prior["id"] == args.batch and (expected is not None or args.reviewed),
            "Review current batch first")
    if expected is not None:
        require(prior == expected and batch.departed(prior), "Owner changed")
    c = prior.get("candidate") or {}
    require(c.get("sha") and head() == args.commit, "Expected sealed candidate and exact HEAD")
    require(git("rev-list", "--parents", "-1", args.commit).split() == [args.commit, c["base"]],
            "Expected single candidate parent")
    folder = folder_for(c)
    jobs = {n: copy.deepcopy(state["jobs"][n]) for n in prior["names"]}
    paths = {p for j in jobs.values() for p in j["files"]}
    require(all(j["state"] == "active" and batch.valid(j) for j in jobs.values())
            and paths | {MANIFEST} == set(json.loads((folder / "snapshot.json").read_bytes())["files"]),
            "Job inputs changed")
    require(acceptance(folder) == c["sha"], "Receipt changed")
    result = operate(state, argparse.Namespace(cmd="finish"))["result"]
    require(remote_main() == args.commit, "Remote main differs")

    def publish(live, command):
        if expected is not None:
            require(batch.departed(prior), "Owner or claims changed")
        require(live["active"] == prior and head() == git("rev-parse", "origin/main") == args.commit,
                "Batch or branch moved; review again")
        for n, job in jobs.items():
            require(dict(live["jobs"][n], seen=job["seen"]) == job, "Job changed")
        return batch.close(live, result=dict(result, reconciledBy=reviewer, candidate=c))

    return batch.run(args, publish)


def wait(args):
    result = batch.run(args)
    if result["state"] != "takeover":
        return result
    old = result["batch"]
    try:
        active = resume(argparse.Namespace(cmd="resume", batch=old, reviewed=False, automatic=True),
                        automatic=True)
    except (ValueError, KeyError, OSError, batch.sqlite3.Error, subprocess.CalledProcessError) as error:
        live = batch.run(argparse.Namespace(cmd="status")).get("active")
        if not live or live["id"] != old:
            return dict(state="follow", previous=old)
        return dict(batch.review(live, time.time()), reason="verification_failed",
                    check=str(error) if isinstance(error, ValueError) and not isinstance(error, json.JSONDecodeError)
                    else type(error).__name__)
    if "result" in active:
        return dict(state="reconciled", **active)
    return dict(state="leader", batch=active["id"], previous=old, names=active["names"],
                phase=active.get("phase", "frozen"), candidate=active["candidate"])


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
        live["active"]["phase"] = {"freeze": "frozen", "regress": "tested",
                                   "seal": "sealed", "preflight": "pending_commit"}[command.cmd]
        return result

    return batch.run(args, publish)


def prepare(args):
    """Pre-screen only caller-selected work while another batch owns publication."""
    def predecessor():
        state = batch.run(argparse.Namespace(cmd="status"))
        active = state.get("active")
        require(active and not active.get("paused") and not active.get("dispatch"),
                "Need a running predecessor")
        require(not any(j["owner"] == batch.who() and j["state"] in ("ready", "active")
                        for j in state["jobs"].values()), "Prepare before joining the queue")
        occupied = {p.casefold() for n in active["names"] for p in state["jobs"][n]["files"]}
        require(not occupied.intersection(p.casefold() for p in args.files), "Overlapping batch")
        return active["id"]

    previous = predecessor()
    base = head()
    files = batch.sources(args.files)
    folder = checked(ROOT, "work/" + batch.token(args.folder))
    snapshot.create(folder, files)
    require(base == head() and previous == predecessor() and batch.valid({"files": files})
            and all(fingerprint(checked(folder / "src", p)) == h for p, h in files.items()),
            "Preparation inputs changed")
    record = fingerprint(folder / "snapshot.json")
    subprocess.run([sys.executable, "-B", str(folder / "src/tools/agent/kit.py"),
                    "test", "--all"], cwd=ROOT, check=True, stdout=sys.stderr)
    verify(dict(folder=folder.name, record=record))
    require(previous == predecessor(), "Batch changed; recheck on current base")
    return dict(state="screened", base=base, predecessor=previous, official=False)


def device_plan(args):
    """Keep the private candidate, queue for publication only with required devices."""
    from device_gate import device_key, require_claims
    files = list(dict.fromkeys(device_key(n) for n in args.transport))
    if args.ordered:
        require(args.batch and not args.check and len(files) == len(args.transport) > 1,
                "Plan distinct ordered stages; check one transport at a time")
    if args.batch:
        info = batch.run(argparse.Namespace(cmd="inspect", batch=args.batch))
        active = info["batch"]
        require(active["leader"] == batch.who() and not active.get("paused"), "Check active leader")
        candidate = active.get("candidate") or {}
        require(candidate.get("regression") and not candidate.get("sha"), "Need tested unsealed candidate")
        require(candidate["base"] == head(), "HEAD changed; rebuild before device work")
        verify(candidate)
    if args.publish or args.batch:
        files.insert(0, "@发布")
    if args.check:
        require_claims(files, mandatory=True)
    if args.ordered:
        return dict(files=files[:2], later=files[2:], checked=False)
    return dict(files=files, checked=args.check)


def main():
    require(Path.cwd().resolve() == ROOT, "Run at the Codex LAN root")
    p, sub = batch.parser(generic=False)
    build = sub.add_parser("build")
    build.add_argument("batch")
    build.add_argument("--sdk", required=True)
    sub.add_parser("timeline").add_argument("name")
    prep = sub.add_parser("prepare")
    prep.add_argument("folder")
    prep.add_argument("files", nargs="+")
    plan = sub.add_parser("device-plan")
    plan.add_argument("--transport", type=int, nargs="+", required=True)
    plan.add_argument("--batch")
    plan.add_argument("--publish", action="store_true")
    plan.add_argument("--check", action="store_true")
    plan.add_argument("--ordered", action="store_true")
    arm = sub.add_parser("arm")
    arm.add_argument("batch")
    mode = arm.add_mutually_exclusive_group()
    mode.add_argument("--push", metavar="REVIEWED_COMMIT")
    mode.add_argument("--wake", action="store_true")
    mode.add_argument("--commit-tree", metavar="REVIEWED_TREE")
    arm.add_argument("--message")
    review = sub.add_parser("review")
    review.add_argument("batch")
    review.add_argument("--diff", action="store_true")
    deliver = sub.add_parser("deliver")
    deliver.add_argument("batch")
    deliver.add_argument("--commit-tree", required=True)
    deliver.add_argument("--message", required=True)
    repair = sub.add_parser("reconcile")
    repair.add_argument("batch")
    repair.add_argument("--commit", required=True)
    repair.add_argument("--reviewed", required=True, action="store_true")
    resume_cmd = sub.add_parser("resume")
    resume_cmd.add_argument("batch")
    resume_cmd.add_argument("--reviewed", required=True, action="store_true")
    for action in ("freeze", "regress", "seal", "preflight", "finish"):
        cmd = sub.add_parser(action)
        cmd.add_argument("batch")
        if action == "freeze":
            cmd.add_argument("folder")
        if action == "seal":
            cmd.add_argument("passed", nargs="+")
    args = p.parse_args()
    if args.cmd == "timeline":
        state = batch.run(argparse.Namespace(cmd="status"))
        job = state["jobs"].get(args.name)
        if not job or "startedAt" not in job or job["state"] not in ("active", "done", "rejected"):
            p.error("No timed batch for job")
        end = job.get("closedAt", time.time()) if job["state"] != "active" else time.time()
        changes = (state["active"] if job["state"] == "active" else job).get("transfers", [])
        result = timing.report(job["leaderOwner"], job["startedAt"], end, changes)
        result.update(queueSeconds=job["queuedSeconds"], state=job["state"],
                      totalSeconds=round(end-job["at"], 3),
                      transferred=bool(changes))
        print(json.dumps(result))
        return
    with timing.measure(args.cmd):
        execute(args, p)


def execute(args, p):
    try:
        if args.cmd == "build":
            from device_gate import require_claims
            inspect = argparse.Namespace(cmd="inspect", batch=args.batch)
            c = batch.run(inspect)["batch"].get("candidate") or {}
            require(c.get("regression") and not c.get("sha"), "Need tested unsealed candidate")
            require_claims(["@发布"])
            with contextlib.redirect_stdout(sys.stderr):
                folder = verify(c)
                apk = checked(folder, "src/dist/Codex-LAN.apk")
                prior = apk.stat().st_mtime_ns if apk.exists() else None
                subprocess.run(["pwsh", "-NoProfile", "-File", str(folder / "src/build.ps1"),
                                "-Sdk", str(Path(args.sdk).resolve(strict=True))],
                               cwd=ROOT, check=True, stdout=sys.stderr)
                require(batch.run(inspect)["batch"].get("candidate") == c, "Candidate replaced")
                verify(c)
                require(checked(folder, "src/dist/Codex-LAN.apk").stat().st_mtime_ns != prior,
                        "No fresh APK produced")
            print(json.dumps({"built": batch.digest(checked(folder, "src/dist/Codex-LAN.apk"))}))
            return
        if args.cmd == "device-plan":
            with contextlib.redirect_stdout(sys.stderr):
                result = device_plan(args)
            print(json.dumps(result))
            return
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
            if args.cmd == "prepare":
                result = prepare(args)
            elif args.cmd in ("arm", "review", "deliver"):
                import recovery
                result = getattr(recovery, args.cmd)(args)
            elif args.cmd == "wait":
                result = wait(args)
            elif args.cmd == "reconcile":
                result = reconcile(args)
            elif args.cmd == "resume":
                result = resume(args)
            elif args.cmd in ("freeze", "regress", "seal", "preflight", "finish"):
                result = transition(args)
            else:
                result = batch.run(args)
        print(json.dumps(result, ensure_ascii=False))
    except (ValueError, KeyError, OSError, batch.sqlite3.Error, subprocess.CalledProcessError) as error:
        p.error(str(error))


if __name__ == "__main__":
    main()
