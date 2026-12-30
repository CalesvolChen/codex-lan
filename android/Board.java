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
   case 0:return waiting(t)||t.has("queueIssue");
   case 1:return "running".equals(a.state(t));
   case 2:return failed(t);
   case 3:return t.optInt("queued")>0;
   case 4:return "completed".equals(t.optString("status"))&&!waiting(t)&&!matches(t,1);
   case 6:return t.optBoolean("unread");
   default:return a.prefs.getBoolean("focus:"+t.optString("id"),false);
  }
 }
 int category(JSONObject t){
  if(matches(t,5))return 0;
  for(int i=0;i<5;i++)if(matches(t,i))return i+1;
  return 6;
 }
 TextView label(String name,int size,int color){
  TextView v=a.txt(name,size,color,true);a.one(v);v.setGravity(Gravity.CENTER);return v;
 }
 void tools(){
  a.studio.menu("任务工具","monitor share bell",new String[]{"电脑状态","传输中心","通知健康"},i->{
   if(i==0)machine();else if(i==1)a.transit.show();else Watch.health(a);
  });
 }
 void choose(int index,Runnable redraw){
  selected=index;limit=12;redraw.run();
 }
 void overview(LinearLayout root,int[] counts,Runnable redraw,boolean side){
  LinearLayout strip=a.box(false);a.pad(strip,4,4);
  strip.setBackground(a.bg(side?a.ui.panel:LIGHT,18));
  int[] colors={a.AMBER,GREEN,a.ui.danger,a.BLUE};
  for(int i=0;i<4;i++){
   int k=i;boolean on=selected==i;
   int color=colors[i];
   LinearLayout cell=a.box(true);cell.setGravity(Gravity.CENTER);
   cell.setSelected(on);cell.setFocusable(true);
   cell.setBackground(a.ui.touch(on?INK:0,14));
   TextView count=label(String.valueOf(counts[i]),21,on?WHITE:INK);
   count.setFontFeatureSettings("tnum");count.setAutoSizeTextTypeUniformWithConfiguration(12,21,1,android.util.TypedValue.COMPLEX_UNIT_SP);
   a.add(cell,count,-1,30);
   LinearLayout caption=a.box(false);caption.setGravity(Gravity.CENTER);
   a.add(caption,a.ui.glyph("dot",on?WHITE:color,9),10,16);a.space(caption,3);
   TextView text=label(titles[i],12,on?WHITE:GREY);
   text.setAutoSizeTextTypeUniformWithConfiguration(10,12,1,android.util.TypedValue.COMPLEX_UNIT_SP);
   a.add(caption,text,-2,21);a.add(cell,caption,-1,22);
   cell.setOnClickListener(v->choose(selected==k?-1:k,redraw));
   strip.addView(cell,new LinearLayout.LayoutParams(0,a.dp(64),1));
  }
  a.add(root,strip,-1,-2);
 }
 void toolbar(LinearLayout root,Runnable redraw,boolean side){
  LinearLayout bar=a.box(false);
  String[] names={"全部任务","待处理","执行中","异常","排队","已完成","已关注","未读","已关注","未读"};
  TextView filter=label(names[selected+1],15,selected<0?INK:a.BLUE);filter.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
  a.ui.trail(filter,"down",selected<0?GREY:a.BLUE,15);a.pad(filter,6,0);
  filter.setMinimumHeight(a.dp(46));filter.setBackground(a.ui.touch(0,12));
  filter.setOnClickListener(v->a.ws.menu("筛选任务",names,i->choose(i-1,redraw)));
  a.add(bar,filter,-2,46);a.fill(bar,new Space(a));
  TextView grouping=a.button(project?"按项目":"按状态",0,GREY,()->{project=!project;redraw.run();});
  a.one(grouping);grouping.setTextSize(13);a.ui.lead(grouping,project?"folder":"queue",GREY,16,5);
  grouping.setTooltipText(project?"切换到按状态分组":"切换到按项目分组");
  a.add(bar,grouping,-2,46);a.space(bar,5);
  a.add(bar,a.ui.action("tools","任务工具",20,INK,this::tools),44,46);
  a.add(root,bar,-1,-2);
 }
 void render(LinearLayout root,String query,boolean side){
  root.removeAllViews();a.pad(root,side?0:14,0);
  String search=query.trim().toLowerCase(Locale.ROOT);
  List<JSONObject> list=new ArrayList<>();int[] counts=new int[4];
  for(int i=0;i<a.list.length();i++){
   JSONObject t=a.list.optJSONObject(i);
   if(t==null||t.optBoolean("archived")||"archive".equals(t.optString("folder")))continue;
   if(!(t.optString("title")+" "+t.optString("project")).toLowerCase(Locale.ROOT).contains(search))continue;
   for(int k=0;k<4;k++)if(matches(t,k))counts[k]+=k==3?t.optInt("queued"):1;
   if(selected<0?category(t)<6||t.optBoolean("unread"):matches(t,selected))list.add(t);
  }
  Runnable redraw=()->render(root,query,side);
  a.gap(root,side?1:12);
  overview(root,counts,redraw,side);
  a.gap(root,4);toolbar(root,redraw,side);
  if(!a.hasSnapshot||a.prefs.getLong("offlineSince",0)>0)a.add(root,a.ui.center("尚未同步 · 以下状态可能已过期",13,a.AMBER),-1,38);
  if(selected==6&&!list.isEmpty())markRead(root,list);
  Comparator<JSONObject> order=Comparator.comparingInt(this::category);
  if(project)order=Comparator.comparing((JSONObject t)->t.optString("project")).thenComparing(order);
  list.sort(order.thenComparingLong(t->matches(t,1)?t.optLong("started"):-t.optLong("updated")));
  Map<String,List<JSONObject>> sections=new LinkedHashMap<>();
  for(JSONObject t:list){
   int g=category(t);
   String title=project?t.optString("project","未分组"):g==0?"重点关注":g==6?"其他":g==5?"最近完成":titles[g-1];
   sections.computeIfAbsent(title,x->new ArrayList<>()).add(t);
  }
  boolean more=false;
  for(Map.Entry<String,List<JSONObject>> entry:sections.entrySet()){
   List<JSONObject> group=entry.getValue();
   if(project||sections.size()>1||selected<0){
    LinearLayout head=a.box(false);a.pad(head,6,0);
    TextView title=label(entry.getKey(),13,GREY);title.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
    a.fill(head,title);head.addView(label(""+group.size(),12,a.ui.hint));a.space(head,6);
    a.add(root,head,-1,34);
   }
   for(int n=0;n<Math.min(limit,group.size());n++)row(root,group.get(n),redraw,side);
   if(group.size()>limit)more=true;
   a.gap(root,6);
  }
  if(more)a.add(root,a.button("加载更多",0,a.BLUE,()->{limit+=20;redraw.run();}),-1,48);
  if(list.isEmpty()){
   a.gap(root,44);a.add(root,a.ui.glyph(search.isEmpty()?"tasks":"search",a.ui.hint,30),-1,46);
   String msg=!search.isEmpty()?"没有匹配的任务":selected==5?"点任务右侧的更多按钮添加关注":selected<0?"暂无任务":"暂无"+titles[selected]+"任务";
   a.add(root,a.ui.center(msg,14,GREY),-1,46);
   if(selected>=0)a.add(root,a.button("查看全部任务",0,a.BLUE,()->choose(-1,redraw)),-1,44);
  }
  a.gap(root,18);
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
  boolean current=id.equals(a.thread),running=matches(t,1),attention=waiting(t),error=failed(t);
  int ink=attention?a.color(state):error?a.ui.danger:running?GREEN:matches(t,4)?GREY:a.BLUE;
  String glyph=attention?("input".equals(state)?"chat":"approval"):error?"approval":running?"running":matches(t,4)?"check":"clock";
  String status=attention?a.caption(state):t.has("queueIssue")?"队列暂停":running?"执行中":error?"failed".equals(t.optString("status"))?"失败":"已中断":matches(t,4)?"已完成":"排队中";
  LinearLayout card=a.box(false);card.setMinimumHeight(a.dp(70));
  card.setPadding(a.dp(6),a.dp(10),0,a.dp(10));card.setSelected(current);card.setFocusable(true);
  card.setBackground(a.ui.touch(current?a.ui.shade(a.BLUE):0,14));
  ImageView icon=a.ui.glyph(glyph,ink,side?16:18);icon.setContentDescription(status);
  icon.setBackground(a.bg(a.ui.shade(ink),16));int size=side?26:32;
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(a.dp(size),a.dp(size));lp.gravity=Gravity.TOP;lp.topMargin=a.dp(2);card.addView(icon,lp);
  a.space(card,side?8:11);
  LinearLayout body=a.box(true);a.fill(card,body);
  String name=t.optString("title").trim();
  TextView title=a.txt(name.isEmpty()?"未命名任务":name,side?14:15,current?a.BLUE:INK,true);
  title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
  if(matches(t,5))a.ui.trail(title,"pin",a.BLUE,14);
  else if(t.optBoolean("unread"))a.ui.trail(title,"dot",a.BLUE,9);
  a.add(body,title,-1,-2);a.gap(body,5);
  LinearLayout meta=a.box(false);a.add(body,meta,-1,-2);
  TextView detail=a.txt(project?status:t.optString("project","未分组"),12,project?ink:GREY,false);a.one(detail);a.fill(meta,detail);
  a.space(meta,4);
  TextView clock=a.txt(a.time(t),12,GREY,false);clock.setFontFeatureSettings("tnum");meta.addView(clock);
  long since=t.optLong("progressAt");
  TextView stale=a.txt("",12,a.AMBER,false);stale.setVisibility(View.GONE);
  if(running||attention){
   clock.setText(a.studio.duration(t.optLong("started")));
   Runnable tick=new Runnable(){public void run(){
    if(!clock.isAttachedToWindow())return;
    if(clock.isShown()){
     clock.setText(a.studio.duration(t.optLong("started")));
     long gap=System.currentTimeMillis()-since;
     if(running&&since>0&&gap>=600000){
      String warning=gap/60000+" 分钟无新记录";
      if(!warning.contentEquals(stale.getText()))stale.setText(warning);
      stale.setVisibility(View.VISIBLE);
     }
    }
    clock.postDelayed(this,clock.isShown()?1000:5000);
   }};
   clock.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
    public void onViewAttachedToWindow(View v){clock.post(tick);}
    public void onViewDetachedFromWindow(View v){clock.removeCallbacks(tick);}
   });
  }
  String step=t.optString("step");
  String action="commandExecution".equals(step)?"执行命令":"fileChange".equals(step)?"文件变更":"webSearch".equals(step)?"搜索":"agentMessage".equals(step)?"回复":"工具与推理";
  String extra=attention||error?status:running?action:"";
  if(t.optInt("queued")>0)extra+=(extra.isEmpty()?"":" · ")+"排队 "+t.optInt("queued");
  if(!extra.isEmpty()&&(!project||running||t.optInt("queued")>0)){
   if(side||t.optInt("queued")>0){a.gap(body,3);body.addView(a.txt(extra,12,ink,false));}
   else{
    android.text.SpannableString text=new android.text.SpannableString(detail.getText()+" · "+extra);
    text.setSpan(new android.text.style.ForegroundColorSpan(ink),text.length()-extra.length(),text.length(),33);
    detail.setText(text);
   }
  }
  if(t.has("queueIssue"))body.addView(a.txt(t.optString("queueIssue"),12,a.AMBER,false));
  if(running)body.addView(stale);
  Runnable actions=()->{
   boolean focus=matches(t,5),mute=a.prefs.getBoolean("mute:"+t.optString("projectKey"),false);
   a.ws.menu(name,new String[]{focus?"取消关注":"重点关注","查看排队消息",mute?"恢复项目通知":"静音此项目","草稿接续"},i->{
    if(i==0){a.prefs.edit().putBoolean("focus:"+id,!focus).apply();redraw.run();}
    if(i==1){open(t);a.studio.jobs();}
    if(i==2){a.prefs.edit().putBoolean("mute:"+t.optString("projectKey"),!mute).apply();a.toast(mute?"已恢复提醒":"已静音此项目");}
    if(i==3){open(t);a.handoff.menu();}
   });
  };
  a.add(card,a.ui.action("more","任务操作",19,GREY,actions),42,46);
  a.tablet.row(card,t);card.setOnContextClickListener(v->{actions.run();return true;});
  card.setOnClickListener(v->open(t));card.setOnLongClickListener(v->{actions.run();return true;});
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
