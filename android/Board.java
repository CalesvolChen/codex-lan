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
 final String[] titles={"待处理","执行中","异常","排队","已完成"};
 boolean waiting(JSONObject t){return a.priority(a.state(t))<2;}
 boolean failed(JSONObject t){return t.has("queueIssue")||"failed".equals(t.optString("status"))||"interrupted".equals(t.optString("status"));}
 boolean matches(JSONObject t,int i){
  switch(i){
   case 0:return waiting(t)||t.has("queueIssue");
   case 1:return "running".equals(a.state(t));
   case 2:return failed(t);
   case 3:return t.optInt("queued")>0;
   case 4:return "completed".equals(t.optString("status"))&&!waiting(t)&&!matches(t,1);
   default:return a.prefs.getBoolean("focus:"+t.optString("id"),false);
  }
 }
 int category(JSONObject t){
  if(matches(t,5))return 0;
  for(int i=0;i<5;i++)if(matches(t,i))return i+1;
  return 6;
 }
 TextView tool(String text,Runnable run){
  TextView v=a.button(text,0,GREY,run);v.setTextSize(13);a.pad(v,3,0);a.one(v);v.setMinimumHeight(a.dp(42));return v;
 }
 void render(LinearLayout root,String query,boolean side){
  root.removeAllViews();a.pad(root,side?0:16,0);
  String search=query.trim().toLowerCase(Locale.ROOT);
  List<JSONObject> list=new ArrayList<>();int[] counts=new int[5];
  for(int i=0;i<a.list.length();i++){
   JSONObject t=a.list.optJSONObject(i);
   if(t==null||t.optBoolean("archived")||"archive".equals(t.optString("folder")))continue;
   if(!(t.optString("title")+" "+t.optString("project")).toLowerCase(Locale.ROOT).contains(search))continue;
   for(int k=0;k<5;k++)if(matches(t,k))counts[k]+=k==3?t.optInt("queued"):1;
   if(selected<0?category(t)<6:matches(t,selected))list.add(t);
  }
  Runnable redraw=()->render(root,query,side);
  a.gap(root,10);
  LinearLayout bar=a.box(false);a.add(root,bar,-1,44);
  a.fill(bar,tool("电脑状态",this::machine));a.fill(bar,tool("传输中心",()->a.transit.show()));
  a.fill(bar,tool("通知健康",()->Watch.health(a)));
  if(!a.hasSnapshot||a.prefs.getLong("offlineSince",0)>0)a.add(root,a.ui.center("尚未同步 · 以下状态可能已过期",13,a.AMBER),-1,36);
  LinearLayout stats=a.box(false);a.add(root,stats,-1,70);
  int[] colors={a.AMBER,GREEN,a.ui.danger,a.BLUE};
  for(int i=0;i<4;i++){
   int k=i;int ink=colors[i];
   LinearLayout cell=a.box(true);cell.setGravity(Gravity.CENTER);
   cell.setBackground(a.ui.touch(selected==k?ink:a.ui.shade(ink),14));
   cell.addView(a.txt(""+counts[k],21,selected==k?WHITE:ink,true));
   cell.addView(a.txt(titles[k],12,selected==k?WHITE:ink,false));
   cell.setSelected(selected==k);cell.setOnClickListener(v->{selected=selected==k?-1:k;limit=12;redraw.run();});
   if(i>0)a.space(stats,6);
   stats.addView(cell,new LinearLayout.LayoutParams(0,-1,1));
  }
  LinearLayout opt=a.box(false);a.add(root,opt,-1,48);
  a.fill(opt,tool(selected<0?"全部任务":"显示全部",()->{selected=-1;limit=12;redraw.run();}));
  a.fill(opt,tool(selected==5?"取消筛选":"关注",()->{selected=selected==5?-1:5;redraw.run();}));
  a.fill(opt,tool(project?"按状态":"按项目",()->{project=!project;redraw.run();}));
  int[] displayed=new int[7];
  Comparator<JSONObject> order=Comparator.comparingInt(this::category);
  if(project)order=Comparator.comparing((JSONObject t)->t.optString("project")).thenComparing(order);
  list.sort(order.thenComparingLong(t->matches(t,1)?t.optLong("started"):-t.optLong("updated")));
  String prev="";boolean more=false;
  for(JSONObject t:list){
   int g=category(t);
   if(++displayed[g]>limit){more=true;continue;}
   String section=project?t.optString("project","未分组"):g==0?"重点关注":g==6?"其他":g==5?"最近完成":titles[g-1];
   if(!section.equals(prev)){prev=section;a.gap(root,5);a.add(root,a.txt(section,14,GREY,true),-1,31);}
   row(root,t,redraw,side);
  }
  if(more)a.add(root,tool("加载更多",()->{limit+=20;redraw.run();}),-1,48);
  if(list.isEmpty())a.add(root,a.ui.center("暂无匹配任务",15,GREY),-1,100);
  a.add(root,a.ui.center("长按任务可关注、查看队列或设置提醒",12,GREY),-1,42);
  a.gap(root,side?12:84);
 }
 void row(LinearLayout root,JSONObject t,Runnable redraw,boolean side){
  String id=t.optString("id"),state=a.state(t);
  LinearLayout card=a.box(true);a.pad(card,12,10);
  card.setBackground(a.ui.touch(id.equals(a.thread)?a.ui.shade(a.BLUE):side?a.ui.panel:LIGHT,14));
  LinearLayout line=a.box(false);card.addView(line);
  TextView title=a.txt(t.optString("title"),15,INK,true);a.one(title);a.fill(line,title);
  int color=waiting(t)?a.color(state):failed(t)?a.ui.danger:a.color(state);
  String label=waiting(t)?a.caption(state):t.has("queueIssue")?"已暂停":matches(t,1)?"执行中":failed(t)?"failed".equals(t.optString("status"))?"失败":"已中断":matches(t,4)?"已完成":"待同步";
  a.space(line,5);line.addView(a.txt(label,12,color,true));
  a.gap(card,5);
  String step=t.optString("step");
  String action="commandExecution".equals(step)?"执行命令":"fileChange".equals(step)?"文件变更":"webSearch".equals(step)?"搜索":"agentMessage".equals(step)?"回复":"工具与推理";
  String info=t.optString("project","未分组")+(matches(t,1)?" · "+action:"")+(t.optInt("queued")>0?" · 排队 "+t.optInt("queued"):"");
  TextView detail=a.txt(info,12,GREY,false);a.one(detail);card.addView(detail);
  if(matches(t,1)||waiting(t)){
   TextView timer=a.txt("",12,GREY,false);card.addView(timer);
   Runnable clock=new Runnable(){public void run(){
    long since=t.optLong("progressAt"),gap=System.currentTimeMillis()-since;
    boolean stale=since>0&&gap>=600000;
    timer.setText("已用 "+a.studio.duration(t.optLong("started"))+(stale?" · "+(gap/60000)+" 分钟无新记录":""));
    timer.setTextColor(stale?a.AMBER:GREY);
    if(timer.isAttachedToWindow())timer.postDelayed(this,timer.isShown()?1000:5000);
   }};
   timer.setText("已用 "+a.studio.duration(t.optLong("started")));
   timer.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
    public void onViewAttachedToWindow(View v){timer.post(clock);}
    public void onViewDetachedFromWindow(View v){timer.removeCallbacks(clock);}
   });
  }else if(!t.has("queueIssue"))card.addView(a.txt(a.time(t),12,GREY,false));
  if(t.has("queueIssue"))card.addView(a.txt(t.optString("queueIssue"),12,a.AMBER,false));
  card.setOnClickListener(v->{if(id.equals(a.thread))a.refresh();else a.ws.open(t);});
  card.setOnLongClickListener(v->{
   boolean focus=matches(t,5),mute=a.prefs.getBoolean("mute:"+t.optString("projectKey"),false);
   a.ws.menu("任务操作",new String[]{focus?"取消关注":"重点关注","查看排队消息",mute?"恢复项目通知":"静音此项目","查看本机草稿"},i->{
    if(i==0){a.prefs.edit().putBoolean("focus:"+id,!focus).apply();redraw.run();}
    if(i==1){if(!id.equals(a.thread))a.ws.open(t);a.studio.jobs();}
    if(i==2){a.prefs.edit().putBoolean("mute:"+t.optString("projectKey"),!mute).apply();a.toast(mute?"已恢复提醒":"已静音此项目");}
    if(i==3){if(!id.equals(a.thread))a.ws.open(t);a.handoff.menu();}
   });return true;
  });
  a.add(root,card,-1,-2);a.gap(root,7);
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
