param([string]$Sdk,[switch]$Offline)
$ErrorActionPreference='Stop'
$env:Path="$HOME\.cargo\bin;$env:Path"
$ndk=(Get-ChildItem "$Sdk/ndk" -Directory | Sort-Object Name -Descending | Select-Object -First 1).FullName
$bin="$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin"
$env:CC_aarch64_linux_android="$bin/clang.exe"
$env:CFLAGS_aarch64_linux_android="--target=aarch64-linux-android28"
$env:AR_aarch64_linux_android="$bin/llvm-ar.exe"
$env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$bin/aarch64-linux-android28-clang.cmd"
$opts=@()
if($Offline){$opts+='--offline'}
cargo build --locked --manifest-path iroh/Cargo.toml --target aarch64-linux-android --lib @opts
if($LASTEXITCODE){throw 'Android Iroh failed'}
cargo build --locked --manifest-path iroh/Cargo.toml @opts
if($LASTEXITCODE){throw 'Windows Iroh failed'}
