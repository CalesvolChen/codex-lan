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
 int selected=-1,limit=12;
 boolean project;
 final String[] titles={"待处理","执行中","异常","排队","已完成","已关注","未读"};
 boolean waiting(JSONObject t){return a.priority(a.state(t))<2;}
 boolean failed(JSONObject t){return t.has("queueIssue")||"failed".equals(t.optString("status"))||"interrupted".equals(t.optString("status"));}
 boolean matches(JSONObject t,int i){
  switch(i){
   case 0:return waiting(t);
   case 1:return "running".equals(a.state(t));
   case 2:return failed(t);
   case 3:return t.optInt("queued")>0;
   case 4:return TaskScope.completed(t);
   case 6:return t.optBoolean("unread");
   default:return a.prefs.getBoolean("focus:"+t.optString("id"),false);
  }
 }
 int category(JSONObject t){
  for(int i=0;i<5;i++)if(matches(t,i))return i+1;
  return 6;
 }
 void options(){
  a.hide();
  String[] items={"筛选任务  ·  "+(selected<0?"默认":titles[selected]),project?"取消项目分组":"按项目分组","电脑状态","传输中心","通知健康"};
  a.studio.menu("任务选项","tasks folder |monitor share bell",items,i->{
   switch(i){
    case 0:
     String[] filters=new String[titles.length+1];
     filters[0]="默认\n待处理、执行中和已完成未读";
     System.arraycopy(titles,0,filters,1,titles.length);
     a.ws.menu("筛选任务",filters,k->{selected=k-1;reload();});break;
    case 1:project=!project;reload();break;
    case 2:machine();break;
    case 3:a.transit.show();break;
    case 4:Watch.health(a);break;
   }
  });
 }
 void reload(){
  limit=12;
  if(a.sidebar!=null&&"tasks".equals(a.sidebar.view)){
   a.sidebar.sig="";a.sidebar.update();a.sidebar.sc.scrollTo(0,0);
  }else if(a.library.pager!=null){
   a.library.render();a.library.pager.lists[2].scrollTo(0,0);
  }
 }
 void render(LinearLayout root,String query,boolean side){
  root.removeAllViews();a.pad(root,side?0:14,0);
  String search=query.trim().toLowerCase(Locale.ROOT);
  List<JSONObject> list=new ArrayList<>();
  for(int i=0;i<a.list.length();i++){
   JSONObject t=a.list.optJSONObject(i);
   if(t==null||TaskScope.archived(t))continue;
   if(selected<0?!TaskScope.visible(t):!matches(t,selected))continue;
   if((t.optString("title")+" "+t.optString("project")).toLowerCase(Locale.ROOT).contains(search))list.add(t);
  }
  Runnable redraw=()->render(root,query,side);
  a.gap(root,side?0:6);
  if(!a.hasSnapshot||a.prefs.getLong("offlineSince",0)>0)a.add(root,a.ui.center("尚未同步 · 以下状态可能已过期",13,a.AMBER),-1,38);
  if(selected>=0||project){
   String title=(selected<0?"":titles[selected])+(selected>=0&&project?" · ":"")+(project?"按项目":"");
   TextView clear=a.button(title+"   ×",0,a.BLUE,()->{selected=-1;project=false;reload();});
   clear.setTextSize(13);clear.setContentDescription("清除筛选");clear.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);a.pad(clear,8,0);
   a.add(root,clear,-2,44);
  }
  if(selected==6&&!list.isEmpty())markRead(root,list);
  Comparator<JSONObject> order=Comparator.comparingInt(this::category)
   .thenComparingInt(t->matches(t,5)?0:1).thenComparingLong(t->matches(t,1)?t.optLong("started"):-t.optLong("updated"));
  if(project)order=Comparator.comparing((JSONObject t)->t.optString("project")).thenComparing(order);
  list.sort(order);
  String last=null;
  for(int i=0;i<list.size()&&(selected<0||i<limit);i++){
   JSONObject t=list.get(i);
   String name=t.optString("project","未分组");
   if(project&&!name.equals(last)){
    TextView title=a.txt(name,13,GREY,true);a.one(title);a.pad(title,6,9);a.add(root,title,-1,-2);last=name;
   }
   row(root,t,redraw,side);
  }
  if(selected>=0&&list.size()>limit)a.add(root,a.button("加载更多",0,a.BLUE,()->{limit+=20;redraw.run();}),-1,48);
  if(list.isEmpty()&&a.hasSnapshot){
   a.gap(root,54);
   String msg=!search.isEmpty()?"没有匹配的任务":selected<0?"暂无待处理、执行中或未读任务":"暂无"+titles[selected]+"任务";
   a.add(root,a.ui.center(msg,14,GREY),-1,48);
  }
  a.gap(root,side?16:76); // Keep the last task above the home compose button.
 }
 void markRead(LinearLayout root,List<JSONObject> unread){
  TextView action=a.button(unread.size()>1000?"标记前 1000 条已读":"全部标为已读",0,a.BLUE,()->{
   JSONArray batch=new JSONArray();
   for(JSONObject t:unread){
    if(batch.length()==1000)break;
    batch.put(obj("id",t.optString("id"),"value",t.optString("turn")+"|"+t.optString("status")));
   }
   a.ws.api("/seen",obj("rows",batch),r->{a.toast("已标记 "+r.optInt("count")+" 条");a.signal();});
  });
  action.setTextSize(13);a.add(root,action,-1,44);
 }
 void open(JSONObject t){
  a.studio.close();a.hide();
  if(a.screen.equals("list"))a.returnY=a.scroll.getScrollY();
  if(!t.optString("id").equals(a.thread))a.ws.open(t);
  else if(a.tablet.active)a.tablet.focusEditor();else a.refresh();
 }
 void row(LinearLayout root,JSONObject t,Runnable redraw,boolean side){
  String id=t.optString("id"),state=a.state(t);
  boolean current=id.equals(a.thread),running=matches(t,1),attention=waiting(t),unread=TaskScope.completed(t)&&t.optBoolean("unread");
  int color=attention?a.AMBER:running?GREEN:unread?a.BLUE:failed(t)?a.ui.danger:GREY;
  String status=attention?a.caption(state):running?"执行中":unread?"已完成 · 未读":t.has("queueIssue")?"队列暂停":failed(t)?"failed".equals(t.optString("status"))?"失败":"已中断":matches(t,4)?"已完成":"排队中";
  LinearLayout card=a.box(false);a.pad(card,side?6:8,12);card.setFocusable(true);card.setSelected(current);
  card.setBackground(a.ui.touch(current?a.ui.shade(a.BLUE):0,12));
  LinearLayout body=a.box(true);a.fill(card,body);
  String name=t.optString("title").trim();
  TextView title=a.txt(name.isEmpty()?"未命名任务":name,15,INK,unread||current);
  a.one(title);
  if(matches(t,5))a.ui.trail(title,"pin",a.BLUE,14);
  a.add(body,title,-1,-2);a.gap(body,5);
  LinearLayout meta=a.box(false);a.add(body,meta,-1,-2);
  TextView badge=a.txt(status,12,color,true);a.one(badge);a.ui.lead(badge,"dot",color,8,4);
  meta.addView(badge);a.space(meta,9);
  TextView detail=a.txt(project?"":t.optString("project","未分组"),12,GREY,false);a.one(detail);a.fill(meta,detail);
  a.space(meta,6);
  TextView clock=a.txt(a.time(t),12,GREY,false);clock.setFontFeatureSettings("tnum");a.one(clock);meta.addView(clock);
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
  if(selected>=0&&t.optInt("queued")>0)body.addView(a.txt("排队 "+t.optInt("queued")+" 条",12,GREY,false));
  if(selected>=0&&t.has("queueIssue"))body.addView(a.txt(t.optString("queueIssue"),12,a.AMBER,false));
  Runnable actions=()->{
   boolean focus=matches(t,5),mute=a.prefs.getBoolean("mute:"+t.optString("projectKey"),false);
   a.ws.menu(name,new String[]{focus?"取消关注":"重点关注","查看排队消息",mute?"恢复项目通知":"静音此项目","草稿接续"},i->{
    if(i==0){a.prefs.edit().putBoolean("focus:"+id,!focus).apply();redraw.run();}
    if(i==1){open(t);a.studio.jobs();}
    if(i==2){a.prefs.edit().putBoolean("mute:"+t.optString("projectKey"),!mute).apply();a.toast(mute?"已恢复提醒":"已静音此项目");}
    if(i==3){open(t);a.handoff.menu();}
   });
  };
  card.setTooltipText("长按查看任务操作");
  a.tablet.row(card,t);card.setOnContextClickListener(v->{a.ui.from(v,actions);return true;});
  card.setOnClickListener(v->open(t));card.setOnLongClickListener(v->{a.ui.from(v,actions);return true;});
  a.add(root,card,-1,-2);
 }
 String size(long n){return android.text.format.Formatter.formatShortFileSize(a,n);}
 void machine(){
  long start=SystemClock.elapsedRealtime();
  a.ws.api("/machine",obj(),r->{
   JSONArray gpu=r.optJSONArray("gpu");
   String report="服务 "+r.optString("version")+" · "+(r.optBoolean("connected")?"Codex 已接入":"Codex 不可用")
     +"\n"+a.link.route+" · "+(SystemClock.elapsedRealtime()-start)+" ms\n运行 "+r.optLong("uptime")/60+" 分钟"
     +"\n服务接收 "+size(r.optLong("rx"))+"/s · 发送 "+size(r.optLong("tx"))+"/s"
     +"\nCPU  "+(r.isNull("cpu")?"采样中":r.optInt("cpu")+"%")+"\n内存  "+size(r.optLong("total")-r.optLong("available"))+" / "+size(r.optLong("total"))
     +"\n用户目录磁盘可用  "+(r.isNull("free")?"未知":size(r.optLong("free")))
     +"\nGPU  "+(gpu==null?"采样中或不支持":gpu.optInt(0)+"% · 显存 "+gpu.optInt(1)+" / "+gpu.optInt(2)+" MiB")
     +"\n最近断线  "+a.prefs.getString("lastDisconnect","无记录");
   new Prompt(a).setTitle("电脑状态").setMessage(report).setPositiveButton("刷新",(d,i)->machine())
    .setNeutralButton("连接诊断",(d,i)->a.ws.info()).setNegativeButton("关闭",null).show();
  },()->{if(a.resumed&&!a.ws.locked)new Prompt(a).setTitle("电脑暂不可达").setMessage("最近断线  "+a.prefs.getString("lastDisconnect","无记录")).setPositiveButton("重新连接",(d,i)->{a.lastList=0;a.refresh();machine();}).show();});
 }
}
