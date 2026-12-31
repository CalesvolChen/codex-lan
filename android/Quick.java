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
   String request=UUID.randomUUID().toString();
   boolean reserved=false;
   try{
    if(turn.equals(p.getString("quickDone:"+id,"")))return;
    Link l=new Link(p.getString("host",""),p.getString("pin",""));l.token=p.getString("key","");
    JSONObject page=l.post("/history",Workspace.obj("id",id));
    if(!turn.equals(page.optString("turn"))||!page.optBoolean("live")||!"idle".equals(page.optString("activity"))||!"completed".equals(page.optString("status")))throw new Exception();
    if(p!=Workspace.current(c)||!p.getString("lock","").isEmpty())throw new Exception();
    if(!QuickRecovery.reserve(p,id,turn,s,request))return;
    reserved=true;
    JSONObject response=l.post("/send",Workspace.obj("id",id,"turn",turn,"status","completed","text",s,"request",request,"model",p.getString("model"+id,""),"fast","1".equals(p.getString("fast"+id,"")),"effort",p.getString("effort"+id,"")));
    if(!response.optString("turn").isEmpty())QuickRecovery.finish(p,id,request,true);
   }catch(Exception e){
    if(!reserved)QuickRecovery.draft(p,id,s);
    else if(e instanceof java.io.IOException&&String.valueOf(e.getMessage()).startsWith("HTTP4"))
     QuickRecovery.rejected(p,id,request,e.getMessage());
   }finally{result.finish();QuickRecovery.resume(p);}
  },"LanQuick").start();
 }
}
