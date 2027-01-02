"""Share one locally launched project program. Run from the registered project root."""
import argparse
import base64
import codecs
import hashlib
import io
import json
import os
from pathlib import Path
import secrets
import subprocess
import threading
from http.server import BaseHTTPRequestHandler, HTTPServer


def window_api(pid, title):
    import ctypes as c
    from ctypes import wintypes as w
    from PIL import Image
    user, gdi = c.windll.user32, c.windll.gdi32
    user.SetProcessDPIAware()
    user.FindWindowW.restype = user.GetDC.restype = user.WindowFromPoint.restype = w.HANDLE
    gdi.CreateCompatibleDC.restype = gdi.CreateCompatibleBitmap.restype = gdi.SelectObject.restype = w.HANDLE
    target = None

    def capture(body):
        nonlocal target
        handle = user.FindWindowW(None, title)
        if not handle or target and target != handle:
            raise ValueError()
        hwnd = w.HWND(handle)
        owner = w.DWORD()
        user.GetWindowThreadProcessId(hwnd, c.byref(owner))
        rect = w.RECT()
        if owner.value != pid or not user.IsWindowVisible(hwnd) or user.IsIconic(hwnd) or not user.GetClientRect(hwnd, c.byref(rect)):
            raise ValueError()
        target = handle
        width, height = rect.right, rect.bottom
        if not (0 < width <= 8192 and 0 < height <= 8192 and width * height <= 16000000):
            raise ValueError()
        dc = w.HDC(user.GetDC(hwnd))
        mem = w.HDC(gdi.CreateCompatibleDC(dc))
        bitmap = w.HBITMAP(gdi.CreateCompatibleBitmap(dc, width, height))
        old = w.HANDLE(gdi.SelectObject(mem, bitmap))
        try:
            if not all((dc, mem, bitmap, old)) or not user.PrintWindow(hwnd, mem, 3):
                raise ValueError()
            raw = c.create_string_buffer(width * height * 4)
            if gdi.GetBitmapBits(bitmap, len(raw), raw) != len(raw):
                raise ValueError()
            image = Image.frombytes("RGB", (width, height), raw.raw, "raw", "BGRX")
        finally:
            gdi.SelectObject(mem, old)
            gdi.DeleteObject(bitmap)
            gdi.DeleteDC(mem)
            user.ReleaseDC(hwnd, dc)
        image.thumbnail((1600, 1200))
        out = io.BytesIO()
        image.save(out, "JPEG", quality=86)
        data = out.getvalue()
        frame = hashlib.sha256(data).hexdigest()
        if body["op"] == "click":
            if frame != body.get("frame"):
                return {"conflict": True}
            x, y = int(body["x"] * width), int(body["y"] * height)
            if not (0 <= x < width and 0 <= y < height):
                raise ValueError()
            point = w.POINT(x, y)
            if not user.ClientToScreen(hwnd, c.byref(point)):
                raise ValueError()
            child = w.HWND(user.WindowFromPoint(point))
            if not child or child.value != handle and not user.IsChild(hwnd, child):
                raise ValueError()
            user.GetWindowThreadProcessId(child, c.byref(owner))
            if owner.value != pid or not user.ScreenToClient(child, c.byref(point)):
                raise ValueError()
            pos = point.x | (point.y << 16)
            if not user.PostMessageW(child, 0x201, 1, pos) or not user.PostMessageW(child, 0x202, 0, pos):
                raise ValueError()
            return {"ok": True}
        if frame == body.get("frame"):
            return {"frame": frame}
        return {"frame": frame, "data": base64.b64encode(data).decode()}
    return capture


def terminal_api(child):
    text = ""
    def reader():
        nonlocal text
        decode = codecs.getincrementaldecoder("utf-8")("replace")
        while part := child.stdout.read1(8192):
            chunk = decode.decode(part)
            text = (text + chunk)[-65536:]
            print(chunk, end="", flush=True)
    threading.Thread(target=reader, daemon=True).start()

    def terminal(body):
        if body["op"] == "line":
            line = body["line"]
            if len(line) > 4096 or not line.isprintable() and line:
                raise ValueError()
            child.stdin.write((line + "\n").encode())
            child.stdin.flush()
        return {"data": text}
    return terminal


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--window", help="Exact title of the launched program's visible window (requires Pillow)")
    parser.add_argument("--input", action="store_true", help="Allow project developers to send stdin lines or click this window")
    parser.add_argument("command", nargs=argparse.REMAINDER)
    args = parser.parse_args()
    command = args.command
    if command[:1] == ["--"]:
        command = command[1:]
    if not command:
        parser.error("provide a trusted project command after --")
    folder = str(Path.cwd().resolve()).lower()
    kind = "window" if args.window else "terminal"
    root = Path(os.environ["LOCALAPPDATA"]) / "CodexLAN" / "phone"
    reg = root / ("desk-" + kind + "-" + hashlib.sha256(folder.encode()).hexdigest() + ".json")
    token, session = secrets.token_hex(32), secrets.token_hex(16)

    class Handler(BaseHTTPRequestHandler):
        def setup(self):
            self.request.settimeout(4)
            super().setup()

        def log_message(self, *args):
            pass

        def do_POST(self):
            try:
                if self.path != "/" or not secrets.compare_digest(self.headers.get("Authorization", ""), "Bearer " + token):
                    raise ValueError()
                size = int(self.headers["Content-Length"])
                if not 0 < size < 32768 or child.poll() is not None:
                    raise ValueError()
                body = json.loads(self.rfile.read(size))
                if body["op"] != ("screen" if args.window else "terminal") and not (
                        args.input and body["op"] == ("click" if args.window else "line")):
                    raise ValueError()
                response = json.dumps(dict(action(body), session=session, control=args.input)).encode()
            except Exception:
                self.send_error(403)
                return
            self.send_response(200)
            self.send_header("Content-Length", str(len(response)))
            self.end_headers()
            self.wfile.write(response)

    print("Sharing with this project's authorized developers:", kind, "input enabled" if args.input else "output only", flush=True)
    with HTTPServer(("127.0.0.1", 0), Handler) as server:
        server.timeout = .5
        child = subprocess.Popen(command, stdin=subprocess.DEVNULL if args.window else subprocess.PIPE,
                                 stdout=None if args.window else subprocess.PIPE, stderr=subprocess.STDOUT)
        try:
            action = window_api(child.pid, args.window) if args.window else terminal_api(child)
            tmp = reg.with_suffix("." + session)
            tmp.write_text(json.dumps(dict(id=session, port=server.server_port, token=token)), encoding="utf-8")
            tmp.replace(reg)
            while child.poll() is None:
                server.handle_request()
        finally:
            if reg.exists() and json.loads(reg.read_text())["id"] == session:
                reg.unlink()
            if child.stdin:
                child.stdin.close()


if __name__ == "__main__":
    main()
