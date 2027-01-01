"""Local release spans. No command lines, device IDs or message contents."""
import argparse
import contextlib
import hashlib
import json
import os
from pathlib import Path
import sqlite3
import sys
import time

STAGES = ("build", "device-wait", "publish-wait", "git-wait", "approval", "model",
          "feature", "commit", "push", "network", "handoff", "review-diff")


def owner():
    return hashlib.sha256(os.environ["CODEX_THREAD_ID"].encode()).hexdigest()[:20]


@contextlib.contextmanager
def database():
    root = Path.cwd().resolve()
    folder = root / "work/cls-batches"
    path = folder / "timing.db"
    if not (root / ".git").exists() or path.resolve() != path or path.is_symlink():
        raise ValueError("Use the checkout root and a private local timing database")
    folder.mkdir(parents=True, exist_ok=True)
    with contextlib.closing(sqlite3.connect(path, timeout=0.25)) as db, db:
        db.execute("CREATE TABLE IF NOT EXISTS spans(owner, stage, start REAL, end REAL, outcome)")
        db.execute("DELETE FROM spans WHERE start < ?", (time.time()-30*86400,))
        yield db


@contextlib.contextmanager
def measure(stage):
    start = time.time()
    clock = time.monotonic()
    outcome = "failed"
    try:
        yield
        outcome = "ok"
    finally:
        end = start + (time.monotonic()-clock)
        if os.getenv("CODEX_THREAD_ID") and (Path.cwd() / ".git").exists():
            try:
                with database() as db:
                    db.execute("INSERT INTO spans VALUES(?,?,?,?,?)", (owner(), stage, start, end, outcome))
            except (OSError, sqlite3.Error, ValueError):
                print("Timing unavailable", file=sys.stderr)


def mark(stage, begin):
    with database() as db:
        row = db.execute("SELECT rowid FROM spans WHERE owner=? AND stage=? AND end IS NULL",
                         (owner(), stage)).fetchone()
        if bool(row) == begin:
            raise ValueError("Unmatched timing marker")
        if begin:
            db.execute("INSERT INTO spans VALUES(?,?,?,NULL,'open')", (owner(), stage, time.time()))
        else:
            db.execute("UPDATE spans SET end=?,outcome='marked' WHERE rowid=?", (time.time(), row[0]))


def waits(key, start, end):
    digest = hashlib.sha256(os.path.normcase(str(Path.cwd().resolve())).encode()).hexdigest()
    path = Path.home() / ".codex-lan/steward" / (digest + ".sqlite")
    try:
        with contextlib.closing(sqlite3.connect(path.as_uri()+"?mode=ro", uri=True, timeout=.25)) as db:
            return db.execute("SELECT stage,start,end,outcome FROM wait_spans WHERE owner=? "
                              "AND start<=? AND end>=?", (key, end, start)).fetchall()
    except sqlite3.Error:
        return []


def report(key, start, end, changes=()):
    rows = []
    with database() as db:
        left = start
        for right, successor in [*changes, (end, None)]:
            right = max(left, min(right, end))
            found = db.execute("SELECT stage,start,end,outcome FROM spans WHERE owner=? "
                               "AND start<=? AND (end IS NULL OR end>=?)",
                               (key, right, left)).fetchall()
            for stage, a, b, status in found + waits(key, left, right):
                rows.append((stage, max(left, a), min(right, b) if b is not None else None, status))
            key, left = successor, right
    rows.sort(key=lambda r:r[1])
    cursor = start
    events, gaps, pending = [], [], []
    for stage, a, b, status in rows:
        if b is None:
            pending.append(stage)
            continue
        a, b = max(a, start), min(b, end)
        if a > cursor:
            gaps.append([round(cursor-start, 3), round(a-cursor, 3)])
        cursor = max(cursor, b)
        events.append(dict(stage=stage, offset=round(a-start, 3), seconds=round(b-a, 3), outcome=status))
    if cursor < end:
        gaps.append([round(cursor-start, 3), round(end-cursor, 3)])
    return dict(elapsed=round(end-start, 3), events=events, openStages=pending,
                unclassified=round(sum(g[1] for g in gaps), 3), gaps=gaps,
                longStages=[e for e in events if e["seconds"] >= 60])


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("action", choices=["begin", "end"])
    p.add_argument("stage", choices=STAGES)
    args = p.parse_args()
    mark(args.stage, args.action == "begin")
