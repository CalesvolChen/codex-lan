param([Parameter(Mandatory=$true)][string]$JsonJar)
$ErrorActionPreference='Stop'
$root=Join-Path $PSScriptRoot '..'
$dir=Join-Path $root "work/wire-$PID"
New-Item -ItemType Directory $dir | Out-Null
# Host equivalents for the Android-only APIs used by TransferWire.
@"
package android.util;
public class Base64 {
 public static final int NO_WRAP=2,URL_SAFE=8;
 public static String encodeToString(byte[] b,int flags){return java.util.Base64.getUrlEncoder().encodeToString(b);}
 public static byte[] decode(String s,int flags){return java.util.Base64.getDecoder().decode(s);}
}
"@ | Set-Content "$dir/Base64.java"
'package android.os; public class SystemClock {public static long elapsedRealtime(){return System.nanoTime()/1000000;}}' | Set-Content "$dir/SystemClock.java"
javac --release 11 -encoding UTF-8 -cp $JsonJar -d $dir "$dir/Base64.java" "$dir/SystemClock.java" "$root/android/TaskScope.java" "$root/android/TaskFeed.java" "$root/android/Changes.java" "$root/android/TransferWire.java" "$PSScriptRoot/WireFixture.java"
if($LASTEXITCODE){throw 'compile failed'}
java -cp "$JsonJar;$dir" lan.codex.mobile.WireFixture
if($LASTEXITCODE){throw 'wire checks failed'}
