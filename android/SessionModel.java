package lan.codex.mobile;

import android.widget.TextView;
import org.json.JSONObject;
import static lan.codex.mobile.Workspace.obj;

// One foreground composer. Never replay a failed edit after reconnecting.
final class SessionModel {
 final Main a;
 final String id;
 final TextView view;
 JSONObject confirmed,desired,inFlight,lastKnown;
 ModelPanel panel;
 boolean writing,reading;
 int generation,failures;
 long retryAt;
 String status="同步模型中";
 JSONObject display(){return desired!=null?desired:inFlight!=null?inFlight:confirmed;}
 SessionModel(Main a,TextView view){
  this.a=a;this.view=view;id=a.thread;
  if(!id.startsWith("new:")){
   view.setOnLongClickListener(v->{history();return true;});
   view.post(this::poll);
  }
 }
 String label(JSONObject o){
  return ModelPanel.title(o.optString("model"))+" · "+ModelPanel.strength(o.optString("effort"))+(o.optBoolean("fast")?" · 快速":"");
 }
 void history(){
  if(!current()||a.ws.locked)return;
  a.ws.api("/selection",obj("id",id,"history",true),data->{
   if(!current())return;
   org.json.JSONArray rows=data.optJSONArray("events");
   if(rows==null){a.toast("请更新电脑端，或使用管理员设备查看");return;}
   StringBuilder text=new StringBuilder();
   java.text.DateFormat fmt=new java.text.SimpleDateFormat("MM-dd HH:mm:ss",java.util.Locale.getDefault());
   for(int i=0;i<rows.length();i++){
    JSONObject e=rows.optJSONObject(i);
    if(e==null||e.optJSONObject("before")==null||e.optJSONObject("after")==null)continue;
    if(text.length()>0)text.append("\n\n");
    text.append(fmt.format(new java.util.Date(e.optLong("at")))).append("  ").append(e.optString("source"))
      .append("\n").append(label(e.optJSONObject("before"))).append("\n→ ").append(label(e.optJSONObject("after")));
   }
   new Prompt(a).setTitle("模型变更记录").setMessage(text.length()==0?"还没有观察到变更":text.toString()).setPositiveButton("关闭",null).show();
  });
 }
 boolean current(){return a.studio.model==view&&id.equals(a.thread)&&!a.isDestroyed();}
 void poll(){
  if(!current())return;
  view.postDelayed(this::poll,1500);
  if(android.os.SystemClock.elapsedRealtime()<retryAt||!a.resumed||a.ws.locked||reading||writing||desired!=null||a.link==null)return;
  int ticket=generation;
  Link link=a.link;
  reading=true;
  a.reads.execute(()->{
   JSONObject result=null;
   String error="";
   try{result=link.post("/selection",obj("id",id));}catch(Exception e){error=String.valueOf(e.getMessage());}
   boolean unsupported=error.equals("HTTP400")||error.equals("HTTP404")||error.equals("HTTP412");
   JSONObject snapshot=result;
   a.h.post(()->{
    reading=false;
    if(current()&&a.resumed&&!a.ws.locked&&ticket==generation&&link==a.link){
     status=unsupported?"请核对电脑端版本":"模型未同步";
     apply(snapshot);
    }
   });
  });
 }
 void apply(JSONObject data){
  confirmed=data;
  if(data==null){
   if(lastKnown!=null)status="未同步 · 上次 "+label(lastKnown);
   failures=Math.min(5,failures+1);
   retryAt=android.os.SystemClock.elapsedRealtime()+(1500L<<failures);
   if(panel!=null&&panel.panel.isShowing())panel.panel.dismiss();
  }else{lastKnown=data;failures=0;retryAt=0;}
  a.studio.updateModel(data);
  if(panel!=null&&!panel.panel.isShowing())panel=null;
  if(data!=null&&panel!=null)panel.receive(data);
 }
 void select(String model,String effort,boolean fast){
  if(a.mobile.readonly){a.toast("只读模式");return;}
  if(!current()||confirmed==null){a.toast("请等待电脑端同步模型");return;}
  generation++;
  desired=obj("model",model,"effort",effort,"fast",fast);
  a.studio.updateModel(desired);
  flush();
 }
 void flush(){
  if(writing||desired==null)return;
  writing=true;
  JSONObject next=inFlight=desired;desired=null;
  JSONObject body=obj("id",id,"base",confirmed,"model",next.optString("model"),
    "effort",next.optString("effort"),"fast",next.optBoolean("fast"));
  a.ws.api("/selection",body,data->{
   writing=false;inFlight=null;
   if(!current())return;
   if(data.optBoolean("conflict")){
    desired=null;a.toast("其他端已更改模型，已刷新");
   }
   confirmed=data;
   if(desired==null)apply(data);else flush();
  },()->{
   writing=false;inFlight=desired=null;status="模型未同步";
   if(current())apply(null);
  });
 }
}
