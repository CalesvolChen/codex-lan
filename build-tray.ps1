param([string]$Output='dist\CodexLAN.exe')
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
& "$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319\csc.exe" /nologo /target:winexe /platform:x64 /optimize+ /utf8output /codepage:65001 /out:$Output /reference:System.Windows.Forms.dll /reference:System.Drawing.dll desktop\Tray.cs desktop\DeviceWindow.cs
if($LASTEXITCODE){throw 'Tray build failed'}
