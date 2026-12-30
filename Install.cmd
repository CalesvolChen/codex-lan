@echo off
pwsh.exe -NoProfile -File "%~dp0Install-LAN.ps1" %*
if errorlevel 1 pause
