package lan.codex.mobile;

import android.app.*;
import android.content.Context;
import android.media.*;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.Settings;

final class NoticeSound {
 static final AudioAttributes ATTR=new AudioAttributes.Builder()
  .setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
 static Uri sound(Context c){
  return Uri.parse("android.resource://"+c.getPackageName()+"/raw/qinglu");
 }
 // Channel sound is immutable. Leave disabled, quiet and personalized legacy channels alone.
 static String channel(NotificationManager m,String kind){
  String id=kind+"_qinglu";
  if(m.getNotificationChannel(id)!=null)return id;
  NotificationChannel old=m.getNotificationChannel(kind);
  if(old!=null&&(old.getImportance()!=NotificationManager.IMPORTANCE_HIGH||
     !Settings.System.DEFAULT_NOTIFICATION_URI.equals(old.getSound())))return kind;
  return id;
 }
 static void create(Context c,NotificationManager m,String kind,String label){
  String id=channel(m,kind);
  if(id.equals(kind)||m.getNotificationChannel(id)!=null)return;
  NotificationChannel ch=new NotificationChannel(id,label+" · 清露",NotificationManager.IMPORTANCE_HIGH);
  ch.setSound(sound(c),ATTR);
  ch.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
  m.createNotificationChannel(ch);
 }
 static long last=-5000;
 static void play(Main a,String kind,boolean preview){
  try{
   if(!start(a,kind)&&preview)a.toast("暂时无法播放，请检查静音、勿扰和通知音量");
  }catch(RuntimeException unavailable){if(preview)a.toast("暂时无法播放提示音");}
 }
 private static boolean start(Main a,String kind){
  long now=SystemClock.elapsedRealtime();
  if(now-last<1500||a.dictation!=null||!a.resumed||a.ws.locked)return false;
  NotificationManager m=Watch.manager(a);
  AudioManager audio=a.getSystemService(AudioManager.class);
  if(audio.getRingerMode()!=AudioManager.RINGER_MODE_NORMAL||audio.getStreamVolume(AudioManager.STREAM_NOTIFICATION)==0||
     m.getCurrentInterruptionFilter()!=NotificationManager.INTERRUPTION_FILTER_ALL)return false;
  NotificationChannel ch=m.getNotificationChannel(channel(m,kind));
  if(ch!=null&&(ch.getSound()==null||ch.getImportance()<NotificationManager.IMPORTANCE_DEFAULT))return false;
  android.view.View card=a.banners.card;
  MediaPlayer player=new MediaPlayer();
  try{
   player.setAudioAttributes(ATTR);
   player.setDataSource(a,sound(a));
   player.setOnCompletionListener(MediaPlayer::release);
   player.setOnErrorListener((p,what,extra)->{p.release();return true;});
   player.setOnPreparedListener(p->{
    if(a.resumed&&!a.ws.locked&&a.dictation==null&&a.banners.card==card){
     try{p.start();return;}catch(IllegalStateException ignored){}
    }
    p.release();
   });
   player.prepareAsync();last=now;return true;
  }catch(Exception unavailable){player.release();return false;}
 }
}
