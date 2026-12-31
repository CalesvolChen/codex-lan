package lan.codex.mobile;

import android.content.SharedPreferences;
import android.os.*;
import java.util.*;
import org.json.*;

// Notification replies share the per-conversation send lock with the composer.
// Background recovery uses the same durable payload and receipt gate as the composer.
final class QuickRecovery {
 private static final Handler ui=new Handler(Looper.getMainLooper());
 private static final Set<SharedPreferences> running=new HashSet<>();
 static synchronized boolean reserve(SharedPreferences p,String id,String turn,String text,String request,JSONObject body){
  if(turn.equals(p.getString("quickDone:"+id,"")))return false;
  String key="check:"+id;
  if(p.contains(key)){
   try{if(!text.equals(new JSONObject(p.getString(key,"")).optString("quick")))draft(p,id,text);}
   catch(Exception ignored){draft(p,id,text);}
   return false;
  }
  String ticket=Workspace.obj("body",body,"quick",text,"turn",turn,"request",request,"at",System.currentTimeMillis()).toString();
  if(p.edit().putString(key,ticket).commit()){
   Watch.replyStatus(p,id,turn,false);return true;
  }
  p.edit().remove(key).apply();draft(p,id,text);return false;
 }
 static synchronized void draft(SharedPreferences p,String id,String text){
  saveDraft(p,p.edit(),id,text);
 }
 private static void saveDraft(SharedPreferences p,SharedPreferences.Editor edit,String id,String text){
  String key="queue"+id;
  JSONArray q;
  try{q=new JSONArray(p.getString(key,"[]"));}catch(Exception e){return;}
  q.put(text);edit.putString(key,q.toString()).apply();
  ui.post(()->android.widget.Toast.makeText(LanRoutes.app,"快捷回复未发送，已保存到草稿队列",1).show());
 }
 static synchronized void rejected(SharedPreferences p,String id,String request,String reason){
  if(!"HTTP409".equals(reason)&&!"HTTP412".equals(reason)){
   finish(p,id,request,false);return;
  }
  try{
   String key="check:"+id;
   JSONObject t=new JSONObject(p.getString(key,""));
   if(request.equals(t.optString("request")))p.edit().putString(key,t.put("rejected",true).toString()).apply();
  }catch(Exception ignored){}
 }
 static synchronized void finish(SharedPreferences p,String id,String request,boolean delivered){
  String key="check:"+id;
  JSONObject t;
  try{t=new JSONObject(p.getString(key,""));}catch(Exception ignored){return;}
  if(!t.has("quick")||!request.equals(t.optString("request")))return;
  SharedPreferences.Editor edit=p.edit().remove(key);
  if(delivered){
   edit.putString("quickDone:"+id,t.optString("turn")).apply();
   Watch.replyStatus(p,id,t.optString("turn"),true);
  }else{
   saveDraft(p,edit,id,t.optString("quick"));
   Watch.manager(LanRoutes.app).cancel(Watch.replyTag(p,id,t.optString("turn")),2);
  }
  ui.post(()->{
   Main a=Watch.front;
   if(a!=null&&a.prefs==p&&id.equals(a.thread)){a.etag="";a.signal();}
  });
 }
 static synchronized void resume(SharedPreferences p){
  if(p==null||running.contains(p))return;
  for(String key:p.getAll().keySet()){
   if(!key.startsWith("check:"))continue;
   try{if(!eligible(new JSONObject(p.getString(key,""))))continue;}catch(Exception invalid){continue;}
   running.add(p);
   ui.postDelayed(()->new Thread(()->poll(p),"QuickReceipt").start(),1000);
   break;
  }
 }
 private static boolean eligible(JSONObject t){
  return t.has("quick")||Watch.front==null&&t.has("body")&&!t.has("resolved");
 }
 private static void poll(SharedPreferences p){
  long delay=60000;
  boolean again=false;
  try{
   if(p!=Workspace.current(LanRoutes.app))return;
   for(Map.Entry<String,?> entry:p.getAll().entrySet()){
    if(!entry.getKey().startsWith("check:"))continue;
    try{
     JSONObject t=new JSONObject((String)entry.getValue());
     if(!eligible(t))continue;
     long age=System.currentTimeMillis()-t.optLong("at");
     String request=t.getString("request");
     Link link=new Link(p.getString("host",""),p.getString("pin",""));
     link.token=p.getString("key","");
     String id=entry.getKey().substring(6);
     JSONObject r=DeliveryRetry.check((path,payload)->{
      if(path.equals("/send")||path.equals("/create"))android.util.Log.i("LanReceipt","QuickRecovery retry after unknown");
      return link.post(path,payload);
     },id,t,()->p==Workspace.current(LanRoutes.app)&&
      p.getString("lock","").isEmpty()&&entry.getValue().equals(p.getString(entry.getKey(),"")));
     ReceiptPolicy outcome=ReceiptPolicy.resolve(r.optString("state"),r.optString("turn"),age);
     if(t.optBoolean("rejected")&&"unknown".equals(r.optString("state")))outcome=ReceiptPolicy.REFUSED;
     if(outcome!=ReceiptPolicy.WAIT){
      if(t.has("quick"))finish(p,id,request,outcome==ReceiptPolicy.DELIVERED);
      else {String resolved=t.put("resolved",r).toString();ui.post(()->{
       synchronized(QuickRecovery.class){
       if(entry.getValue().equals(p.getString(entry.getKey(),"")))
        p.edit().putString(entry.getKey(),resolved).apply();
       }
       Main a=Watch.front;
       if(a!=null&&a.prefs==p)a.delivery.scan();
      });}
      continue;
     }
     delay=Math.min(delay,ReceiptPolicy.delay(age));
    }catch(Exception ignored){delay=Math.min(delay,10000);}
    again=true;
   }
  }finally{
   synchronized(QuickRecovery.class){running.remove(p);}
   if(p==Workspace.current(LanRoutes.app))ui.postDelayed(()->resume(p),again?delay:0);
  }
 }
}
