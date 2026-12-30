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
 PopupAnchor touch;
 Continuity(Main owner){
  a=owner;id=a.thread;
  bar=a.box(false);bar.setGravity(Gravity.CENTER_VERTICAL);
  bar.setBackground(a.bg(a.ui.soft,16));
  label=a.button("",0,a.BLUE,()->{
   PopupAnchor anchor=touch;touch=null;
   if(anchor==null)preview();else a.ui.withOrigin(anchor,this::preview);
  });
  label.setTextSize(13);label.setMinimumHeight(a.dp(42));
  label.setOnTouchListener((v,e)->{
   if(e.getActionMasked()==MotionEvent.ACTION_UP)
    touch=new PopupAnchor(a,v,Math.round(e.getX()),Math.round(e.getY()));
   else touch=null;
   return false;
  });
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
 void meter(LinearLayout card,String name,String value,float fraction,int color){
  LinearLayout row=a.box(false);row.setGravity(Gravity.CENTER_VERTICAL);
  a.add(row,a.txt(name,13,a.GREY,false),66,-2);
  FrameLayout track=new FrameLayout(a);track.setBackground(a.bg(a.ui.mix(a.INK,a.ui.panel,.88f),4));
  View fill=new View(a);fill.setBackground(a.bg(color,4));track.addView(fill,-1,-1);
  fill.setPivotX(0);fill.setScaleX(Math.min(1f,Math.max(0f,fraction)));
  row.addView(track,new LinearLayout.LayoutParams(0,a.dp(8),1));
  TextView number=a.txt(value,16,color,true);
  number.setGravity(Gravity.END);number.setMinWidth(a.dp(68));row.addView(number);a.add(card,row,-1,33);
 }
 LinearLayout metric(LinearLayout body,String title,String change,boolean lower){
  LinearLayout card=a.box(true);card.setBackground(a.bg(a.ui.soft,16));a.pad(card,13,12);
  LinearLayout header=a.box(false);header.setGravity(Gravity.CENTER_VERTICAL);
  a.fill(header,a.txt(title,15,a.INK,true));
  header.addView(a.txt(change,16,lower?a.GREEN:a.GREY,true));
  card.addView(header);body.addView(card);return card;
 }
 LinearLayout previewBody(JSONObject d){
  LinearLayout body=a.box(true);a.pad(body,4,0);
  long used=d.optLong("used"),window=d.optLong("window"),fresh=d.optLong("fresh");
  if(used>0&&window>0&&fresh>0){
   long drop=Math.round(100.0*(used-fresh)/used);
   LinearLayout card=metric(body,"上下文占用",change(drop),drop>0);
   a.gap(card,6);
   meter(card,"当前",Math.round(100.0*used/window)+"%",(float)used/window,a.BLUE);
   meter(card,"预计交接后",Math.round(100.0*fresh/window)+"%",(float)fresh/window,a.GREEN);
  }else metric(body,"上下文占用","暂无对比",false);
  a.gap(body,10);
  if(d.has("saving")){
   int saving=d.optInt("saving");
   LinearLayout card=metric(body,"预计额度消耗",change(saving),saving>0);
   a.gap(card,6);
   // Normalize both rows to the same workload, never the account balance.
   double ratio=1-saving/100.0,scale=Math.max(1,ratio);
   meter(card,"当前","1.00 倍",(float)(1/scale),a.BLUE);
   meter(card,"交接后",String.format(java.util.Locale.US,"%.2f 倍",ratio),(float)(ratio/scale),saving<0?a.AMBER:a.GREEN);
  }else metric(body,"预计额度消耗","暂无对比",false);
  return body;
 }
 String change(long percent){
  return percent==0?"基本持平":(percent>0?"减少 ":"增加 ")+Math.abs(percent)+"%";
 }
 void preview(){
  if(!idle()){a.toast("请在会话已连接且空闲时交接");return;}
  String turn=a.turn;
  a.ws.api("/continuity",obj("id",id,"preview",true),d->{
   if(!idle()||!turn.equals(a.turn))return;
   new Prompt(a).setTitle("轻量交接").setView(previewBody(d))
    .setPositiveButton("交接并新建",(dialog,i)->open(turn,HandoffText.plain(d.optString("draft"))))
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
