package lan.codex.mobile;
import android.app.*;
import android.content.*;
import android.net.Uri;
import org.json.*;
import java.util.*;

final class PeerAlerts {
 final Watch service;final SharedPreferences p;final String pin;
 PeerAlerts(Watch service,String pin){
  this.service=service;this.pin=pin;
  SharedPreferences first=service.getSharedPreferences("private",0);
  p=pin.equals(first.getString("pin",""))?first:service.getSharedPreferences("peer-"+pin,0);
 }
 boolean valid(){
  return !service.stopped&&service.prefs==Workspace.current(service)&&p!=service.prefs&&Watch.allHosts(service,service.prefs)&&p.getBoolean(Watch.ENABLED,false)&&pin.equals(p.getString("pin",""))&&service.getSharedPreferences("computers",0).contains(pin);
 }
 void run(){
  while(valid()){
   try{
    Link l=new Link(p.getString("host",""),pin);l.token=p.getString("key","");
    l.request("/events",new JSONObject(),page->{if(!valid())return false;
     try{if(page.has("rows"))accept(page);return true;}catch(Exception e){return false;}});
   }catch(Exception e){
    if("HTTP401".equals(e.getMessage())||!valid())return;
    if(e instanceof java.io.IOException&&!String.valueOf(e.getMessage()).startsWith("HTTP"))try{
     Link retry=new Link(p.getString("host",""),pin);retry.token=p.getString("key","");Link.discover(p,retry);
    }catch(Exception ignored){}
   }
   try{Thread.sleep(10000);}catch(InterruptedException e){return;}
  }
 }
 void clear(String id){
  service.nm.cancel(pin+id,3);
  Watch.ui.post(()->{
   Main a=Watch.front;
   if(a!=null)a.banners.remove(pin+id);
  });
 }
 void accept(JSONObject page)throws Exception{
  String raw=p.getString(Watch.SNAP,null);JSONObject old=new JSONObject(raw==null?"{}":raw),next=page.optBoolean("initial")?new JSONObject():new JSONObject(old.toString());
  JSONArray rows=page.getJSONArray("rows"),gone=page.optJSONArray("removed");
  if(gone!=null)for(int i=0;i<gone.length();i++){String id=gone.getString(i);next.remove(id);clear(id);}
  for(int i=0;i<rows.length()&&valid();i++){
   JSONObject x=rows.getJSONObject(i);String id=x.getString("id"),state=Changes.state(x.optString("turn"),x.optString("status"),x.optString("activity"));
   JSONObject before=old.optJSONObject(id);String prev=before==null?"":before.optString("state");
   String kind=Changes.event(prev,state,raw==null);x.put("state",state);next.put(id,x);
   if(!state.equals(prev)||state.endsWith("|done")&&!x.optBoolean("unread",true))clear(id);
   if(p.getBoolean("mute:"+x.optString("projectKey"),false)||kind.equals("done")&&p.getBoolean("urgentOnly",false)||kind.isEmpty()||kind.equals("done")&&!x.optBoolean("unread",true))continue;
   String channelId=NoticeSound.channel(service.nm,kind);
   NotificationChannel channel=service.nm.getNotificationChannel(channelId);
   if(channel!=null&&channel.getImportance()==0||!Watch.claim(p,x,false)||!valid())continue;
   Intent it=new Intent(service,Main.class).setAction("lan.codex.mobile.NOTICE").setData(Uri.parse("codexlan://peer/"+pin+"/"+id)).putExtra("target",id).putExtra("profile",pin).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
   PendingIntent tap=PendingIntent.getActivity(service,0,it,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
   String label=Watch.labels[Arrays.asList(Watch.kinds).indexOf(kind)];
   Watch.dispatch(p,x,kind,false,it,this::valid,()->
    service.nm.notify(pin+id,3,new Notification.Builder(service,channelId).setGroup("computer-"+pin).setSmallIcon(service.getResources().getIdentifier("notice","drawable",service.getPackageName())).setContentTitle(label+" · "+ComputerPicker.name(service,pin,p.getString("host",""))).setContentText(x.optString("title")).setVisibility(Notification.VISIBILITY_SECRET).setAutoCancel(true).setContentIntent(tap).build()));
  }
  if(page.optBoolean("initial")&&valid())for(Iterator<String> it=old.keys();it.hasNext();){String id=it.next();if(!next.has(id))clear(id);}
  if(valid())p.edit().putString(Watch.SNAP,next.toString()).apply();
 }
}
