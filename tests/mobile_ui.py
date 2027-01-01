"""Read-only UI checks except for tab navigation and reversible section toggles. Start on the phone home or split tablet view."""
import argparse
from pathlib import Path
import sys
import re
import subprocess
import time
import xml.etree.ElementTree as ET

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools/agent"))
import devices

parser = argparse.ArgumentParser()
parser.add_argument("--adb")
target = parser.add_mutually_exclusive_group(required=True)
target.add_argument("--serial")
target.add_argument("--transport", type=int)
parser.add_argument("--model")
parser.add_argument("--layout", choices=["phone", "tablet"], required=True)
parser.add_argument("--cycle", action="store_true", help="Visit tabs and restore initial selection")
parser.add_argument("--swipe", action="store_true", help="Swipe across the tab strip and list in both directions")
parser.add_argument("--chat", action="store_true", help="Check the open chat editor and question directory without sending")
parser.add_argument("--menus", action="store_true", help="Check simplified menus without changing settings")
parser.add_argument("--sections", type=int, default=0, help="Collapse N expanded sections from the top and restore")
parser.add_argument("--popups", action="store_true", help="Check keyboard and button alignment in an open chat")
parser.add_argument("--drawer", action="store_true", help="Verify tap-only drawer tabs from phone chat (requires Pillow)")
parser.add_argument("--answer-voice", action="store_true", help="Check an open custom answer without recording or submitting")
args = parser.parse_args()
args.adb, number = devices.test_target(args.transport, args.adb, args.serial)
connection = [args.adb, "-t", str(number)]


def adb(*cmd):
    return subprocess.check_output([*connection, *cmd], timeout=25).decode("utf-8", "replace")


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
    require(any(box(n)[3] <= a[1] for n in labels("会话")), "Missing shared conversation heading")
    require(a[2] <= b[0] and b[2] <= c[0] and a[1] == b[1] == c[1], "Overlapping tabs")
    x, y, r, bottom = one("新对话")
    if tablet:
        require(bottom <= a[1], "Tablet compose outside header")
    else:
        require(y > h * .7 and abs(x + r - w) < .06 * w, "Phone compose not centered at bottom")
    options = labels("任务选项")
    require(not options, "Obsolete task filter")
    selected = [k for k, bounds in tabs.items() if any(
        n["selected"] == "true" and box(n)[0] <= bounds[0] and box(n)[2] >= bounds[2]
        and box(n)[1] <= bounds[1] and box(n)[3] >= bounds[3] for n in nodes)]
    return tabs, selected[0] if len(selected) == 1 else None, bool(options), (x, y, r, bottom)


if args.model:
    require(adb("shell", "getprop", "ro.product.model").strip() == args.model, "Wrong model")
if args.answer_voice:
    def answer_format(nodes):
        controls = [n for n in nodes if n["content-desc"] in ("发送自定义回答", "使用自定义回答并继续")]
        require(len(controls) == 1, "Open a pending question with a custom answer")
        return controls[0]["content-desc"]

    before = hierarchy()
    action = answer_format(before)
    mics = [n for n in before if n["content-desc"] == "听写"]
    require(len(mics) == 1, "Missing microphone")
    x, y, r, b = box(mics[0])
    foreground()
    adb("shell", "input", "tap", str((x+r)//2), str((y+b)//2))
    time.sleep(.8)
    active = hierarchy()
    titles = [box(n) for n in active if n["text"] == "Codex 听写"]
    require(len(titles) == 1, "Missing dictation panel")
    require(not any(n["content-desc"] == action for n in active), "Answer composer visible")
    require(any(n["text"].startswith("待回复") and box(n)[3] < titles[0][1] for n in active),
            "Start with the question scrolled to its heading")
    require(any(n["content-desc"] == "直接发送" and box(n)[1] > titles[0][3] for n in active),
            "Missing mode selector")
    foreground()
    adb("shell", "input", "keyevent", "4")
    time.sleep(.5)
    require(answer_format(hierarchy()) == action, "Answer composer did not return")
    print("PASS answer dictation layout and back")
    raise SystemExit(0)

if args.popups:
    require(args.layout == "phone", "Use a portrait phone with a soft keyboard")

    def control(nodes, name):
        hits = [n for n in nodes if (n["class"] == "android.widget.EditText" if name == "editor"
                else n["content-desc"].split("，")[0] == name)]
        require(len(hits) == 1, "Missing or ambiguous " + name)
        return box(hits[0])

    def press(bounds):
        x, y, r, b = bounds
        foreground()
        adb("shell", "input", "tap", str((x+r)//2), str((y+b)//2))
        time.sleep(.65)

    for name in ("工具", "听写", "模型与推理强度", "添加附件"):
        before = hierarchy()
        button = control(before, name)
        press(control(before, "editor"))
        raised = control(hierarchy(), name)
        require(button[1]-raised[1] > button[3]-button[1], "Soft keyboard did not open")
        press(raised)
        popup = hierarchy()
        if name == "工具":
            columns = [box(n) for n in popup if n["class"] == "android.widget.FrameLayout"
                       and n["clickable"] == "true" and box(n) != box(popup[0])]
            require(len(columns) == 1, "Expected tools column")
            panel = columns[0]
        else:
            panel = box(popup[0])
        if name == "模型与推理强度":
            for label in ("展开模型列表", "收起模型列表"):
                toggle = [n for n in popup if n["content-desc"].endswith(label)]
                require(len(toggle) == 1, "Missing model toggle")
                press(box(toggle[0]))
                popup = hierarchy()
                require(abs(box(popup[0])[3]-panel[3]) <= 4, "Model panel moved off anchor")
        foreground()
        adb("shell", "input", "keyevent", "4")
        time.sleep(.5)
        after = control(hierarchy(), name)
        # Attachments may keep the keyboard open. Check the actual resting position.
        target = after if name == "添加附件" else button
        gap = target[1]-panel[3]
        require(-4 <= gap < (button[3]-button[1])//2, f"Detached {name} panel={panel} target={target}")
        require(panel[0] < target[2] and panel[2] > target[0], "Horizontal anchor mismatch")
        if after == raised:
            foreground()
            adb("shell", "input", "keyevent", "4")
            time.sleep(.5)
        print("PASS", name, "gap", gap)
    raise SystemExit(0)

if args.drawer:
    require(args.layout == "phone", "Drawer requires a phone")
    names = ("全部", "最近", "任务")

    def gesture(*values):
        foreground()
        adb("shell", "input", *map(str, values))
        time.sleep(.45)

    def chat():
        nodes = hierarchy()
        require(any(n["content-desc"] == "会话抽屉" for n in nodes), "Expected chat with drawer closed")
        return box(nodes[0])[2:]

    def drawer(expected=None):
        nodes = hierarchy()
        require(any(n["text"] == "全部会话" for n in nodes), "Missing drawer footer")
        tabs = {n["text"]: n for n in nodes if n["text"] in names and n["clickable"] == "true"}
        selected = [k for k in names if tabs[k]["selected"] == "true"]
        require(len(selected) == 1 and (expected is None or selected == [expected]), "Wrong drawer tab")
        return selected[0], [box(tabs[k]) for k in names]

    w, h = chat()
    def reveal():
        gesture("swipe", w // 6, h // 2, w * 9 // 10, h // 2, 300)

    reveal()
    original, bounds = drawer()
    left, middle, right = bounds
    require(left[2] <= middle[0] and middle[2] <= right[0], "Tabs overlap")
    y = (middle[1] + middle[3]) // 2
    from io import BytesIO
    from PIL import Image
    fill = None
    for name in ("任务", "全部", "最近"):
        x, _, r, _ = bounds[names.index(name)]
        gesture("tap", (x + r) // 2, y)
        screen = Image.open(BytesIO(subprocess.check_output(
            [*connection, "exec-out", "screencap", "-p"], timeout=10)))
        colors = [screen.getpixel((l + (r-l)//6, y))[:3] for l, _, r, _ in bounds]
        selected = colors.pop(names.index(name))
        require(colors[0] == colors[1] != selected, "Indicator did not move to " + name)
        fill = fill or selected
        # Compare the curved shoulders and centerline away from the label.
        inset = (middle[3] - middle[1]) // 7
        for px in (x + inset, r - inset):
            for py in (middle[1] + inset, y, middle[3] - inset):
                require(screen.getpixel((px, py))[:3] == fill == selected, "Uneven tab fill " + name)
        # Live timers can keep UIAutomator waiting indefinitely for idle.
        if name != "任务":
            drawer(name)
    start, end = sum(right[::2]) // 2, sum(left[::2]) // 2
    gesture("swipe", middle[0], h * 2 // 3, middle[0], h // 3, 380)
    drawer("最近")
    gesture("swipe", end, h // 2, start, h // 2, 300)
    drawer("最近")
    for row in (y, h // 2):
        gesture("swipe", start, row, end, row, 300)
        chat()
        reveal()
        drawer("最近")
    x, _, r, _ = bounds[names.index(original)]
    gesture("tap", (x + r) // 2, y)
    drawer(original)
    gesture("tap", w * 95 // 100, h // 2)
    chat()
    print("PASS phone drawer taps, horizontal gestures, reopen and outside dismissal")
    raise SystemExit(0)

if args.menus:
    def tap(name):
        hits = [n for n in hierarchy() if name in (n["content-desc"], n["text"])]
        if len(hits) > 1:
            hits = [n for n in hits if n["clickable"] == "true"]
        require(len(hits) == 1, "Missing or ambiguous control " + name)
        x, y, r, b = box(hits[0])
        foreground()
        adb("shell", "input", "tap", str((x+r)//2), str((y+b)//2))
        time.sleep(.45)

    def verify(expected, removed, stable=None):
        nodes = hierarchy()
        labels = [n["text"] for n in nodes]
        for label in expected:
            require(any(t.startswith(label) for t in labels), "Missing menu action " + label)
        for label in removed:
            require(label not in labels, "Obsolete action " + label)
        window = box(nodes[0])
        if stable is not None:
            require(window == stable, "Submenu resized or moved the native window")
        return window

    def back():
        foreground()
        adb("shell", "input", "keyevent", "4")
        time.sleep(.45)

    def dismiss_outside(screen, title, menu=False):
        popup = hierarchy()
        require(any(n["text"] == title for n in popup), "Unexpected popup")
        require(not any(n["content-desc"] == "关闭" for n in popup), "Redundant close icon")
        left, top, right, bottom = screen
        x, y, r, b = box(popup[0])
        if menu:
            # The transparent overlay spans the screen. Only the column is visible.
            columns = [box(n) for n in popup if n["class"] == "android.widget.FrameLayout"
                       and n["clickable"] == "true" and box(n) != box(popup[0])]
            require(len(columns) == 1, "Expected one menu column")
            x, y, r, b = columns[0]
        # Only tap inside the app and outside the visible panel.
        spaces = [(x-left, (left+x)//2, (top+bottom)//2),
                  (right-r, (right+r)//2, (top+bottom)//2),
                  (y-top, (left+right)//2, (top+y)//2),
                  (bottom-b, (left+right)//2, (bottom+b)//2)]
        gap, tx, ty = max(spaces)
        require(gap > 40, "No safe outside area")
        foreground()
        adb("shell", "input", "tap", str(tx), str(ty))
        time.sleep(.5)
        require(any(n["content-desc"] == "更多操作" for n in hierarchy()), "Popup still open")

    if args.chat:
        screen = box(hierarchy()[0])
        tap("更多操作")
        global_items = ["设置", "电脑与连接", "通知记录"]
        verify(["执行详情", "搜索本会话", "管理会话"] + (global_items if args.layout == "phone" else []),
               ["问题目录", "继续生成"] + (global_items if args.layout == "tablet" else []))
        dismiss_outside(screen, "搜索本会话", menu=True)
        tap("更多操作")
        tap("搜索本会话")
        tap("时间    不限时间")
        tap("最近 7 天")
        verify(["时间    最近 7 天", "类型", "来源"], [])
        back()
        verify(["管理会话", "执行详情"], [])
        back()
        tap("工具")
        window = verify(["会话媒体", "项目文件", "草稿历史", "快捷指令"], ["引用项目文件", "会话文件"])
        tap("会话媒体")
        verify(["全部", "图片", "视频"], ["其他", "传输中心"], window)
        def media_tab(label):
            node = next(n for n in hierarchy() if n["clickable"] == "true" and label in (n["text"], n["content-desc"]))
            return box(node)

        x, y, r, b = media_tab("图片")
        _, ty, _, tb = box(next(n for n in hierarchy() if n["content-desc"] == "返回上一级"))
        require((b-y) >= .8*(tb-ty), "Media tab hit area collapsed")
        if args.swipe:
            for start, end, selected in [("视频", "全部", "图片"), ("全部", "视频", "全部")]:
                x1, y1, r1, b1 = media_tab(start)
                x2, _, r2, _ = media_tab(end)
                foreground()
                adb("shell", "input", "swipe", str((x1+r1)//2), str((y1+b1)//2),
                    str((x2+r2)//2), str((y1+b1)//2), "300")
                time.sleep(.5)
                require(any(n["selected"] == "true" and selected in (n["text"], n["content-desc"])
                            for n in hierarchy()), "Media swipe did not select " + selected)
        tap("视频")
        tap("图片")
        back()
        verify(["会话媒体", "项目文件"], ["引用项目文件"], window)
        tap("快捷指令")
        verify(["/skills", "/plan", "/plugins", "/goal", "/compact"], ["高级指令"], window)
        tap("/plugins    插件")
        verify(["插件"] + (["快捷指令", "会话媒体"] if args.layout == "tablet" else []), [], window)
        back()
        verify(["/plugins"], [], window)
        back()
        back()
    else:
        # A pinned project may be absent, or the strip can start with chats.
        home = hierarchy()
        pins = [n for n in home if n["text"] == "置顶"]
        if pins:
            left, _, _, bottom = box(pins[0])
            chips = [n for n in home if n["class"] == "android.widget.TextView" and
                     n["clickable"] == "true" and n["text"] and not n["content-desc"] and
                     left <= box(n)[0] < left + 40 and bottom <= box(n)[1] <= bottom + 24]
            if len(chips) == 1:
                x, y, r, b = box(chips[0])
                foreground()
                adb("shell", "input", "tap", str((x+r)//2), str((y+b)//2))
                time.sleep(.5)
                project = hierarchy()
                require(any(n["text"] == "新对话" for n in project), "Project menu missing")
                px, py, pr, pb = box(project[0])
                require(px <= x + 24 and pr >= r and (py >= b or pb <= y), "Detached project menu")
                back()

        def settings():
            tap("更多" if args.layout == "tablet" else "更多操作")
            window = verify(["电脑与连接", "通知记录", "设置"] + (["只看未读"] if args.layout == "phone" else []),
                            ["任务中心", "批量管理"] + (["只看未读"] if args.layout == "tablet" else []))
            tap("设置")
            return window

        window = settings()
        verify(["外观与显示", "消息与同步", "通知", "隐私与安全", "高级设置"],
               ["清除离线记录", "异地组网地址", "文字与间距"], window)
        tap("消息与同步")
        verify(["执行中发送消息", "追加到当前轮次", "排队", "每次询问", "输入框文字同步", "自动同步阅读位置"] +
               (["外观与显示", "电脑与连接"] if args.layout == "tablet" else []),
               ["听写", "键盘听写", "听写完成后", "分享当前阅读位置"], window)
        require(not any(n["text"].startswith("听写 ·") for n in hierarchy()), "Duplicate dictation setting")
        back()
        tap("通知 · 需要检查" if any(n["text"] == "通知 · 需要检查" for n in hierarchy()) else "通知")
        verify(["后台通知", "仅提醒审批和问答", "多设备通知优先级", "系统通知设置"], [], window)
        back()
        tap("外观与显示")
        verify(["主题", "阅读样式", "跟随系统", "浅色", "深色", "标准", "舒展", "大字", "紧凑"] +
               (["平板交互与快捷键", "消息与同步", "电脑与连接"] if args.layout == "tablet" else []), [], window)
        if args.layout == "phone":
            columns = [box(n) for n in hierarchy() if n["class"] == "android.widget.FrameLayout"
                       and n["clickable"] == "true" and box(n) != window]
            require(len(columns) == 1, "Missing phone menu")
            x, y, r, b = columns[0]
            start, mid = x + (r-x)//6, (y+b)//2
            # A short drag rebounds, a longer one returns exactly one level.
            for distance, expected in [((r-x)//8, "阅读样式"), ((r-x)*2//3, "外观与显示")]:
                foreground()
                adb("shell", "input", "swipe", str(start), str(mid), str(start+distance), str(mid), "180")
                time.sleep(.45)
                verify([expected], [] if expected == "阅读样式" else ["阅读样式"], window)
        else:
            back()
        back()
        back()
    print("PASS", args.layout, "chat menus" if args.chat else "home, settings, sync, appearance")

if args.chat:
    nodes = hierarchy()
    def control(name):
        found = [n for n in nodes if n["content-desc"] == name and n["clickable"] == "true"]
        require(len(found) == 1, "Missing or duplicate " + name)
        return box(found[0])

    x, y, r, bottom = control("问题目录")
    require(not any(n["content-desc"] == "展开编辑草稿" for n in nodes), "Removed editor still present")
    more, top, _, end = control("更多操作")
    require(r <= more and abs(y - top) <= 2 and abs(bottom - end) <= 2, "Directory outside chat header")
    expand, ey, _, _ = control("全屏编辑")
    require(ey > bottom and any(n["class"] == "android.widget.EditText" and 0 <= expand - box(n)[2] <= 12
                and abs(box(n)[1] - ey) <= 8 for n in nodes), "Fullscreen control must be beside input")
    foreground()
    adb("shell", "input", "tap", str((x + r) // 2), str((y + bottom) // 2))
    time.sleep(.8)
    panel = hierarchy()
    require(any(n["text"] == "上一条提问" for n in panel), "Missing question actions")
    require(any(n["text"] == "问题目录" for n in panel), "Missing directory")
    foreground()
    adb("shell", "input", "keyevent", "4")
    print("PASS", args.layout, "chat directory")
    raise SystemExit(0)

tabs, original, options, compose = inspect()
if args.sections:
    require(original, "Cannot identify active tab")

    def hit(bounds):
        x, y, r, b = bounds
        foreground()
        adb("shell", "input", "tap", str((x+r)//2), str((y+b)//2))
        time.sleep(.65)

    def headers():
        # A split view can scroll to the active chat when its project becomes visible.
        if args.layout == "tablet":
            hit(tabs["全部"])
        nodes = hierarchy()
        width = box(nodes[0])[2]
        return {n["content-desc"][2:]: (n["content-desc"][:2], box(n)) for n in nodes
                if n["clickable"] == "true" and re.fullmatch("(收起|展开).+分区", n["content-desc"])
                and (args.layout != "tablet" or box(n)[0] < width * .46)}

    changed = []
    try:
        hit(tabs["全部"])
        if original != "全部" and args.layout == "phone":
            hit(tabs["全部"])
        for _ in range(args.sections):
            current = headers()
            choices = [name for name, (action, rect) in current.items()
                       if action == "收起" and (args.layout == "tablet" or rect[3] < compose[1])]
            require(choices, "Expected an expanded section in view")
            name = choices[0]
            hit(current[name][1])
            changed.append(name)
            folded = headers()
            require(all(folded.get(k, ("",))[0] == "展开" for k in changed), "Section did not collapse independently")
        hit(tabs["最近"])
        hit(tabs["全部"])
        folded = headers()
        require(all(folded.get(k, ("",))[0] == "展开" for k in changed), "Section states lost across tabs")
    finally:
        for name in reversed(changed):
            current = headers()
            if name in current and current[name][0] == "展开":
                hit(current[name][1])
                require(headers().get(name, ("",))[0] == "收起", "Failed to restore section")
        if original != "全部":
            hit(tabs[original])
    print("PASS", args.layout, args.sections, "sections, tab persistence and restore")
if args.cycle:
    require(original, "Cannot identify active tab")
    for title in [t for t in tabs if t != original] + [original]:
        x, y, r, b = tabs[title]
        foreground()
        adb("shell", "input", "tap", str((x + r) // 2), str((y + b) // 2))
        time.sleep(.65)
        tabs, active, options, current = inspect()
        require(active == title and not options, "Unexpected tab or options")
        require(current == compose, "Compose shifted")
        print("PASS", args.layout, title)
else:
    print("PASS", args.layout, "layout")

if args.swipe:
    require(original, "Cannot identify active tab")
    titles = list(tabs)
    origin = titles.index(original)
    index = origin
    for target in (0, 1, 2, 1, 0, origin):
        while index != target:
            step = 1 if target > index else -1
            header = min(index, index + step) == 0
            x, top, r, bottom = tabs[titles[0]]
            left = (x + r) // 2
            right = sum(tabs[titles[-1]][::2]) // 2
            y = (top + bottom) // 2 if header else bottom + 5 * (bottom - top)
            if args.layout == "phone" and not header:
                right = compose[2] + 50
            start, end = (right, left) if step > 0 else (left, right)
            foreground()
            adb("shell", "input", "swipe", str(start), str(y), str(end), str(y), "280")
            time.sleep(.65)
            tabs, active, options, current = inspect()
            index += step
            require(active == titles[index] and not options, "Wrong tab after swipe")
            require(current == compose, "Compose shifted")
            print("PASS", args.layout, "strip" if header else "body", active)
