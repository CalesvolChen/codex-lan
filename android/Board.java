package lan.codex.mobile;
import android.view.*;
import android.widget.*;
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
  TaskFeed feed=new TaskFeed(data,query,System.currentTimeMillis(),id->DraftFiles.marked(a,id));
  Runnable redraw=()->render(root,query,side,data);
  if(a.prefs.getLong("offlineSince",0)>0)a.add(root,a.ui.center("离线 · 显示上次任务",13,a.AMBER),-1,38);
  group(root,"待处理",feed.waiting,side);
  if(!feed.drafts.isEmpty()){
   if(section(root,"草稿  "+feed.drafts.size(),"draftsCollapsed",query,redraw)){
    for(JSONObject t:feed.drafts)draftRow(root,t,side);
   }
  }
  group(root,"执行中",feed.active,side);
  if(!feed.done.isEmpty()){
   String label="最近完成  "+feed.done.size()+(feed.unread>0?"  ·  "+feed.unread+" 条未读":"");
   if(section(root,label,"resultsCollapsed",query,()->{expanded=false;redraw.run();})){
    List<JSONObject> shown=feed.results(expanded||!query.isEmpty());
    for(JSONObject t:shown)row(root,t,side);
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
 boolean section(LinearLayout root,String label,String key,String query,Runnable redraw){
  boolean collapsed=query.isEmpty()&&a.prefs.getBoolean(key,false);
  TextView h=a.button(label,0,INK,()->{
   a.prefs.edit().putBoolean(key,!collapsed).apply();redraw.run();
  });
  h.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);a.pad(h,8,0);h.setTextSize(14);
  h.setEnabled(query.isEmpty());
  if(query.isEmpty())a.ui.trail(h,collapsed?"down":"up",GREY,16);
  a.add(root,h,-1,46);
  return !collapsed;
 }
 void draftRow(LinearLayout root,JSONObject t,boolean side){
  LinearLayout card=a.box(false);a.pad(card,side?6:8,9);
  card.setSelected(t.optString("id").equals(a.thread));
  card.setBackground(a.ui.touch(card.isSelected()?a.ui.shade(a.BLUE):0,12));
  Library.markers(a,card,t,true);
  LinearLayout body=a.box(true);a.fill(card,body);
  TextView title=a.txt(t.optString("title","未命名会话"),15,INK,card.isSelected());
  a.one(title);body.addView(title);
  TextView project=a.txt(t.optString("project","未分组"),12,GREY,false);
  a.one(project);body.addView(project);
  a.tablet.row(card,t);
  Ui.click(card,v->open(t,false));
  if(side&&a.tablet.landscape())a.deck.drag.bind(card,t,t.optBoolean("viewOnly")?null:()->a.ui.from(card,()->a.ws.longPress(t)));
  else if(!t.optBoolean("viewOnly"))card.setOnLongClickListener(v->{a.ui.from(v,()->a.ws.longPress(t));return true;});
  a.add(root,card,-1,-2);
 }
 void group(LinearLayout root,String label,List<JSONObject> items,boolean side){
  if(items.isEmpty())return;
  TextView h=a.txt(label+"  "+items.size(),14,INK,true);h.setGravity(Gravity.CENTER_VERTICAL);a.pad(h,8,0);a.add(root,h,-1,44);
  for(JSONObject t:items)row(root,t,side);
 }
 void open(JSONObject t){open(t,true);}
 void open(JSONObject t,boolean jumpToResult){
  if(a.ws.drawer!=null&&a.ws.drawer.isShowing())a.ws.drawer.dismiss();
  a.studio.close();a.hide();
  if(a.screen.equals("list"))a.returnY=a.scroll.getScrollY();
  if(!t.optString("id").equals(a.thread))a.ws.open(t);
  else if(a.tablet.active)a.tablet.focusEditor();else a.refresh();
  if(jumpToResult&&TaskScope.completed(t)&&a.timeline!=null&&t.optString("id").equals(a.thread)){
   a.ws.target=-1;a.ws.offset=0;a.timeline.explicitJump=true;
   a.timeline.reading.fraction=0;a.bottom();
  }
 }
 TextView content(LinearLayout card,JSONObject t,boolean side,boolean recent){
  String state=a.state(t);
  boolean result=TaskFeed.result(t),current=card.isSelected(),running="running".equals(state),attention=TaskFeed.pending(t),unread=result&&TaskScope.unread(t);
  int color=attention?a.AMBER:running?GREEN:TaskFeed.failed(t)?a.ui.danger:unread?a.BLUE:GREY;
  String status=attention?a.caption(state):running?"执行中":t.has("queueIssue")?"队列暂停":!result?t.optInt("queued")>0?"排队中":"状态待确认":
   TaskFeed.failed(t)?"failed".equals(t.optString("status"))?"失败":"已中断":unread?"已完成 · 未读":"已完成";
  a.pad(card,side?6:8,12);card.setFocusable(true);
  card.setBackground(a.ui.touch(current?a.ui.shade(a.BLUE):0,12));
  LinearLayout body=a.box(true);a.fill(card,body);
  String name=t.optString("title").trim();
  TextView title=a.txt(name.isEmpty()?"未命名任务":name,15,INK,unread||current);
  a.one(title);
  LinearLayout heading=a.box(false);a.add(body,heading,-1,-2);
  if(recent)Library.markers(a,heading,t,false);else Library.draftMarker(a,heading,t);
  a.fill(heading,title);a.gap(body,5);
  if(result){
   String summary=PanelText.summary(t.optString("resultPreview"));
   if(!summary.isEmpty()&&!summary.equals(name)){TextView line=a.txt(summary,13,GREY,false);a.one(line);a.add(body,line,-1,-2);a.gap(body,5);}
  }
  LinearLayout meta=a.box(false);a.add(body,meta,-1,-2);
  TextView badge=a.txt(status,12,color,true);a.one(badge);a.ui.lead(badge,"dot",color,8,4);
  meta.addView(badge);a.space(meta,9);
  String elapsed=result?Changes.elapsed(t.optLong("durationMs",-1),t.optLong("started"),t.optLong("finished")):"";
  String project=t.optString("project").trim();
  if(project.isEmpty())project="none".equals(t.optString("projectKey","none"))?"常规会话":"未命名项目";
  TextView detail=a.txt(project+(elapsed.isEmpty()?"":" · "+elapsed),12,GREY,false);a.one(detail);a.fill(meta,detail);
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
  if(recent&&t.has("creator")){
   TextView source=a.txt(Creators.caption(t),12,GREY,false);a.one(source);body.addView(source);
  }
  if(recent&&!side&&!t.optString("legacyFolder").isEmpty())body.addView(a.txt("仅 LAN 隐藏",12,GREY,false));
  if((running||attention)&&t.optInt("queued")>0)body.addView(a.txt("排队 "+t.optInt("queued")+" 条",12,GREY,false));
  if(t.has("takeover"))body.addView(a.txt("权限调整前由 "+t.optString("takeover")+" 发起",12,a.AMBER,false));
  if(t.optBoolean("held"))a.add(body,a.button("处理待接管消息",0,a.BLUE,()->{open(t);a.studio.jobs();}),-1,44);
  else if(t.has("queueIssue"))body.addView(a.txt(t.optString("queueIssue"),12,a.AMBER,false));
  return title;
 }
 void row(LinearLayout root,JSONObject t,boolean side){
  LinearLayout card=a.box(false);card.setSelected(t.optString("id").equals(a.thread));
  content(card,t,side,false);
  Runnable actions=()->{
   boolean mute=a.prefs.getBoolean("mute:"+t.optString("projectKey"),false);
   Studio.Menu menu=a.ws.section(t.optString("title").trim());
   if(t.optInt("queued")>0||t.has("queueIssue"))menu.add("queue","查看排队消息",()->{open(t);a.studio.jobs();});
   menu.add("bell",mute?"恢复项目通知":"静音此项目",()->{
    a.prefs.edit().putBoolean("mute:"+t.optString("projectKey"),!mute).apply();a.toast(mute?"已恢复提醒":"已静音此项目");
   }).add("clock","草稿历史",()->{open(t);a.handoff.menu();}).show();
  };
  card.setTooltipText("长按查看任务操作");
  a.tablet.row(card,t);card.setOnContextClickListener(v->{a.ui.from(v,actions);return true;});
  Ui.click(card,v->open(t));
  if(side&&a.tablet.landscape())a.deck.drag.bind(card,t,()->a.ui.from(card,actions));
  else card.setOnLongClickListener(v->{a.ui.from(v,actions);return true;});
  a.add(root,card,-1,-2);
 }
}
