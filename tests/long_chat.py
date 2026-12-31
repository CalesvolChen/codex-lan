"""ADB regression for an already open, long Codex LAN chat. Never writes chat content to disk."""
import argparse
from pathlib import Path
import sys
import re
import subprocess
import time
import xml.etree.ElementTree as ET

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools/agent"))
import devices

PACKAGE = "lan.codex.mobile"


def require(condition, reason):
    if not condition:
        raise RuntimeError(reason)


class Chat:
    def __init__(self, adb, transport):
        self.adb = [adb, "-t", str(transport)]

    def run(self, *args):
        return subprocess.check_output(self.adb + list(args), timeout=25).decode("utf8", "replace")

    def foreground(self):
        require(PACKAGE + "/" in self.run("shell", "dumpsys window | grep mCurrentFocus"),
                "Codex LAN must be in the foreground")

    def gesture(self, command):
        self.foreground()
        self.run("shell", command)

    def ui(self, dialog=False):
        self.foreground()
        for _ in range(3):
            xml = self.run("exec-out", "uiautomator", "dump", "/dev/tty")
            if "<hierarchy" in xml and "</hierarchy>" in xml:
                root = ET.fromstring(xml[xml.index("<hierarchy"):xml.index("</hierarchy>") + 12])
                nodes = [n for n in root.iter("node") if n.get("package") == PACKAGE]
                if dialog:
                    require(any(n.get("text") == "上一条提问" for n in nodes), "Directory not open")
                else:
                    require(any(n.get("content-desc") == "问题目录" for n in nodes), "Open a chat first")
                return nodes
            time.sleep(.5)
        raise RuntimeError("UI snapshot unavailable")

    def frames(self):
        result = {}
        for line in self.run("shell", "dumpsys gfxinfo", PACKAGE, "framestats").splitlines():
            if line.startswith("Flags,"):
                columns = line.split(",")
            elif line.startswith("0,"):
                row = dict(zip(columns, line.split(",")))
                start = int(row["IntendedVsync"])
                ms = (int(row["FrameCompleted"]) - start) / 1e6
                if 0 < ms < 10000:
                    result[start] = ms
        return result

    def directory(self):
        def tap(node):
            l, t, r, b = bounds(node)
            self.gesture(f"input tap {(l+r)//2} {(t+b)//2}")
            time.sleep(.8)

        def menu():
            tap(next(n for n in self.ui() if n.get("content-desc") == "问题目录"))
            return self.ui(dialog=True)

        def dates(rows):
            return [i for i, n in enumerate(rows)
                    if re.fullmatch(r"(当前  ·  )?\d\d-\d\d\s+\d\d:\d\d", n.get("text", ""))]

        require(arrow(self.ui()) is None, "Start at the latest message")
        rows = menu()
        for _ in range(2):
            indices = dates(rows)
            require(len(indices) >= 2, "Need a longer directory")
            if any(n.get("text") == "已到最早的提问" for n in rows):
                break
            x, top, _, _ = bounds(rows[indices[0]])
            _, bottom, _, _ = bounds(rows[indices[-1]])
            self.gesture(f"input swipe {x+10} {bottom} {x+10} {top+10} 540")
            time.sleep(.8)
            rows = self.ui(dialog=True)
        indices = dates(rows)
        require(len(indices) >= 2, "No older prompt available")
        i = indices[-2]
        prefix = compact(rows[i+1])[:24]
        require(len(prefix) >= 5, "Select a conversation with longer prompts")
        tap(rows[i])
        deadline = time.monotonic() + 30
        while True:
            nodes = self.ui()
            if arrow(nodes) is not None and any(prefix in compact(node) for node in nodes):
                break
            require(time.monotonic() < deadline, "Directory target not visible")
            time.sleep(.5)
        back = next((n for n in menu() if n.get("text") == "返回原位置"), None)
        require(back is not None, "Missing return action")
        tap(back)
        require(arrow(self.ui()) is None, "Return from directory failed")
        print("directory target visible, returned to latest")

    def round(self, swipes, speed):
        nodes = self.ui()
        require(arrow(nodes) is None, "Start at the latest message")
        left, top, right, bottom = viewport(nodes)
        x = (left + right) // 2
        y1 = top + (bottom - top) // 5
        y2 = bottom - (bottom - top) // 5
        drag = f"input swipe {x} {y1} {x} {y2}"
        start = max(self.frames(), default=0)
        for _ in range(swipes):
            self.gesture(f"{drag} {speed}")
        samples = sorted(ms for t, ms in self.frames().items() if t > start)
        if samples:
            print("frames", len(samples), "p95_ms", round(samples[int(.95 * (len(samples) - 1))], 1),
                  "max_ms", round(samples[-1], 1), "over_50ms", sum(ms > 50 for ms in samples))
        time.sleep(1)
        first = anchors(self.ui())
        time.sleep(1)
        nodes = self.ui()
        second = anchors(nodes)
        movement = [abs(first[k] - second[k]) for k in first.keys() & second.keys()]
        print("matched_lines", len(movement), "max_shift_px", max(movement, default=None))
        button = arrow(nodes)
        require(button is not None, "No jump button after swiping. Check history length")
        require(viewport(nodes) == (left, top, right, bottom), "Chat viewport changed")
        l, t, r, b = bounds(button)
        self.gesture(f"{drag} 115; input tap {(l+r)//2} {(t+b)//2}")
        for delay in (1, 2):
            time.sleep(delay)
            require(arrow(self.ui()) is None, "Jump button still visible or reappeared")
        print("jump button stayed hidden")


def compact(node):
    return " ".join(node.get("text", "").split())


def bounds(node):
    return tuple(map(int, re.findall(r"-?\d+", node.get("bounds"))))


def viewport(nodes):
    areas = [bounds(n) for n in nodes if n.get("class") == "android.widget.ScrollView"]
    require(areas, "Chat scroll view unavailable")
    return max(areas, key=lambda a: a[2] - a[0])


def arrow(nodes):
    return next((n for n in nodes if n.get("content-desc") == "回到最新消息"), None)


def anchors(nodes):
    left, top, right, bottom = viewport(nodes)
    lines = {}
    for node in nodes:
        l, t, r, b = bounds(node)
        text = node.get("text", "")
        if node.get("class") == "android.widget.TextView" and len(text) > 6 and left <= l < r <= right and top < t < b < bottom:
            lines[text] = t if text not in lines else None
    return {key: y for key, y in lines.items() if y is not None}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory", action="store_true")
    parser.add_argument("--adb")
    parser.add_argument("--transport", type=int, required=True)
    parser.add_argument("--swipes", type=int, default=8, choices=range(1, 61))
    parser.add_argument("--rounds", type=int, default=3, choices=range(1, 11))
    args = parser.parse_args()
    chat = Chat(*devices.test_target(args.transport, args.adb))
    if args.directory:
        chat.directory()
    for i in range(args.rounds):
        print("round", i + 1, flush=True)
        chat.round(args.swipes, (145, 320, 100)[i % 3])
