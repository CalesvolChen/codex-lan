"""One batch, one short-lived local watcher. No daemon and no queue-supplied commands."""
import argparse
import json
import os
import subprocess
import sys
import time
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
        if owner == active["leader"] and row[0] != active["turn"]:
            return False
        if now < row[5] / 1000 + GRACE[row[2]]:
            return False
    return not any(row[1] and any(f.startswith(("@发布", "@版本管理", "@设备"))
                                 for f in row[4]) for row in turns.values())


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


def publish(commit, locked):
    subprocess.run([sys.executable, "-B", "tools/agent/kit.py", "publisher"],
                   check=True, stdout=subprocess.DEVNULL, timeout=60)
    require(head() == commit and lan.remote_main() == git("rev-parse", commit + "^"),
            "Publication baseline changed")
    state = status()
    require(state.get("active") == locked and inspect_delivery(state, locked) == commit,
            "Release changed during publisher check")
    require(idle(locked, state["jobs"], batch.board_turns(True), time.time()),
            "New activity before push")
    subprocess.run(["git", "push", "--no-follow-tags", "origin", commit + ":refs/heads/main"],
                   check=True, timeout=90, stdin=subprocess.DEVNULL)


def recover(state, expected, allow_push, allow_wake):
    active = state["active"]
    c = active["candidate"]
    commit = inspect_delivery(state, active)
    remote = lan.remote_main()
    if commit != c["base"] and remote == commit:
        action = "reconcile"
    elif remote == c["base"] and commit != remote and commit == allow_push:
        action = "push"
    elif remote == c["base"] and commit == remote and allow_wake and not allow_push:
        action = "wake"
    else:
        raise ValueError("Unapproved commit or remote drift")
    require(active == expected, "Batch changed")
    turns = batch.board_turns(True)
    require(idle(active, state["jobs"], turns, time.time()), "Activity changed")

    def reserve(live):
        a = live["active"]
        require(not a.get("dispatch") and not a.get("paused") and not a.get("wakeAttempt"),
                "Already dispatched or paused")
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
            if action == "push":
                publish(commit, locked)
            require(lan.remote_main() == commit, "Remote confirmation required")
            require(inspect_delivery(state, active) == commit, "Commit changed")
            result = dict(commit=commit, sha=c["sha"], local=action, candidate=c)
            update(locked, lambda live: batch.close(live, result=result))
        return action
    except Exception:
        def uncertain(live):
            a = live["active"]
            a.pop("dispatch")
            a["paused"] = "check_" + action
        update(locked, uncertain)
        raise


def watch(expected, push, notify):
    end = time.monotonic() + 7200
    while time.monotonic() < end:
        state = status()
        active = state.get("active")
        if not active or active["id"] != expected["id"] or active.get("paused"):
            return "retired"
        if active != expected:
            return "changed"
        if idle(active, state["jobs"], batch.board_turns(True), time.time()):
            try:
                return recover(state, expected, push, notify)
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
    def authorize(live):
        a = live["active"]
        a["watch"] = dict(id=batch.uuid.uuid4().hex, at=time.time(),
                          mode="push" if args.push else "wake" if args.wake else "reconcile")
        return a
    active = update(active, authorize)
    path = batch.safe("work/cls-batches/watch-" + batch.token(args.batch) + ".log")
    with path.open("ab") as log:
        proc = subprocess.Popen([sys.executable, "-B", str(Path(__file__).resolve())],
            cwd=ROOT, stdin=subprocess.PIPE, stdout=log, stderr=log,
            env=dict(os.environ, GIT_TERMINAL_PROMPT="0", GCM_INTERACTIVE="Never"),
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0), start_new_session=os.name != "nt")
        proc.stdin.write(json.dumps([active, args.push, args.wake]).encode())
        proc.stdin.close()
    return dict(batch=args.batch, watcher=proc.pid, expiresIn=7200)


if __name__ == "__main__":
    try:
        prior, push, notify = json.load(sys.stdin)
        require(batch.who() == prior["leader"], "Owner changed")
        print(watch(prior, push, notify))
    except Exception as error:
        print("Review required:", type(error).__name__)
        sys.exit(1)
