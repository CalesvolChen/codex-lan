param([switch]$SandboxCheck)
$ErrorActionPreference='Stop'
$exe=Join-Path $PSScriptRoot 'dist\CodexLAN.exe'
if ($SandboxCheck) {
    $previous=$env:LOCALAPPDATA
    try {
        $env:LOCALAPPDATA=Join-Path $PSScriptRoot 'work\check'
        $check=Start-Process -FilePath $exe -ArgumentList '--check' -WorkingDirectory $PSScriptRoot -WindowStyle Hidden -Wait -PassThru
        if($check.ExitCode){throw 'Isolated tray lifecycle test failed'}
    } finally { $env:LOCALAPPDATA=$previous }
} else {
    Start-Process -FilePath $exe -WorkingDirectory $PSScriptRoot
}
