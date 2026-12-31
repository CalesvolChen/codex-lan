package lan.codex.mobile;

import android.os.SystemClock;
import java.util.concurrent.ConcurrentHashMap;

final class Iroh {
 private static native boolean init(android.content.Context app);
 private static native int open(long a,long b,long c,long d,String profile,String hash);
 private static final ConcurrentHashMap<String,Long> retry=new ConcurrentHashMap<>();
 private static android.content.SharedPreferences prefs(){
  return LanRoutes.app.getSharedPreferences("iroh",0);
 }
 static void learn(String pin,String id,String profile){
  if(LanRoutes.app==null)return;
  if(id.matches("[0-9a-f]{64}"))prefs().edit().putString(pin,id).putString("relay-"+pin,profile).apply();
  else prefs().edit().remove(pin).remove("relay-"+pin).apply();
 }
 static String peer(String pin){
  return LanRoutes.app==null?"":prefs().getString(pin,"");
 }
 static boolean remote(String pin){
  return retry.getOrDefault(pin,0L)>SystemClock.elapsedRealtime();
 }
 static void clear(){retry.clear();}
 static String profile(String pin){return prefs().getString("relay-"+pin,"");}
 static int tunnel(String id,String profile,String token){
  try{
   System.loadLibrary("codex_iroh");
   if(!init(LanRoutes.app))return 0;
   long[] key=new long[4];
   for(int i=0;i<4;i++)key[i]=Long.parseUnsignedLong(id.substring(i*16,i*16+16),16);
   StringBuilder hash=new StringBuilder();
   if(!profile.isEmpty())for(byte b:java.security.MessageDigest.getInstance("SHA-256").digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8)))hash.append(String.format("%02x",b&255));
   return open(key[0],key[1],key[2],key[3],profile,hash.toString());
  }catch(LinkageError|Exception unavailable){return 0;}
 }
 static void connected(String pin){retry.put(pin,SystemClock.elapsedRealtime()+20000);}
}
