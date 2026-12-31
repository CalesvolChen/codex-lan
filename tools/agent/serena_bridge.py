"""Project-only stdio adapter. Forward read-only Serena calls, bind Android references with javac."""
import asyncio
import json
import os
import sys
from contextlib import asynccontextmanager

from mcp import ClientSession, StdioServerParameters, types
from mcp.client.stdio import stdio_client
from mcp.server.lowlevel import Server
from mcp.server.stdio import stdio_server

import symbols

ROOT, BASE = symbols.ROOT, symbols.BASE
TOOLS = ("initial_instructions", "find_symbol", "find_referencing_symbols",
         "get_symbols_overview", "find_declaration", "find_implementations", "get_diagnostics_for_file")


@asynccontextmanager
async def connect(native=True):
    exe = BASE / "venv/Scripts/serena.exe"
    args = ["start-mcp-server", "--context", "codex", "--project", str(ROOT),
            "--enable-web-dashboard", "false", "--open-web-dashboard", "false",
            "--enable-gui-log-window", "false"]
    if not native:
        exe, args = sys.executable, ["-B", __file__]
    params = StdioServerParameters(command=str(exe), args=args, cwd=ROOT,
        env={**os.environ, "SERENA_HOME": str(BASE / "home"), "PYTHONUTF8": "1"})
    async with stdio_client(params) as streams, ClientSession(*streams) as client:
        await client.initialize()
        yield client


def reply(text, error=False):
    return types.CallToolResult(content=[types.TextContent(type="text", text=text)], is_error=error)


async def serve():
    async with connect() as client:
        tools = {t.name: t for t in (await client.list_tools()).tools if t.name in TOOLS}
        bound = ("find_referencing_symbols", "find_implementations")
        for name in bound:
            if name in tools:
                tools[name].output_schema = None
                tools[name].description = ("Android production Java uses javac, 1-based locations, "
                    "Class/method names, all overloads. No runtime or test references. ") + (tools[name].description or "")

        async def listing(ctx, params):
            return types.ListToolsResult(tools=list(tools.values()))

        lock = asyncio.Lock()
        js_ready = False

        async def call(ctx, params):
            nonlocal js_ready
            if params.name not in tools:
                return reply("Unavailable read-only tool", True)
            args = params.arguments or {}
            path = (args.get("relative_path") or "").replace("\\", "/").removeprefix("./")
            if not js_ready and path.startswith("desktop/") and params.name in bound:
                async with lock:
                    if not js_ready:
                        await client.call_tool("get_symbols_overview", {"relative_path": "desktop/server.mjs"})
                        probe = await client.call_tool("find_referencing_symbols",
                            {"relative_path": "desktop/queue.mjs", "name_path": "queue"})
                        if probe.is_error or "server.mjs" not in probe.content[0].text:
                            return reply("Desktop index incomplete; use kit.py refs and verify source", True)
                        js_ready = True
            if path.startswith("android/") and path.endswith(".java") and params.name in bound:
                try:
                    async with lock:
                        data = await asyncio.to_thread(symbols.references, args, params.name == "find_implementations")
                    text = json.dumps(data, ensure_ascii=False)
                    if 0 < (args.get("max_answer_chars") or 0) < len(text):
                        return reply(f"Need {len(text)} chars; narrow the symbol or raise max_answer_chars", True)
                    return reply(text)
                except Exception as exc:
                    return reply(f"Unverified Java references: {exc}. Use kit.py refs with a simple name.", True)
            return await client.call_tool(params.name, args, read_timeout_seconds=100)

        server = Server("codex-lan-serena", on_list_tools=listing, on_call_tool=call)
        async with stdio_server() as streams:
            await server.run(*streams, server.create_initialization_options())


async def doctor():
    async with connect(False) as client:
        names = {t.name for t in (await client.list_tools()).tools}
        if names != set(TOOLS):
            raise RuntimeError(f"Unexpected tool set: {names ^ set(TOOLS)}")

        async def check(name, **args):
            res = await client.call_tool(name, args, read_timeout_seconds=110)
            text = res.content[0].text
            if res.is_error or text.startswith("Error executing tool"):
                raise RuntimeError(text[:250])
            return text

        await check("initial_instructions")
        await check("get_symbols_overview", relative_path="android/ReceiptPolicy.java")
        for path, symbol, expected in [
            ("android/ReceiptPolicy.java", "ReceiptPolicy/resolve", ["QuickRecovery.poll", "SendRecovery.settle"]),
            ("desktop/queue.mjs", "queue", ["server.mjs"]),
            ("desktop/access.mjs", "guestAllowed", ["server.mjs"])]:
            if symbol.split("/")[-1] not in await check("find_symbol", relative_path=path, name_path_pattern=symbol):
                raise RuntimeError("Missing definition: " + symbol)
            text = await check("find_referencing_symbols", relative_path=path, name_path=symbol)
            if not all(s in text for s in expected):
                raise RuntimeError("Incomplete references: " + symbol)
            print("PASS", symbol, "=>", *expected)
        impl = await check("find_implementations", relative_path="android/Handover.java", name_path="Handover/Network")
        if "LanRoutes.java" not in impl:
            raise RuntimeError("Missing Android interface implementation")
        decl = await check("find_declaration", relative_path="desktop/server.mjs", regex=r"jobs\s*=\s*(queue)\(")
        if "queue.mjs" not in decl:
            raise RuntimeError("Missing queue declaration")
        await check("get_diagnostics_for_file", relative_path="desktop/queue.mjs")
        print("PASS", len(names), "read-only tools")


async def desktop_impact(path, name):
    from kit import plan
    if not path.startswith("desktop/") or not path.endswith(".mjs") or not (ROOT / path).resolve().is_relative_to(ROOT / "desktop"):
        raise ValueError("Expected desktop/path.mjs")
    async with connect(False) as client:
        result = await client.call_tool("find_referencing_symbols",
            dict(relative_path=path, name_path=name, max_answer_chars=60000))
        if result.is_error:
            raise RuntimeError(result.content[0].text[:200])
        rows = json.loads(result.content[0].text)
        if not rows:
            raise RuntimeError("No desktop references verified; cross-check with refs")
        callers = {f.replace(chr(92), "/"): sorted({row["name_path"] for group in groups.values()
                   for row in group}) for f, groups in rows.items()}
        nodes, java = plan([path])
        print(json.dumps(dict(references=callers, node=nodes, java=java, scope="desktop LSP references")))


if __name__ == "__main__":
    if "--impact" in sys.argv:
        asyncio.run(desktop_impact(*sys.argv[2:]))
    else:
        asyncio.run(doctor() if "--doctor" in sys.argv else serve())
