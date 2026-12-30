package lan.codex.mobile;
import android.view.*;
import android.widget.*;
import android.os.SystemClock;
import org.json.*;
import java.util.*;
import static lan.codex.mobile.Main.*;
import static lan.codex.mobile.Workspace.obj;

final class Board {
 final Main a;
 Board(Main a){this.a=a;}
 boolean expanded;
 void render(LinearLayout root,String query,boolean side){render(root,query,side,a.list);}
 void render(LinearLayout root,String query,boolean side,JSONArray data){
  root.removeAllViews();a.pad(root,side?0:14,0);
  TaskFeed feed=new TaskFeed(data,query,System.currentTimeMillis());
  Runnable redraw=()->render(root,query,side,data);
  if(a.prefs.getLong("offlineSince",0)>0)a.add(root,a.ui.center("离线 · 显示上次任务",13,a.AMBER),-1,38);
  group(root,"待处理",feed.waiting,side);
  group(root,"执行中",feed.active,side);
  if(!feed.done.isEmpty()){
   boolean collapsed=a.prefs.getBoolean("resultsCollapsed",false)&&query.isEmpty();
   String label="最近完成  "+feed.done.size()+(feed.unread>0?"  ·  "+feed.unread+" 条未读":"");
   TextView h=a.button(label,0,INK,()->{
    a.prefs.edit().putBoolean("resultsCollapsed",!collapsed).apply();expanded=false;redraw.run();
   });
   h.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);a.pad(h,8,0);h.setTextSize(14);
   h.setEnabled(query.isEmpty());
   if(query.isEmpty())a.ui.trail(h,collapsed?"down":"up",GREY,16);
   a.add(root,h,-1,46);
   if(!collapsed){
    List<JSONObject> shown=feed.results(expanded||!query.isEmpty());
    for(JSONObject t:shown)row(root,t,side,true);
    int more=feed.done.size()-shown.size();
    if(query.isEmpty()&&feed.done.size()-feed.unread>TaskFeed.LIMIT)
     a.add(root,a.button(expanded?"只看最近 5 条已读":"再看 "+more+" 条已读",0,a.BLUE,()->{expanded=!expanded;redraw.run();}),-1,46);
   }
  }
  if(root.getChildCount()==0){
   TextView empty=a.ui.center(query.isEmpty()?"暂无任务":"没有匹配的任务",14,GREY);
   empty.setCompoundDrawablesRelativeWithIntrinsicBounds(null,a.ui.icon("tasks",a.ui.hint,28),null,null);
   empty.setCompoundDrawablePadding(a.dp(10));a.add(root,empty,-1,150);
  }
  a.gap(root,side?16:76);
 }
 void group(LinearLayout root,String label,List<JSONObject> items,boolean side){
  if(items.isEmpty())return;
  TextView h=a.txt(label+"  "+items.size(),14,INK,true);h.setGravity(Gravity.CENTER_VERTICAL);a.pad(h,8,0);a.add(root,h,-1,44);
  for(JSONObject t:items)row(root,t,side,false);
 }
 void open(JSONObject t){
  if(a.ws.drawer!=null&&a.ws.drawer.isShowing())a.ws.drawer.dismiss();
  a.studio.close();a.hide();
  if(a.screen.equals("list"))a.returnY=a.scroll.getScrollY();
  if(!t.optString("id").equals(a.thread))a.ws.open(t);
  else if(a.tablet.active)a.tablet.focusEditor();else a.refresh();
 }
 void row(LinearLayout root,JSONObject t,boolean side,boolean result){
  String id=t.optString("id"),state=a.state(t);
  boolean current=id.equals(a.thread),running="running".equals(state),attention=TaskFeed.pending(t),unread=result&&t.optBoolean("unread");
  int color=attention?a.AMBER:running?GREEN:TaskFeed.failed(t)?a.ui.danger:unread?a.BLUE:GREY;
  String status=attention?a.caption(state):running?"执行中":t.has("queueIssue")?"队列暂停":!result?t.optInt("queued")>0?"排队中":"状态待确认":
   TaskFeed.failed(t)?"failed".equals(t.optString("status"))?"失败":"已中断":unread?"已完成 · 未读":"已完成";
  LinearLayout card=a.box(false);a.pad(card,side?6:8,12);card.setFocusable(true);card.setSelected(current);
  card.setBackground(a.ui.touch(current?a.ui.shade(a.BLUE):0,12));
  LinearLayout body=a.box(true);a.fill(card,body);
  String name=t.optString("title").trim();
  TextView title=a.txt(name.isEmpty()?"未命名任务":name,15,INK,unread||current);
  a.one(title);
  a.add(body,title,-1,-2);a.gap(body,5);
  if(result){
   String summary=PanelText.summary(t.optString("resultPreview"));
   if(!summary.isEmpty()){TextView line=a.txt(summary,13,GREY,false);a.one(line);a.add(body,line,-1,-2);a.gap(body,5);}
  }
  LinearLayout meta=a.box(false);a.add(body,meta,-1,-2);
  TextView badge=a.txt(status,12,color,true);a.one(badge);a.ui.lead(badge,"dot",color,8,4);
  meta.addView(badge);a.space(meta,9);
  String elapsed=result?Changes.elapsed(t.optLong("durationMs",-1),t.optLong("started"),t.optLong("finished")):"";
  TextView detail=a.txt(t.optString("project","未分组")+(elapsed.isEmpty()?"":" · "+elapsed),12,GREY,false);a.one(detail);a.fill(meta,detail);
  a.space(meta,6);
  TextView clock=a.txt(result?a.time(obj("updated",TaskFeed.end(t)/1000)):a.time(t),12,GREY,false);clock.setFontFeatureSettings("tnum");a.one(clock);meta.addView(clock);
  if(running||attention){
   long since=t.optLong("progressAt"),start=t.optLong("started");
   clock.setText(a.studio.duration(start));
   Runnable tick=new Runnable(){public void run(){
    if(!clock.isAttachedToWindow())return;
    if(clock.isShown()){
     clock.setText(a.studio.duration(start));
     if(running&&since>0&&System.currentTimeMillis()-since>=600000){
      badge.setText("10 分钟无更新");badge.setTextColor(a.AMBER);
     }
    }
    clock.postDelayed(this,clock.isShown()?1000:5000);
   }};
   clock.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
    public void onViewAttachedToWindow(View v){clock.post(tick);}
    public void onViewDetachedFromWindow(View v){clock.removeCallbacks(tick);}
   });
  }
  if((running||attention)&&t.optInt("queued")>0)body.addView(a.txt("排队 "+t.optInt("queued")+" 条",12,GREY,false));
  if(t.has("queueIssue"))body.addView(a.txt(t.optString("queueIssue"),12,a.AMBER,false));
  Runnable actions=()->{
   boolean mute=a.prefs.getBoolean("mute:"+t.optString("projectKey"),false);
   Studio.Menu menu=a.ws.section(name);
   if(t.optInt("queued")>0||t.has("queueIssue"))menu.add("queue","查看排队消息",()->{open(t);a.studio.jobs();});
   menu.add("bell",mute?"恢复项目通知":"静音此项目",()->{
    a.prefs.edit().putBoolean("mute:"+t.optString("projectKey"),!mute).apply();a.toast(mute?"已恢复提醒":"已静音此项目");
   }).add("clock","草稿历史",()->{open(t);a.handoff.menu();}).show();
  };
  card.setTooltipText("长按查看任务操作");
  a.tablet.row(card,t);card.setOnContextClickListener(v->{a.ui.from(v,actions);return true;});
  card.setOnClickListener(v->open(t));card.setOnLongClickListener(v->{a.ui.from(v,actions);return true;});
  a.add(root,card,-1,-2);
 }
 String size(long n){return android.text.format.Formatter.formatShortFileSize(a,n);}
 void machine(){
  java.util.function.BooleanSupplier target=a.studio.dialogTarget();
  long start=SystemClock.elapsedRealtime();
  a.ws.api("/machine",obj(),r->{
   if(!target.getAsBoolean())return;
   JSONArray gpu=r.optJSONArray("gpu");
   String report="服务 "+r.optString("version")+" · "+(r.optBoolean("connected")?"Codex 已接入":"Codex 不可用")
     +"\n"+a.link.route+" · "+(SystemClock.elapsedRealtime()-start)+" ms\n运行 "+r.optLong("uptime")/60+" 分钟"
     +"\n服务接收 "+size(r.optLong("rx"))+"/s · 发送 "+size(r.optLong("tx"))+"/s"
     +"\nCPU  "+(r.isNull("cpu")?"采样中":r.optInt("cpu")+"%")+"\n内存  "+size(r.optLong("total")-r.optLong("available"))+" / "+size(r.optLong("total"))
     +"\n用户目录磁盘可用  "+(r.isNull("free")?"未知":size(r.optLong("free")))
     +"\nGPU  "+(gpu==null?"采样中或不支持":gpu.optInt(0)+"% · 显存 "+gpu.optInt(1)+" / "+gpu.optInt(2)+" MiB")
     +"\n最近断线  "+a.prefs.getString("lastDisconnect","无记录");
   new Prompt(a).setTitle("电脑状态").setMessage(report).setPositiveButton("刷新",(d,i)->machine())
    .setNegativeButton("关闭",null).show();
  },()->{if(target.getAsBoolean()&&a.resumed&&!a.ws.locked)new Prompt(a).setTitle("电脑暂不可达").setMessage("最近断线  "+a.prefs.getString("lastDisconnect","无记录")).setPositiveButton("重新连接",(d,i)->{a.lastList=0;a.refresh();machine();}).show();});
 }
}
