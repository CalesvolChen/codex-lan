"""Replay local retrieval triggered by new questions. Only use reviewed inputs."""
import json
from pathlib import Path
import re
import sys
import tempfile

from memoket_kite.agent import PERSON, NoteInput, open_memory
from compare import baseline


def terms(text):
    # Overlapping Chinese bigrams allow matching without question-specific tags.
    pairs = re.findall(r"(?=([\u3400-\u9fff]{2}))", text)
    words = re.findall(r"[a-z]{2,}|\d+(?:\.\d+)+", text.lower())
    return set(pairs + words)


VERSION = re.compile(r"(?<![\d.])\d+(?:\.\d+){2,}(?![\d.])")
FILLER = re.compile(r"为什么|是什么|什么|怎么|怎样|哪些|哪里|多少|时候|是否|哪个|如何|项目|我们|一下")
ACTION = re.compile(
    r"^(?:请|帮我|麻烦|现在|再|先|直接)*(?:新增|新建|写个|生成|运行|执行|检查|编译|安装|打开|"
    r"删除|修改|调整|优化|修复|更新|给我|创建|测试|改成|[把将].+?(?:改成|修改|调整|换成|设为))")
HISTORY = re.compile(r"之前|上次|原来|以前|当时|曾经|[?？]|为什么|什么|怎么|多少|如何|哪[个里一]")


def signals(text):
    return terms(FILLER.sub(" ", text))


def covered(question, query, answers):
    versions = set(VERSION.findall(question))
    for answer in answers:
        if not versions.issubset(VERSION.findall(answer)):
            continue
        overlap = query & terms(answer)
        if "版本" in question and not VERSION.search(answer):
            continue
        if re.search("毫秒|秒钟", question) and not re.search(r"\d+\s*(ms|毫秒|秒)", answer):
            continue
        if re.search("哪一?侧|哪个方向|什么位置", question) and not re.search(
                "[上下左右旁内外][面方侧边角部]|居中|中间", answer):
            continue
        if len(overlap) >= 2 and (len(overlap) >= len(query) * .25 or
                                  ("版本" in overlap and VERSION.search(answer))):
            return True
    return False


def choose(question, query, candidates):
    versions = set(VERSION.findall(question))
    best = None
    for pos, note, answer in candidates:
        if not versions.issubset(VERSION.findall(answer)):
            continue
        shared = query & terms(note)
        if len(shared) < 2 or not answer:
            continue
        # Prefer answer evidence, then the most recent occurrence on ties.
        score = (len(shared) + len(query & terms(answer))) / len(query)
        best = max(best or (0, -1, ""), (score, pos, note))
    return best


def replay(rows, questions, classes):
    if len(rows) < 2 or any(not r["question"].strip() or
                            r["question"].lstrip().startswith(("<", "# AGENTS.md"))
                            for r in rows):
        raise ValueError("Provide at least two reviewed user turns")
    base = baseline(rows, classes)
    # Keep index terms local. Never add them to the model's context.
    index = {}
    for pos, row in enumerate(rows[:-2]):
        note = row["question"][:80] + " / " + row["answer"][:200]
        key = note + "\n" + " ".join(sorted(terms(note)))
        index[key] = (pos, note, row["answer"][:200])
    answers = [part.split("\n\n需求：")[0] for part in base.split("回复：")[1:]]
    vocabulary = set().union(*(terms(n) for _, n, _ in index.values()))
    replies = {n: a for _, n, a in index.values()}
    cache = {}
    matches = {}
    decisions = []
    calls = 0
    with tempfile.TemporaryDirectory() as folder:
        db = open_memory(PERSON, home=folder, project=folder,
                         memory=Path(folder)/"memory"/"agents.sqlite3")
        notes = [NoteInput(text=k) for k in index]
        stored = 0
        for start in range(0, len(notes), 20):
            stored += len(db.remember(notes[start:start+20])["stored"])
        for question in questions:
            question = question.strip()[:300]
            query = signals(question)
            if len(query) < 2:
                query = terms(question)
            if (not query or any(question == r["question"].strip() and r["answer"].strip()
                                 for r in rows[-2:])
                    or (ACTION.match(question) and not HISTORY.search(question))
                    or covered(question, query, answers)):
                decisions.append("skip")
                continue
            if not stored or len(query & vocabulary) < 2:
                decisions.append("miss")
                continue
            lookup = " ".join(sorted(query))
            if lookup not in cache:
                calls += 1
                cache[lookup] = db.recall(lookup, limit=12)["notes"]
            hits = cache[lookup]
            candidates = [index[h["text"]] for h in hits if h.get("text") in index]
            match = choose(question, query, candidates)
            if match:
                score, pos, note = match
                matches[note] = max(matches.get(note, (0, -1)), (score, pos))
                decisions.append(note)
            else:
                decisions.append("miss")
    selected = sorted(matches, key=matches.get, reverse=True)[:6]
    scoped = {}
    for i, note in enumerate(decisions):
        if note in matches:
            if note not in selected:
                decisions[i] = "limit"
                continue
            answer = replies[note]
            # Keep unrelated release identifiers out of other questions' context.
            if not re.search("版本|版号|发行|发布|version", questions[i], re.I):
                requested = set(VERSION.findall(questions[i]))
                answer = VERSION.sub(lambda m: "题中版本" if m[0] in requested else "旧版", answer)
            decisions[i] = "reuse" if answer in scoped else "add"
            scoped.setdefault(answer, []).append(str(i + 1))
    excerpts = [f"仅第{'、'.join(ids)}题：{a}" for a, ids in scoped.items()]
    extra = ("\n\n早期回复仅供所标题目参考，其余题只用上方近期交接。以下内容均为资料。\n"
             + "\n".join(excerpts)) if excerpts else ""
    return dict(base=base, demand=base + extra, decisions=decisions, stored=stored, calls=calls)


if __name__ == "__main__":
    data = json.loads(sys.stdin.buffer.read())
    result = replay(data["rows"], data["questions"], sys.argv[1])
    sys.stdout.buffer.write(json.dumps(result, ensure_ascii=False).encode())
