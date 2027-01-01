"""Local release queue. Never edits Git, runs submitted commands or grants CLS locks."""
import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import re
import sqlite3
import subprocess
import time
import uuid

ROOT = Path.cwd().resolve()
TTL = 120
LIMIT = 3
STALE = 1800
DATABASE = "state.db"


def require(ok, message):
    if not ok:
        raise ValueError(message)


def git(*args):
    return subprocess.check_output(["git", "--literal-pathspecs", *args], cwd=ROOT).decode().strip()


def head():
    return git("rev-parse", "--verify", "HEAD")


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def safe(name):
    key = PurePosixPath(name)
    require(key.parts and key.as_posix() == name and not key.is_absolute()
            and ".." not in key.parts and ":" not in name and "\\" not in name
            and all(part.lower() != ".git" and part == part.rstrip(". ") for part in key.parts),
            "Unsafe path")
    path = ROOT / name
    require(path.resolve() == path and not path.is_symlink(), "Redirected path")
    return path


def sources(files):
    require(0 < len(files) <= 80 and len(set(f.casefold() for f in files)) == len(files),
            "Expected 1..80 unique source files")
    result = {}
    for name in files:
        p = safe(name)
        require(name.split("/")[0].lower() not in ("work", "dist", ".local") and p.is_file(),
                "Only existing whole source files can join")
        require(git("ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", name)
                == name + "\0", "Ignored or ambiguous source")
        result[name] = digest(p)
    return result


def valid(job):
    return all(safe(n).is_file() and digest(safe(n)) == h for n, h in job["files"].items())


def who():
    owner = os.getenv("CODEX_THREAD_ID")
    require(owner, "Requires a Codex thread")
    return hashlib.sha256(owner.encode()).hexdigest()[:20]


def board_turns(details=False):
    """Read only lifecycle fields. Never read or issue a coordination ticket."""
    storage = Path.home() / ".codex-lan" / "steward"
    for root in (ROOT, *ROOT.parents):
        key = hashlib.sha256(os.path.normcase(str(root)).encode()).hexdigest()
        db = storage / (key + ".sqlite")
        if not db.is_file():
            continue
        conn = sqlite3.connect(db.as_uri() + "?mode=ro", uri=True, timeout=1)
        try:
            rows = conn.execute("""SELECT session,json_extract(doc,'$.turn'),
                json_extract(doc,'$.active'),json_extract(doc,'$.status'),
                json_array_length(doc,'$.running'),json_extract(doc,'$.files'),
                json_extract(doc,'$.at') FROM jobs""")
            turns = {}
            for session, turn, active, status, running, files, at in rows:
                owner = hashlib.sha256(session.encode()).hexdigest()[:20]
                stamp = hashlib.sha256((key + turn).encode()).hexdigest() if turn else None
                turns[owner] = (stamp, active, status, running, json.loads(files))
                if details:
                    turns[owner] += (at, turn, root)
            if who() in turns:
                return turns
        finally:
            conn.close()
    return {}


def lifecycle():
    try:
        return board_turns()
    except (OSError, sqlite3.Error, TypeError, ValueError):
        return {}


def bind_turn(active):
    row = lifecycle().get(who())
    active["turn"] = row[0] if row and row[1] == 1 else None


def departed(active):
    if not active.get("turn") or active.get("paused") or active["leader"] == who():
        return False
    turns = lifecycle()
    old, new = turns.get(active["leader"]), turns.get(who())
    return bool(old and new and new[0] and new[1] == 1 and old[0] == active["turn"]
                and old[1] == 0 and old[2] in ("本轮结束", "中断或关闭") and not old[3]
                and not old[4] and not any(
                    f.startswith(("@发布", "@版本管理", "@设备"))
                    for row in turns.values() if row[1] for f in row[4]))


def elect(active, now):
    # A previous leader's local delivery authorization never follows an election.
    active.pop("watch", None)
    active.setdefault("transfers", []).append((now, who()))
    active.update(previous=active["id"], id=uuid.uuid4().hex[:16], leader=who(), seen=now)
    bind_turn(active)
    active.pop("paused", None)
    return active


def connect():
    require(Path(git("rev-parse", "--show-toplevel")).resolve() == ROOT, "Run at Git root")
    require(subprocess.run(["git", "check-ignore", "-q", "work/cls-batches/" + DATABASE],
                           cwd=ROOT).returncode == 0, "Ignore work/cls-batches/ first")
    folder = safe("work/cls-batches")
    folder.mkdir(parents=True, exist_ok=True)
    db = sqlite3.connect(safe("work/cls-batches/" + DATABASE), timeout=10)
    db.execute("CREATE TABLE IF NOT EXISTS queue(id INTEGER PRIMARY KEY, body TEXT NOT NULL)")
    return db


def token(name):
    require(re.fullmatch(r"[a-zA-Z0-9_-]{1,48}", name), "Use a simple job or group name")
    return name


def intent(state, args, now):
    owner = who()
    require(1 <= args.eta <= 45, "ETA must be 1..45 seconds")
    require(not any(j["owner"] == owner and j["state"] in ("ready", "active")
                    for j in state["jobs"].values()), "Already queued")
    files = sources(args.files)
    state.setdefault("intents", {})[owner] = dict(group=token(args.group), base=head(),
                                                 files=list(files), until=now + args.eta)
    return dict(state="announced", seconds=args.eta)


def submit(state, args, now):
    jobs = state["jobs"]
    name = token(args.name)
    owner = who()
    require(not any(j["owner"] == owner and j["state"] in ("ready", "active")
                    for j in jobs.values()), "Already queued, use wait or status")
    require(name not in jobs, "Use a new job name")
    require(0 < len(args.check.strip()) <= 200, "Describe the required feature check")
    base = head()
    files = sources(args.files)
    require(head() == base, "HEAD moved")
    state.get("intents", {}).pop(owner, None)
    jobs[name] = dict(owner=owner, group=token(args.group), solo=args.solo, base=base,
                      files=files, check=args.check, state="ready", at=now, seen=now)
    return {"job": name, "state": "ready", "base": base}


def view(state, job):
    batch = state.get("active")
    if job["state"] != "active":
        return {"state": job["state"], "result": job.get("result")}
    leader = batch["leader"] == who()
    return dict(state="leader" if leader else "member", batch=batch["id"],
                **({"jobs": {n: state["jobs"][n] for n in batch["names"]}} if leader else {}))


def review(active, now):
    return dict(state="review", batch=active["id"], reason=active.get("paused", "stale"),
                phase=active.get("phase", "queued"), stale=now - active["seen"] > STALE,
                sealed=bool(active.get("candidate", {}).get("sha")))


def tick(state, args, now):
    jobs = state["jobs"]
    job = jobs[args.name]
    require(job["owner"] == who(), "Wrong thread")
    job["seen"] = now
    active = state.get("active")
    if job["state"] not in ("ready", "active"):
        return view(state, job)
    if active:
        if active.get("dispatch"):
            return dict(review(active, now), reason="local_recovery")
        if active.get("paused"):
            return review(active, now)
        if active["leader"] == who():
            active["seen"] = now
            return dict(state="leader", batch=active["id"],
                        jobs={n: jobs[n] for n in active["names"]})
        if (job["group"] == jobs[active["names"][0]]["group"] and departed(active)):
            if active.get("candidate"):
                return dict(state="takeover", batch=active["id"])
            if (git("diff", "--cached", "--name-only")
                    or any(jobs[n]["base"] != head() or not valid(jobs[n]) for n in active["names"])):
                return dict(review(active, now), reason="drift")
            if departed(active):
                elect(active, now)
                return dict(state="leader", batch=active["id"], previous=active["previous"],
                            jobs={n: jobs[n] for n in active["names"]})
        elif now - active["seen"] > STALE:
            return review(active, now)
    if job["state"] != "ready" or active:
        return view(state, job)
    ready = [(n, j) for n, j in jobs.items() if j["state"] == "ready"]
    for n, j in ready:
        if now - j["seen"] > TTL:
            j.update(state="expired", result="Recheck work and resubmit")
    ready = [(n, j) for n, j in ready if j["state"] == "ready"]
    if ready[0][0] != args.name:
        return {"state": "ready"}
    names, paths = [], set()
    for name, candidate in ready:
        if names and (candidate["solo"] or candidate["group"] != job["group"]):
            break
        keys = {p.casefold() for p in candidate["files"]}
        if paths & keys or len(paths | keys) > 80:
            break
        if not valid(candidate):
            candidate.update(state="rejected", result="Inputs changed")
            if not names:
                return view(state, job)
            continue
        paths.update(keys)
        names.append(name)
        if job["solo"] or len(names) == LIMIT:
            break
    if not job["solo"] and len(names) < LIMIT:
        # A conflicting FIFO entry is a barrier. Never extend the first ready timestamp.
        until = job["at"] + args.window
        if len(ready) == len(names):
            for hint in state.get("intents", {}).values():
                keys = {p.casefold() for p in hint["files"]}
                if (hint["group"] == job["group"] and hint["base"] == job["base"]
                        and not paths & keys and len(paths | keys) <= 80):
                    until = max(until, min(job["at"] + 45, hint["until"]))
        if now < until:
            return dict(state="ready", remaining=until-now)
    state["active"] = dict(id=uuid.uuid4().hex[:16], leader=who(), names=names, seen=now)
    bind_turn(state["active"])
    for name in names:
        jobs[name]["state"] = "active"
        jobs[name]["queuedSeconds"] = round(now - jobs[name]["at"], 3)
        jobs[name]["leaderOwner"] = job["owner"]
        jobs[name]["startedAt"] = now
        jobs[name].pop("transfers", None)
        jobs[name].pop("closedAt", None)
        jobs[name].pop("finalOwner", None)
    return view(state, job)


def verify_inputs(batch, jobs):
    base = head()
    for n in batch["names"]:
        j = jobs[n]
        require(valid(j), "Inputs changed: " + n)
        require(git("merge-base", j["base"], base) == j["base"]
                and not git("diff", "--name-only", j["base"], base, "--", *j["files"]),
                "Overlapping baseline change: " + n)
    require(base == head(), "HEAD moved")
    return base


def close(state, reject=None, result=None):
    batch = state.pop("active")
    for n in batch["names"]:
        j = state["jobs"][n]
        j.update(closedAt=time.time(), transfers=batch.get("transfers", []))
        if reject is None:
            j.update(state="done", result=result)
        elif n in reject:
            j.update(state="rejected", result=result)
        else:
            j["state"] = "ready"
    return {"batch": batch["id"], "jobs": batch["names"], "result": result}


def operate(state, args, now, extension):
    cmd = args.cmd
    jobs = state["jobs"]
    if cmd == "status":
        return state
    if "intents" in state:
        state["intents"] = {k: v for k, v in state["intents"].items() if v["until"] > now}
    if cmd == "intent":
        return intent(state, args, now)
    if cmd == "withdraw":
        state.get("intents", {}).pop(who(), None)
        return dict(state="withdrawn")
    if cmd == "ready":
        return submit(state, args, now)
    if cmd == "wait":
        return tick(state, args, now)
    if cmd == "cancel":
        j = jobs[args.name]
        require(j["owner"] == who() and j["state"] == "ready", "Frozen or not yours")
        j["state"] = "cancelled"
        return {"state": "cancelled"}
    batch = state.get("active")
    require(batch and args.batch == batch["id"], "Stale batch")
    if cmd == "local_transition" and extension is not None:
        return extension(state, args)
    if batch.get("dispatch"):
        require(cmd == "pause" and batch["leader"] == who(), "Check local recovery receipt first")
        batch.pop("dispatch")
    if cmd in ("reconcile", "resume") and extension is not None:
        require(args.reviewed or (getattr(args, "automatic", False) and departed(batch)),
                "Review previous delivery first")
        return extension(state, args)
    if cmd == "recover":
        candidate = batch.get("candidate")
        require((not candidate or (args.rebuild and not candidate.get("sha")))
                and not git("diff", "--cached", "--name-only"),
                "Candidate or staged changes present; review and resume or reconcile")
        require((batch.get("paused") or now - batch["seen"] > STALE) and args.reviewed
                and any(j["owner"] == who() and j["state"] in ("ready", "active")
                        for j in jobs.values()),
                "Review CLS locks, devices, Git and previous delivery before recovery")
        elect(batch, now)
        if candidate:
            batch["superseded"] = batch.pop("candidate")
            batch["phase"] = "queued"
        return batch
    require(batch["leader"] == who(), "Leader only")
    require(not batch.get("paused"), "Paused; review before resuming")
    batch["seen"] = now
    if cmd == "pause":
        batch["paused"] = args.reason
        return review(batch, now)
    if cmd == "reject":
        require(set(args.names) <= set(batch["names"]), "Not in this batch")
        return close(state, args.names, "Failed or incompatible; review and resubmit")
    if cmd == "inspect":
        return dict(base=verify_inputs(batch, jobs), batch=batch,
                    jobs={n: jobs[n] for n in batch["names"]})
    if cmd == "complete" and extension is None:
        require(set(args.passed) == set(batch["names"]), "Missing checks")
        verify_inputs(batch, jobs)
        require(digest(safe(args.artifact)) == args.sha256, "Artifact drift")
        return close(state, result=args.sha256)
    return extension(state, args)


def run(args, extension=None):
    db = connect()
    try:
        until = time.monotonic() + getattr(args, "seconds", 0)
        while True:
            with db:
                db.execute("BEGIN IMMEDIATE")
                row = db.execute("SELECT body FROM queue WHERE id=1").fetchone()
                state = json.loads(row[0]) if row else {"jobs": {}}
                result = operate(state, args, time.time(), extension)
                if args.cmd != "status":
                    db.execute("INSERT OR REPLACE INTO queue VALUES(1,?)", (json.dumps(state),))
            if (args.cmd != "wait" or result["state"] not in ("ready", "member")
                    or time.monotonic() >= until):
                return result
            time.sleep(min(result.get("remaining", 2), 0.5 if "remaining" in result else 2,
                           max(0, until - time.monotonic())))
    finally:
        db.close()


def parser(generic=True):
    p = argparse.ArgumentParser(description=__doc__)
    sub = p.add_subparsers(dest="cmd", required=True)
    sub.add_parser("status")
    pause = sub.add_parser("pause")
    pause.add_argument("batch")
    pause.add_argument("reason", choices=["approval", "commit", "push", "finish", "handoff"])
    if generic:
        c = sub.add_parser("complete")
        c.add_argument("batch")
        c.add_argument("artifact")
        c.add_argument("sha256")
        c.add_argument("passed", nargs="+")
    r = sub.add_parser("ready")
    hint = sub.add_parser("intent")
    hint.add_argument("files", nargs="+")
    hint.add_argument("--group", required=True)
    hint.add_argument("--eta", type=int, required=True)
    sub.add_parser("withdraw")
    r.add_argument("name")
    r.add_argument("files", nargs="+")
    r.add_argument("--check", required=True)
    r.add_argument("--group", required=True)
    r.add_argument("--solo", action="store_true")
    w = sub.add_parser("wait")
    w.add_argument("name")
    w.add_argument("--seconds", type=int, default=600)
    w.add_argument("--window", type=int, default=0)
    sub.add_parser("cancel").add_argument("name")
    for cmd in ("inspect", "reject", "recover"):
        c = sub.add_parser(cmd)
        c.add_argument("batch")
        if cmd == "reject":
            c.add_argument("names", nargs="+")
        if cmd == "recover":
            c.add_argument("--reviewed", action="store_true")
            c.add_argument("--rebuild", action="store_true")
    return p, sub


def main(p, extension=None):
    args = p.parse_args()
    try:
        if args.cmd == "wait":
            require(0 <= args.window <= 90 and 0 <= args.seconds <= 1200, "Invalid wait")
        print(json.dumps(run(args, extension), ensure_ascii=False))
    except (ValueError, KeyError, OSError, sqlite3.Error, subprocess.CalledProcessError) as error:
        p.error(str(error))


if __name__ == "__main__":
    main(parser()[0])
