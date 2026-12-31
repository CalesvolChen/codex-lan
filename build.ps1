param([string]$Sdk=$env:ANDROID_HOME,[switch]$Iroh)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
$key="$env:LOCALAPPDATA\CodexLAN\mobile.p12"
$pw="$key.pass"
if((Test-Path -LiteralPath ../snapshot.json) -and (!(Test-Path -LiteralPath $key -PathType Leaf) -or !(Test-Path -LiteralPath $pw -PathType Leaf))){
 throw 'Isolated builds require the existing signing pair. Verify the primary installation first.'
}
if(!$Sdk){$Sdk=$env:ANDROID_SDK_ROOT}
$profilePath="$env:LOCALAPPDATA\CodexLAN\development\profile.json"
if(!$Sdk -and (Test-Path -LiteralPath $profilePath)){
 $Sdk=(Get-Content -LiteralPath $profilePath -Raw -Encoding utf8 | ConvertFrom-Json).sdk
}
if(!$Sdk -and (Test-Path .local/android-sdk.txt)){$Sdk=(Get-Content .local/android-sdk.txt -First 1).Trim()}
if(!$Sdk){$Sdk="$env:LOCALAPPDATA\Android\Sdk"}
if(!(Test-Path -LiteralPath "$Sdk\platforms\android-36\android.jar")){throw 'Set ANDROID_HOME or pass -Sdk with Android Platform 36 installed.'}
$bt="$Sdk\build-tools\36.0.0"
$jar="$Sdk\platforms\android-36\android.jar"
$b="work\build-$PID"
New-Item -Force -ItemType Directory "$b\classes",dist,"$env:LOCALAPPDATA\CodexLAN"|Out-Null
function Invoke-BuildStep($exe){ & $exe @args; if($LASTEXITCODE){throw "Failed $exe"}}
Invoke-BuildStep "$bt\aapt2.exe" compile --dir android/res -o "$b\res.zip"
Invoke-BuildStep "$bt\aapt2.exe" link -A android/assets -I $jar --manifest android/AndroidManifest.xml -o "$b\app.apk" "$b\res.zip"
Invoke-BuildStep javac '-J-Dstderr.encoding=UTF-8' '-J-Dstdout.encoding=UTF-8' -encoding UTF-8 --release 11 -cp "$jar;lib\*" -d "$b\classes" (Get-ChildItem android/*.java).FullName
Invoke-BuildStep jar cf "$b\classes.jar" -C "$b\classes" .
Invoke-BuildStep "$bt\d8.bat" --min-api 28 --lib $jar --output $b "$b\classes.jar" lib/core.jar lib/commonmark.jar lib/commonmark-ext-gfm-tables.jar lib/commonmark-ext-gfm-strikethrough.jar
Invoke-BuildStep jar uf "$b\app.apk" -C $b classes.dex
if($Iroh -or (Test-Path -LiteralPath .local/iroh.enabled)){
 & "$PSScriptRoot/build-iroh.ps1" -Sdk $Sdk
 New-Item -ItemType Directory -Force "$b/lib/arm64-v8a" | Out-Null
 Copy-Item iroh/target/aarch64-linux-android/debug/libcodex_iroh.so "$b/lib/arm64-v8a/"
 Invoke-BuildStep jar uf "$b/app.apk" -C $b lib
 Copy-Item iroh/target/debug/codex-iroh-host.exe dist/codex-iroh.exe
}
Invoke-BuildStep "$bt\zipalign.exe" -f -p 4 "$b\app.apk" "$b\aligned.apk"
if(!(Test-Path $key)){
 if((Test-Path -LiteralPath ../snapshot.json) -or (Test-Path -LiteralPath $pw)){throw 'Missing signing key. Existing signing material was preserved.'}
 [IO.File]::WriteAllText($pw,[Guid]::NewGuid().ToString('N'))
 Invoke-BuildStep keytool -genkeypair -keystore $key '-storepass:file' $pw -alias lan -keyalg RSA -keysize 3072 -dname 'CN=Codex LAN local' -validity 10000
}
Invoke-BuildStep "$bt\apksigner.bat" sign --ks $key --ks-pass "file:$pw" --v4-signing-enabled false --out "$b/Codex-LAN.apk" "$b\aligned.apk"
Invoke-BuildStep "$bt\apksigner.bat" verify "$b/Codex-LAN.apk"
$manifest=([xml](Get-Content android/AndroidManifest.xml -Raw)).manifest
$package=(& "$bt\aapt2.exe" dump badging "$b/Codex-LAN.apk")[0]
if($LASTEXITCODE -or !$package.Contains("versionCode='$($manifest.versionCode)'") -or !$package.Contains("versionName='$($manifest.versionName)'")){throw 'APK version mismatch'}
"$($manifest.versionName) $($manifest.versionCode) $((Get-FileHash "$b/Codex-LAN.apk").Hash)" | Set-Content dist/Codex-LAN.sha256 -Encoding ascii
Move-Item -LiteralPath "$b/Codex-LAN.apk" -Destination dist/Codex-LAN.apk -Force
Write-Output "Build intermediates: $b"
