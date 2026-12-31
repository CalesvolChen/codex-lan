package lan.codex.mobile;

import android.os.SystemClock;
import java.util.concurrent.ConcurrentHashMap;

final class Iroh {
 private static native boolean init(android.content.Context app);
 private static native int open(long a,long b,long c,long d);
 private static final ConcurrentHashMap<String,Long> retry=new ConcurrentHashMap<>();
 private static android.content.SharedPreferences prefs(){
  return LanRoutes.app.getSharedPreferences("iroh",0);
 }
 static void learn(String pin,String id){
  if(LanRoutes.app==null)return;
  if(id.matches("[0-9a-f]{64}"))prefs().edit().putString(pin,id).apply();
  else prefs().edit().remove(pin).apply();
 }
 static String peer(String pin){
  return LanRoutes.app==null?"":prefs().getString(pin,"");
 }
 static boolean remote(String pin){
  return retry.getOrDefault(pin,0L)>SystemClock.elapsedRealtime();
 }
 static void clear(){retry.clear();}
 static int tunnel(String id){
  try{
   System.loadLibrary("codex_iroh");
   if(!init(LanRoutes.app))return 0;
   long[] key=new long[4];
   for(int i=0;i<4;i++)key[i]=Long.parseUnsignedLong(id.substring(i*16,i*16+16),16);
   return open(key[0],key[1],key[2],key[3]);
  }catch(LinkageError|RuntimeException unavailable){return 0;}
 }
 static void connected(String pin){retry.put(pin,SystemClock.elapsedRealtime()+20000);}
}
