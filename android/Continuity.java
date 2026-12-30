package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import static lan.codex.mobile.Workspace.obj;

final class Continuity {
 final Main a;
 final String id;
 final LinearLayout bar;
 final TextView label;
 String checked="";
 int level;
 Continuity(Main owner){
  a=owner;id=a.thread;
  bar=a.box(false);bar.setGravity(Gravity.CENTER_VERTICAL);
  bar.setBackground(a.bg(a.ui.soft,16));
  label=a.button("",0,a.BLUE,this::preview);label.setTextSize(13);
  label.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);a.pad(label,12,4);
  a.fill(bar,label);
  a.add(bar,a.ui.action("clear","暂不提醒",16,a.GREY,this::dismiss),42,42);
  bar.setVisibility(View.GONE);a.root.addView(bar,a.ui.inset(-2,12,2));
 }
 void dismiss(){
  a.prefs.edit().putInt("longChat:"+id,level).apply();bar.setVisibility(View.GONE);
 }
 boolean current(){return a.mobile.continuity==this&&id.equals(a.thread)&&!a.ws.locked;}
 boolean idle(){
  return current()&&a.liveKnown&&"idle".equals(a.activity)&&!a.sending&&!a.mobile.readonly
   &&a.studio.last!=null&&!a.studio.last.optBoolean("archived")&&!a.studio.last.optBoolean("inherited");
 }
 void update(){
  if(!idle()){checked="";bar.setVisibility(View.GONE);return;}
  if(checked.equals(a.turn))return;
  String turn=checked=a.turn;
  Link link=a.link;
  a.io.execute(()->{
   try{
    JSONObject data=link.post("/continuity",obj("id",id));
    a.h.post(()->{if(idle()&&turn.equals(a.turn))render(data);});
   }catch(Exception ignored){} // Older bridges have no automatic reminder.
  });
 }
 void render(JSONObject data){
  int n=data.optInt("turns"),c=data.optInt("compactions");
  level=Math.max(c>=5?3:c>=3?2:c>=2?1:0,n>=80?3:n>=50?2:n>=30?1:0);
  if(level<=a.prefs.getInt("longChat:"+id,0)){bar.setVisibility(View.GONE);return;}
  label.setText(n+" 轮"+(c>0?" · 已压缩 "+c+" 次":"")+(level==1?"   查看交接 ›":"   建议轻量交接 ›"));
  label.setTextColor(level==1?a.GREY:a.BLUE);bar.setVisibility(View.VISIBLE);
 }
 String describe(JSONObject d){
  String s=d.optInt("turns")+" 轮"+(d.has("compactions")?"  ·  已压缩 "+d.optInt("compactions")+" 次":"");
  long used=d.optLong("used"),window=d.optLong("window"),fresh=d.optLong("fresh");
  if(used>0&&window>0){
   s+="\n上下文占用 "+Math.round(100.0*used/window)+"%";
   if(fresh>0){
    s+="  →  预计 "+Math.round(100.0*fresh/window)+"%";
    if(used>fresh)s+="\n预计释放 "+(used-fresh)+" tokens（"+Math.round(100.0*(used-fresh)/used)+"%）";
   }
  }
  if(d.has("saving")){
   int value=d.optInt("saving");
   s+="\n"+(value>0?"预计后续额度消耗减少约 "+value+"%":"短期内可能不省额度");
   s+="\n按最近 "+d.optInt("requests")+" 次模型请求、标准积分费率和约千 token 摘要估算。未计重新读文件，不代表账号剩余额度。";
  }else s+="\n数据不足，暂无法估算额度节省。";
  return s+"\n\n请核对近期摘录，补充决定和下一步。原会话保留，草稿不会自动发送。";
 }
 void preview(){
  if(!idle()){a.toast("请在会话已连接且空闲时交接");return;}
  String turn=a.turn;
  a.ws.api("/continuity",obj("id",id,"preview",true),d->{
   if(!idle()||!turn.equals(a.turn))return;
   EditText edit=a.input("交接内容");edit.setSingleLine(false);edit.setMaxLines(6);
   edit.setText(d.optString("draft"));edit.setSelection(edit.length());
   new Prompt(a).setTitle("轻量交接").setMessage(describe(d)).setView(edit)
    .setPositiveButton("带入新会话草稿",(dialog,i)->open(turn,edit.getText().toString().trim()))
    .setNegativeButton("继续当前会话",null).show();
  });
 }
 void open(String turn,String text){
  if(!idle()||!a.turn.equals(turn)||text.isEmpty()){a.toast("请核对会话状态和交接内容");return;}
  if(!a.composer.files.isEmpty()||a.dictation!=null||a.composer.queueing){a.toast("请先处理附件、听写或队列操作");return;}
  JSONObject row=a.ws.row(id);
  String key=row.optString("projectKey",a.conversationProject);
  if(key.isEmpty()||key.equals("null")){a.toast("项目位置未知，请从会话列表重新打开");return;}
  if(key.equals("none"))key="";
  if(!a.ws.get("draftnew:"+key).isEmpty()){a.toast("该项目已有新会话草稿，请先处理");return;}
  Composer.destination(a,key,row.optString("project",a.projectName));
  if(a.thread.equals("new:"+key)&&a.editor.length()==0){
   a.editor.setText(text);a.editor.setSelection(text.length());a.save();
  }
 }
}
