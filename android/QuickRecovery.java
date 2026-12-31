package lan.codex.mobile;

import android.content.SharedPreferences;
import android.os.*;
import java.util.*;
import org.json.*;

// Notification replies share the per-conversation send lock with the composer.
// Recovery has no send path. It may run without an Activity.
final class QuickRecovery {
 private static final Handler ui=new Handler(Looper.getMainLooper());
 private static final Set<SharedPreferences> running=new HashSet<>();
 static synchronized boolean reserve(SharedPreferences p,String id,String turn,String text,String request){
  if(turn.equals(p.getString("quickDone:"+id,"")))return false;
  String key="check:"+id;
  if(p.contains(key)){
   try{if(!text.equals(new JSONObject(p.getString(key,"")).optString("quick")))draft(p,id,text);}
   catch(Exception ignored){draft(p,id,text);}
   return false;
  }
  String ticket=Workspace.obj("quick",text,"turn",turn,"request",request,"at",System.currentTimeMillis()).toString();
  if(p.edit().putString(key,ticket).commit())return true;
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
   Watch.manager(LanRoutes.app).cancel(id,2);
  }else saveDraft(p,edit,id,t.optString("quick"));
  ui.post(()->{
   Main a=Watch.front;
   if(a!=null&&a.prefs==p&&id.equals(a.thread)){a.etag="";a.signal();}
  });
 }
 static synchronized void resume(SharedPreferences p){
  if(p==null||running.contains(p))return;
  for(String key:p.getAll().keySet()){
   if(!key.startsWith("check:")||!p.getString(key,"").contains("\"quick\":"))continue;
   running.add(p);
   ui.postDelayed(()->new Thread(()->poll(p),"QuickReceipt").start(),1000);
   break;
  }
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
     if(!t.has("quick"))continue;
     long age=System.currentTimeMillis()-t.optLong("at");
     String request=t.getString("request");
     Link link=new Link(p.getString("host",""),p.getString("pin",""));
     link.token=p.getString("key","");
     JSONObject r=link.post("/delivery",Workspace.obj("request",request));
     ReceiptPolicy outcome=ReceiptPolicy.resolve(r.optString("state"),r.optString("turn"),age);
     if(t.optBoolean("rejected")&&"unknown".equals(r.optString("state")))outcome=ReceiptPolicy.REFUSED;
     if(outcome!=ReceiptPolicy.WAIT){
      finish(p,entry.getKey().substring(6),request,outcome==ReceiptPolicy.DELIVERED);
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
