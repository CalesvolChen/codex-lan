"""Read-only UI checks except for tab navigation. Start on the phone home or split tablet view."""
import argparse
import re
import subprocess
import time
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser()
parser.add_argument("--adb", default="adb")
parser.add_argument("--serial", required=True)
parser.add_argument("--model", required=True)
parser.add_argument("--layout", choices=["phone", "tablet"], required=True)
parser.add_argument("--cycle", action="store_true", help="Visit tabs and restore initial selection")
args = parser.parse_args()


def adb(*cmd):
    return subprocess.check_output([args.adb, "-s", args.serial, *cmd], timeout=25).decode("utf-8", "replace")


def require(ok, label):
    if not ok:
        raise RuntimeError(label)


def foreground():
    require(re.search(r"mCurrentFocus=.*lan\.codex\.mobile/", adb("shell", "dumpsys", "window")), "Open Codex LAN")


def hierarchy():
    for _ in range(3):
        foreground()
        data = adb("exec-out", "uiautomator", "dump", "/dev/tty")
        match = re.search(r"<hierarchy.*?</hierarchy>", data, re.S)
        if match:
            tree = ET.fromstring(match.group())
            return [n.attrib for n in tree.iter("node") if n.get("package") == "lan.codex.mobile"]
        time.sleep(.5)
    raise RuntimeError("No accessible hierarchy")


def box(node):
    return tuple(map(int, re.findall(r"-?\d+", node["bounds"])))


def inspect():
    nodes = hierarchy()
    require(bool(nodes), "No activity")
    _, _, w, h = box(nodes[0])
    tablet = args.layout == "tablet"
    require((w > h) == tablet, "Expected landscape tablet or portrait phone")

    def labels(text):
        return [n for n in nodes if text in (n["text"], n["content-desc"]) and
                (not tablet or box(n)[0] < w * .46)]

    def one(text):
        matches = labels(text)
        require(len(matches) == 1, "Missing or duplicate " + text)
        x, y, r, b = box(matches[0])
        require(0 <= x < r <= w and 0 <= y < b <= h, "Clipped " + text)
        if matches[0]["text"] == text:
            require(r - x >= (b - y) * len(text) * .32, "Insufficient label width " + text)
        return x, y, r, b

    tabs = {t: one(t) for t in ("全部", "最近", "任务")}
    a, b, c = tabs.values()
    require(a[2] <= b[0] and b[2] <= c[0] and a[1] == b[1] == c[1], "Overlapping tabs")
    x, y, r, bottom = one("新对话")
    if tablet:
        require(bottom <= a[1], "Tablet compose outside header")
    else:
        require(y > h * .7 and abs(x + r - w) < .06 * w, "Phone compose not centered at bottom")
    options = labels("任务选项")
    if options:
        l, top, right, end = one("任务选项")
        require(right <= x if tablet else l >= c[2], "Task controls overlap")
    selected = [k for k, bounds in tabs.items() if any(
        n["selected"] == "true" and box(n)[0] <= bounds[0] and box(n)[2] >= bounds[2]
        and box(n)[1] <= bounds[1] and box(n)[3] >= bounds[3] for n in nodes)]
    return tabs, selected[0] if len(selected) == 1 else ("任务" if options else None), bool(options), (x, y, r, bottom)


require(adb("shell", "getprop", "ro.product.model").strip() == args.model, "Wrong model")
tabs, original, options, compose = inspect()
if args.cycle:
    require(original, "Cannot identify active tab")
    for title in [t for t in tabs if t != original] + [original]:
        x, y, r, b = tabs[title]
        foreground()
        adb("shell", "input", "tap", str((x + r) // 2), str((y + b) // 2))
        time.sleep(.65)
        tabs, active, options, current = inspect()
        require(active == title and options == (title == "任务"), "Unexpected tab or options")
        require(current == compose, "Compose shifted")
        print("PASS", args.layout, title)
else:
    print("PASS", args.layout, "layout")
