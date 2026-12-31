"""Migrate only the project-local Serena block created by setup.ps1."""
import json
from pathlib import Path
import re
import tomllib

from ruamel.yaml import YAML
from serena_bridge import BASE, ROOT, TOOLS


def configure():
    cfg = ROOT / ".codex/config.toml"
    yml = ROOT / ".serena/project.yml"
    old = cfg.read_text(encoding="utf-8-sig") if cfg.exists() else ""
    existing = tomllib.loads(old)
    py = (BASE / "venv/Scripts/python.exe").as_posix()
    script = (ROOT / "tools/agent/serena_bridge.py").as_posix()
    hook = (ROOT / "tools/agent/output.py").as_posix()
    cmd = f'python -B "{hook}" --hook'
    if any(c in str(ROOT) for c in '"$%' + chr(96) + '\n\r'):
        raise ValueError("Unsupported shell characters in project path")
    table = existing.get("mcp_servers", {}).get("serena")
    if table is not None:
        legacy = (BASE / "venv/Scripts/serena.exe").as_posix()
        if (table.get("command") not in (legacy, py)
                or set(table) - {"command", "args", "enabled_tools", "env", "startup_timeout_sec", "tool_timeout_sec"}
                or (table["command"] == legacy and table.get("args") != [
                    "start-mcp-server", "--context", "codex", "--project", ROOT.as_posix(),
                    "--enable-web-dashboard", "false", "--open-web-dashboard", "false", "--enable-gui-log-window", "false"])
                or (table["command"] == py and table.get("args") != ["-B", script])
                or table.get("env") != {"SERENA_HOME": (BASE / "home").as_posix(), "PYTHONUTF8": "1"}
                or table.get("startup_timeout_sec") != 180 or table.get("tool_timeout_sec") != 120
                or set(table.get("enabled_tools", [])) not in (set(TOOLS), set(TOOLS[:4]))):
            raise ValueError("Custom Serena config; manual merge required")
        old, n = re.subn(r"(?ms)^\[mcp_servers\.serena\]\s*\n.*?(?=^\[|\Z)", "", old)
        if n != 1:
            raise ValueError("Unexpected Serena table")
    old = old.replace("command = " + json.dumps(f'"{py}" -B "{hook}" --hook'),
                      "command = " + json.dumps(cmd))
    text = old.rstrip() + f"""

[mcp_servers.serena]
command = {json.dumps(py)}
args = {json.dumps(["-B", script])}
env = {{ SERENA_HOME = {json.dumps((BASE / "home").as_posix())}, PYTHONUTF8 = "1" }}
enabled_tools = {json.dumps(TOOLS)}
startup_timeout_sec = 180
tool_timeout_sec = 120
"""
    # Keep the managed block in place on repeated runs.
    hooks = tomllib.loads(old).get("hooks", {}).get("PreToolUse", [])
    if not any(h.get("command") == cmd for group in hooks for h in group.get("hooks", [])):
        text = text[:text.index("[mcp_servers.serena]")] + f"""[[hooks.PreToolUse]]
matcher = "^Bash$"
[[hooks.PreToolUse.hooks]]
type = "command"
command = {json.dumps(cmd)}
timeout = 5

""" + text[text.index("[mcp_servers.serena]"):]
    tomllib.loads(text)
    yaml = YAML()
    config = yaml.load(yml)
    if not config.get("read_only") or set(config.get("fixed_tools", [])) not in (set(TOOLS[:4]), set(TOOLS)):
        raise ValueError("Custom project.yml; manual merge required")
    if set(config["fixed_tools"]) != set(TOOLS):
        config["fixed_tools"] = list(TOOLS)
        yaml.dump(config, yml)
    if not cfg.exists() or cfg.read_text(encoding="utf-8-sig") != text:
        temp = cfg.with_suffix(".agent-kit.tmp")
        with temp.open("x", encoding="utf8") as f:
            f.write(text)
        temp.replace(cfg)


if __name__ == "__main__":
    configure()
