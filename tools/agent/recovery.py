"""One batch, one short-lived local watcher. No daemon and no queue-supplied commands."""
import argparse
import json
import os
import subprocess
import sys
import time
import tempfile
from pathlib import Path

import release as lan
from release import batch, git, head, require, ROOT

GRACE = {"本轮结束": 30, "中断或关闭": 10}


def status():
    return batch.run(argparse.Namespace(cmd="status"))


def update(prior, change):
    def apply(state, args):
        require(state["active"] == prior, "Stale recovery generation")
        return change(state)
    return batch.run(argparse.Namespace(cmd="local_transition", batch=prior["id"]), apply)


def idle(active, jobs, turns, now):
    owners = {active["leader"]} | {jobs[n]["owner"] for n in active["names"]}
    for job in jobs.values():
        if job["state"] == "ready":
            owners.add(job["owner"])
    for owner in owners:
        row = turns.get(owner)
        if not row or not row[0] or row[1] != 0 or row[2] not in GRACE or row[3] or row[4]:
            return False
        if owner == active["leader"] and (row[0] != active["turn"] or row[2] != "本轮结束"):
            return False
        if now < row[5] / 1000 + GRACE[row[2]]:
            return False
    # Once sealed, this process only reads the receipt and never operates a device.
    candidate = active.get("candidate", {})
    resources = ("@发布", "@版本管理") if candidate.get("sha") else ("@发布", "@版本管理", "@设备")
    protected = {lan.MANIFEST, *lan.EXTRA, "dist/Codex-LAN.apk", "dist/Codex-LAN.sha256"}
    protected.update(p for n in active["names"] for p in jobs[n].get("files", {}))
    if candidate.get("folder"):
        protected.add("work/" + candidate["folder"])
    for row in turns.values():
        if not row[1]:
            continue
        if any(f.startswith(resources) for f in row[4]):
            return False
        if not any(not f.startswith("@") for f in row[4]):
            continue
        prefix = ROOT.relative_to(row[7]).as_posix()
        paths = {((prefix + "/" if prefix != "." else "") + p).casefold() for p in protected}
        for f in row[4]:
            key = f.casefold()
            if any(key == p or key.startswith(p + "/") or p.startswith(key + "/") for p in paths):
                return False
    return True


def inspect_delivery(state, active):
    c = active["candidate"]
    require(c.get("sha") and c.get("regression") and git("branch", "--show-current") == "main",
            "Check sealed candidate and main")
    folder = lan.folder_for(c)
    jobs = [state["jobs"][n] for n in active["names"]]
    require(all(j["state"] == "active" and batch.valid(j) for j in jobs), "Changed job")
    files = set(json.loads((folder / "snapshot.json").read_bytes())["files"])
    require(files == {lan.MANIFEST} | {p for j in jobs for p in j["files"]}, "Scope changed")
    commit = head()
    if commit == c["base"]:
        lan.operate(state, argparse.Namespace(cmd="preflight", batch=active["id"]))
    else:
        require(not git("diff", "--cached", "--name-only"), "Foreign staging")
        lan.operate(state, argparse.Namespace(cmd="pending_push"))
    require(lan.acceptance(folder) == c["sha"], "Receipt changed")
    require(commit == head(), "HEAD moved")
    return commit


def wake(active, row):
    request = dict(thread=os.environ["CODEX_THREAD_ID"], turn=row[6],
                   cwd=str(row[7]), batch=active["id"])
    sent = subprocess.check_output(["node", str(ROOT / "desktop/release-wake.mjs")],
                                   input=json.dumps(request), text=True, timeout=70)
    require(json.loads(sent).get("sent") is True, "No wake receipt")


def publisher():
    subprocess.run([sys.executable, "-B", "tools/agent/kit.py", "publisher"],
                   check=True, stdout=subprocess.DEVNULL, timeout=60)


def staged_tree(base):
    require(head() == base and git("branch", "--show-current") == "main", "Baseline changed")
    for marker in ("MERGE_HEAD", "CHERRY_PICK_HEAD", "REVERT_HEAD", "rebase-apply", "rebase-merge",
                   "sequencer", "index.lock"):
        require(not Path(git("rev-parse", "--git-path", marker)).exists(), "Git operation in progress")
    git("diff", "--cached", "--check", base)
    return git("write-tree")


def review(args):
    state = status()
    a = state.get("active")
    require(a and a["id"] == args.batch and a["leader"] == batch.who()
            and not a.get("paused") and not a.get("dispatch"), "Check current leader and batch")
    base = a["candidate"]["base"]
    tree = staged_tree(base)
    require(inspect_delivery(state, a) == base == lan.remote_main(), "Review baseline changed")
    paths = git("diff", "--cached", "--no-renames", "--name-status", base).splitlines()
    if args.diff:
        subprocess.run(["git", "diff", "--cached", "--no-ext-diff", "--no-textconv", base],
                       check=True, stdout=sys.stderr)
    require(status().get("active") == a and staged_tree(base) == tree, "Review drift")
    return dict(batch=a["id"], jobs=a["names"], base=base, tree=tree, staged=paths,
                sha=a["candidate"]["sha"], verified=["snapshot","regression","receipt","dist","remote"],
                resumed=bool(a.get("wakeSent")))


def authorization(args):
    tree = args.commit_tree
    require(bool(tree) == bool(args.message), "Supply reviewed tree and message together")
    if tree:
        require(0 < len(args.message.strip()) <= 160 and args.message.isprintable(), "Invalid message")
        return dict(tree=tree, message=args.message)


def ensure_current(locked, background):
    state = status()
    require(state.get("active") == locked, "Release changed")
    turns = batch.board_turns(True)
    if background:
        require(idle(locked, state["jobs"], turns, time.time()), "New activity before delivery")
    else:
        row = turns.get(batch.who())
        require(row and row[1] and {"@版本管理", "@发布"} <= set(row[4]), "Claim Git and release first")
    return state


def commit_reviewed(locked, approval, background):
    base, tree = locked["candidate"]["base"], approval["tree"]
    require(staged_tree(base) == tree, "Staged tree changed")
    publisher()
    require(lan.remote_main() == base, "Remote moved")
    # Keep a concurrent git add out of this commit. Leave the user's index untouched.
    with tempfile.TemporaryDirectory() as folder:
        env = dict(os.environ, GIT_INDEX_FILE=str(Path(folder) / "index"))
        subprocess.run(["git", "read-tree", tree], env=env, check=True)
        state = ensure_current(locked, background)
        require(inspect_delivery(state, locked) == base and staged_tree(base) == tree, "Review drift")
        ensure_current(locked, background)
        subprocess.run(["git", "commit", "-m", approval["message"]], env=env,
                       check=True, stdout=subprocess.DEVNULL, timeout=60)
    commit = head()
    require(git("rev-parse", commit + "^{tree}") == tree
            and git("rev-list", "--parents", "-1", commit).split() == [commit, base],
            "Committed tree or parent changed")
    return commit


def publish(commit, locked, background=True):
    publisher()
    require(head() == commit and lan.remote_main() == git("rev-parse", commit + "^"),
            "Publication baseline changed")
    state = status()
    require(state.get("active") == locked and inspect_delivery(state, locked) == commit,
            "Release changed during publisher check")
    ensure_current(locked, background)
    subprocess.run(["git", "push", "--no-follow-tags", "origin", commit + ":refs/heads/main"],
                   check=True, timeout=90, stdin=subprocess.DEVNULL)


def deliver(args):
    state = status()
    a = state.get("active")
    require(a and a["id"] == args.batch and a["leader"] == batch.who() and a.get("wakeSent")
            and not a.get("paused") and not a.get("dispatch"), "Check wake receipt and leader")
    return recover(state, a, None, False, authorization(args), background=False)


def recover(state, expected, allow_push, allow_wake, approval=None, background=True):
    active = state["active"]
    c = active["candidate"]
    commit = inspect_delivery(state, active)
    remote = lan.remote_main()
    if commit != c["base"] and remote == commit:
        action = "reconcile"
    elif remote == c["base"] and commit != remote and commit == allow_push:
        action = "push"
    elif approval and remote == commit == c["base"] and staged_tree(commit) == approval["tree"]:
        action = "commit"
    elif remote == c["base"] and commit == remote and allow_wake and not allow_push:
        action = "wake"
    else:
        raise ValueError("Unapproved commit or remote drift")
    require(active == expected, "Batch changed")
    turns = batch.board_turns(True)
    if background:
        require(idle(active, state["jobs"], turns, time.time()), "Activity changed")
    else:
        require(action == "commit" and active.get("wakeSent"), "Expected reviewed wake")
        ensure_current(active, False)

    def reserve(live):
        a = live["active"]
        require(not a.get("dispatch") and not a.get("paused") and (not background or not a.get("wakeAttempt")),
                "Already dispatched or paused")
        if background:
            require(idle(a, live["jobs"], batch.board_turns(True), time.time()), "No longer idle")
        a["dispatch"] = action
        if action == "wake":
            a["wakeAttempt"] = time.time()
        return a

    locked = update(expected, reserve)
    try:
        require(head() == commit, "HEAD moved")
        if action == "wake":
            wake(locked, turns[active["leader"]])
            def received(live):
                live["active"].pop("dispatch")
                live["active"]["wakeSent"] = time.time()
            update(locked, received)
        else:
            if action == "commit":
                commit = commit_reviewed(locked, approval, background)
                publish(commit, locked, background)
            elif action == "push":
                publish(commit, locked)
            require(lan.remote_main() == commit, "Remote confirmation required")
            require(inspect_delivery(state, active) == commit, "Commit changed")
            result = dict(commit=commit, sha=c["sha"], local=action, candidate=c)
            if action == "commit":
                result.update(tree=approval["tree"], background=background)
            update(locked, lambda live: batch.close(live, result=result))
            if not background:
                return result
        return action
    except Exception:
        def uncertain(live):
            a = live["active"]
            a.pop("dispatch")
            a["paused"] = "check_" + action
        update(locked, uncertain)
        raise


def watch(expected, push, notify, approval=None):
    end = time.monotonic() + 7200
    while time.monotonic() < end:
        state = status()
        active = state.get("active")
        if not active or active["id"] != expected["id"] or active.get("paused"):
            return "retired"
        if active != expected:
            return "changed"
        turns = batch.board_turns(True)
        owner = turns.get(active["leader"])
        if owner and owner[0] == active["turn"] and owner[1] == 0 and owner[2] != "本轮结束":
            update(expected, lambda live: live["active"].update(paused="check_interruption"))
            return "interrupted"
        if idle(active, state["jobs"], turns, time.time()):
            try:
                return recover(state, expected, push, notify, approval)
            except Exception:
                if status().get("active") == expected:
                    update(expected, lambda live: live["active"].update(paused="check_delivery"))
                raise
        time.sleep(2)
    return "expired"


def prepare(bid, push, notify):
    state = status()
    active = state.get("active")
    require(active and active["id"] == bid and active["leader"] == batch.who()
            and active.get("turn") and not active.get("paused") and not active.get("dispatch")
            and not active.get("wakeAttempt"), "Not an eligible leader")
    row = batch.board_turns(True)[active["leader"]]
    require(row[1] and row[0] == active["turn"], "Leader turn changed")
    require(active.get("phase") == "pending_commit", "Run preflight first")
    commit = inspect_delivery(state, active)
    require((not push or push == commit != active["candidate"]["base"])
            and (not notify or commit == active["candidate"]["base"]), "Unexpected authorization")
    return active


def arm(args):
    active = prepare(args.batch, args.push, args.wake)
    approval = authorization(args)
    if approval:
        base = active["candidate"]["base"]
        require(staged_tree(base) == approval["tree"] and lan.remote_main() == base,
                "Reviewed tree or remote changed")
        publisher()
    def authorize(live):
        a = live["active"]
        a["watch"] = dict(id=batch.uuid.uuid4().hex, at=time.time(),
                          mode="commit" if approval else "push" if args.push else "wake" if args.wake else "reconcile")
        if approval:
            a["watch"]["tree"] = approval["tree"]
        return a
    active = update(active, authorize)
    path = batch.safe("work/cls-batches/watch-" + batch.token(args.batch) + ".log")
    with path.open("ab") as log:
        proc = subprocess.Popen([sys.executable, "-B", str(Path(__file__).resolve())],
            cwd=ROOT, stdin=subprocess.PIPE, stdout=log, stderr=log,
            env=dict(os.environ, GIT_TERMINAL_PROMPT="0", GCM_INTERACTIVE="Never"),
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0), start_new_session=os.name != "nt")
        proc.stdin.write(json.dumps([active, args.push, args.wake, approval]).encode())
        proc.stdin.close()
    return dict(batch=args.batch, watcher=proc.pid, expiresIn=7200)


if __name__ == "__main__":
    try:
        prior, push, notify, approval = json.load(sys.stdin)
        require(batch.who() == prior["leader"], "Owner changed")
        print(json.dumps(dict(action=watch(prior, push, notify, approval), finished=time.time())))
    except Exception as error:
        print("Review required:", type(error).__name__)
        sys.exit(1)
