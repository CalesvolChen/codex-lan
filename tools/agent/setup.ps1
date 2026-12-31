# Project-local Windows x64 setup. No global command hooks.
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/../..").Path
$base = Join-Path $root '.local/agent-kit'
$serena = Join-Path $base 'venv/Scripts/serena.exe'
$rtk = Join-Path $base 'rtk.exe'
New-Item -ItemType Directory -Force $base, "$root/.serena", "$root/.codex" | Out-Null
if (!(Test-Path $rtk)) {
    $archive = Join-Path $base "rtk-$PID.zip"
    Invoke-WebRequest 'https://github.com/rtk-ai/rtk/releases/download/v1.4.0/rtk-oss-x86_64-pc-windows-msvc.zip' -OutFile $archive
    if ((Get-FileHash $archive).Hash -ne '21b784caca5ade58b7db59ef91cd57d6ba453fe16f4416d47351526b0f65ae37') {
        throw 'Unexpected RTK archive digest'
    }
    Expand-Archive $archive -DestinationPath $base
    Remove-Item -LiteralPath $archive
}
if (!(Test-Path $serena)) {
    if (!(Test-Path "$base/venv")) {
        uv venv --python 3.12 "$base/venv"
        if ($LASTEXITCODE) {throw 'uv venv failed'}
    }
    uv pip install --python "$base/venv/Scripts/python.exe" 'serena-agent==2.1.0'
    if ($LASTEXITCODE) {throw 'Serena install failed'}
}
if (!(Test-Path "$root/.serena/project.yml")) {
    @'
project_name: "Codex LAN"
language_servers: [typescript, java]
agent_interface: tools
read_only: true
ignore_all_files_in_gitignore: true
ignored_paths: ["work/**", "acceptance/**", ".local/**", "dist/**", "android/assets/**", "iroh/target/**", "relay/target/**"]
fixed_tools: [initial_instructions, find_symbol, find_referencing_symbols, get_symbols_overview]
'@ | Set-Content -Encoding utf8 "$root/.serena/project.yml"
}
$cfg = Join-Path $root '.codex/config.toml'
if (!(Test-Path $cfg) -or !(Select-String -LiteralPath $cfg -Pattern '^\s*\[mcp_servers\.serena\]' -Quiet)) {
    $path = $root.Replace('\','/')
    $exe = $serena.Replace('\','/')
    @"

[mcp_servers.serena]
command = "$exe"
args = ["start-mcp-server", "--context", "codex", "--project", "$path", "--enable-web-dashboard", "false", "--open-web-dashboard", "false", "--enable-gui-log-window", "false"]
env = { SERENA_HOME = "$path/.local/agent-kit/home", PYTHONUTF8 = "1" }
enabled_tools = ["initial_instructions", "find_symbol", "find_referencing_symbols", "get_symbols_overview"]
startup_timeout_sec = 180
tool_timeout_sec = 120
"@ | Add-Content -Encoding utf8 -LiteralPath $cfg
}
& $rtk --version
if ($LASTEXITCODE) { throw 'RTK unavailable' }
& $serena --version
if ($LASTEXITCODE) { throw 'Serena unavailable' }
