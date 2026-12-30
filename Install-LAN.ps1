param([switch]$VerifyOnly,[switch]$Rollback)
$ErrorActionPreference='Stop'
$root=$PSScriptRoot
if($Rollback){$root=Join-Path $root 'acceptance\rollback\v120'}
$exe=Join-Path $root 'dist\CodexLAN.exe'
$node=Join-Path $env:ProgramFiles 'nodejs\node.exe'
foreach($p in @($exe,$node,(Join-Path $root 'desktop\server.mjs'),(Join-Path $root 'lib\core.jar'),(Join-Path $root 'dist\Codex-LAN.apk'))){
 if(!(Test-Path -LiteralPath $p -PathType Leaf)){throw "Missing $p"}
}
if([int](& $node -p "process.versions.node.split('.')[0]") -lt 24){throw 'Node 24 required'}
& $node --check (Join-Path $root 'desktop\server.mjs')
if($LASTEXITCODE){throw 'Server syntax check failed'}
Get-Command java,python -ErrorAction Stop | Out-Null
& python -c "import cryptography"
if($LASTEXITCODE){throw 'Python cryptography required'}
if($VerifyOnly){Write-Output 'Runtime dependencies OK';return}
if(Get-Process -Name CodexLAN -ErrorAction SilentlyContinue){throw 'Exit the Codex LAN tray before switching versions. Leave Codex open.'}
$installed=Start-Process -FilePath $exe -ArgumentList '--install' -WindowStyle Hidden -PassThru -Wait
if($installed.ExitCode){throw 'Startup registration failed'}
Start-Process -FilePath $exe -ArgumentList '--login' -WindowStyle Hidden
Write-Output 'Codex LAN installed for this Windows user. Keep this folder in place.'
