package lan.codex.mobile;
import android.app.*;
import android.content.*;
import android.os.*;
import org.json.*;
import java.util.UUID;

public final class Quick extends BroadcastReceiver {
 public void onReceive(Context c,Intent it){
  Bundle results=RemoteInput.getResultsFromIntent(it);
  if(results==null||results.getCharSequence("text")==null)return;
  String s=results.getCharSequence("text").toString().trim(),id=it.getStringExtra("id"),turn=it.getStringExtra("turn");
  if(s.isEmpty()||s.length()>12000||id==null||turn==null)return;
  SharedPreferences p=Workspace.current(c);
  if(!p.getString("pin","").equals(it.getStringExtra("pin"))||!p.getString("lock","").isEmpty()||c.getSystemService(KeyguardManager.class).isDeviceLocked())return;
  PendingResult result=goAsync();
  new Thread(()->{
   try{
    Link l=new Link(p.getString("host",""),p.getString("pin",""));l.token=p.getString("key","");
    JSONObject page=l.post("/history",Workspace.obj("id",id));
    if(!turn.equals(page.optString("turn"))||!page.optBoolean("live")||!"idle".equals(page.optString("activity"))||!"completed".equals(page.optString("status")))throw new Exception();
    l.post("/send",Workspace.obj("id",id,"turn",turn,"status","completed","text",s,"request",UUID.randomUUID().toString(),"model",p.getString("model"+id,""),"fast","1".equals(p.getString("fast"+id,"")),"effort",p.getString("effort"+id,"")));
    Watch.manager(c).cancel(id,2);
   }catch(Exception e){
    String key="queue"+id;
    try{JSONArray q=new JSONArray(p.getString(key,"[]"));q.put(s);p.edit().putString(key,q.toString()).apply();}catch(Exception ignored){}
    new Handler(Looper.getMainLooper()).post(()->android.widget.Toast.makeText(c,"未确认送达，请核对会话及草稿队列",1).show());
   }finally{result.finish();}
  },"LanQuick").start();
 }
}
