package lan.codex.mobile;

import android.animation.ValueAnimator;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;
import static lan.codex.mobile.Main.*;
import static lan.codex.mobile.Workspace.obj;

final class TaskCenter extends BaseAdapter {
 final Studio studio;
 final Main a;
 final Ui ui;
 final Panel panel;
 final ListView list;
 final ImageView refresh;
 final TextView message;
 final TextView[] tabs=new TextView[4];
 final String[] names={"当前","待处理","执行中","未读"};
 final ArrayList<JSONObject> tasks=new ArrayList<>(),unread=new ArrayList<>();
 final ArrayList<Object> rows=new ArrayList<>();
 int selected;
 boolean busy,offline;
 JSONArray lastHome;
 TaskCenter(Studio s){
  studio=s;a=s.a;ui=a.ui;panel=new Panel(a,"任务中心");list=new ListView(a);
  refresh=ui.action("refresh","刷新任务",20,INK,()->load(false));
  message=ui.center("",13,a.AMBER);
 }
 void open(){
  studio.sheet=panel;
  panel.header.addView(refresh,panel.header.getChildCount()-1,new LinearLayout.LayoutParams(a.dp(44),a.dp(44)));
  LinearLayout filters=a.box(false);filters.setBackground(a.bg(LIGHT,16));a.pad(filters,4,4);
  for(int i=0;i<tabs.length;i++){
   int index=i;
   TextView t=tabs[i]=a.button(names[i],0,GREY,()->{
    if(selected==index)return;
    int dx=index>selected?44:-44;
    selected=index;render();list.setSelection(0);ui.intro(list,dx,0);
   });
   a.one(t);t.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);t.setMinHeight(a.dp(44));a.fill(filters,t);
  }
  TabSwipe pages=new TabSwipe(a);pages.setOrientation(LinearLayout.VERTICAL);
  pages.pages(tabs.length,()->selected,i->{selected=i;render();list.setSelection(0);},list);
  pages.addView(filters,ui.inset(-2,6,3));pages.addView(message);
  list.setDivider(null);list.setSelector(android.R.color.transparent);list.setVerticalScrollBarEnabled(false);
  list.setPadding(0,0,0,a.dp(12));list.setClipToPadding(false);list.setAdapter(this);
  pages.deck(list,i->{
   TaskCenter other=new TaskCenter(studio);
   other.selected=i;other.busy=busy;other.offline=offline;
   other.tasks.addAll(tasks);other.unread.addAll(unread);other.buildRows();
   other.list.setDivider(null);other.list.setAdapter(other);return other.list;
  });
  a.fill(panel.box,pages);
  panel.setOnDismissListener(d->{a.h.removeCallbacks(tick);if(studio.sheet==panel)studio.sheet=null;});
  lastHome=a.list;setTasks(lastHome);panel.showList();load(false);
  a.h.postDelayed(tick,1000);
 }
 // Reuse home updates without opening a second polling loop on the desktop.
 final Runnable tick=new Runnable(){
  public void run(){
   if(!panel.isShowing())return;
   if(a.resumed&&!busy){
    if(a.list!=lastHome){lastHome=a.list;offline=false;setTasks(lastHome);}
    for(int i=0;i<list.getChildCount();i++){
     Object tag=list.getChildAt(i).getTag();
     if(tag instanceof TaskRow)((TaskRow)tag).time();
    }
   }
   a.h.postDelayed(this,1000);
  }
 };
 void load(boolean mark){
  if(busy||!panel.isShowing())return;
  JSONArray batch=new JSONArray();
  if(mark)for(JSONObject t:unread){
   if(batch.length()==1000)break;
   batch.put(obj("id",t.optString("id"),"value",t.optString("turn")+"|"+t.optString("status")));
  }
  busy=true;offline=false;refresh.setEnabled(false);refresh.setAlpha(.5f);
  if(ValueAnimator.areAnimatorsEnabled())refresh.animate().rotationBy(360).setDuration(460);
  if(tasks.isEmpty()||mark||message.getVisibility()==View.VISIBLE)render();
  Link link=a.link;
  a.io.execute(()->{
   JSONArray data=null;int marked=-1;
   try{
    if(mark)marked=link.post("/seen",obj("rows",batch)).getInt("count");
    data=link.post("/list",obj()).getJSONArray("threads");
   }catch(Exception ignored){}
   JSONArray result=data;int count=marked;
   a.h.post(()->{
    if(!panel.isShowing()||link!=a.link||a.ws.locked)return;
    busy=false;refresh.setEnabled(true);refresh.setAlpha(1f);
    lastHome=a.list;offline=result==null;
    if(offline)render();else setTasks(result);
    if(mark){
     a.toast(count<0?"未确认已读状态，请刷新":"已将 "+count+" 条任务标为已读");
     a.refresh();
    }
   });
  });
 }
 void setTasks(JSONArray data){
  tasks.clear();unread.clear();
  if(data!=null)for(int i=0;i<data.length();i++){
   JSONObject t=data.optJSONObject(i);if(t==null)continue;
   if(TaskScope.archived(t))continue;
   tasks.add(t);if(t.optBoolean("unread"))unread.add(t);
  }
  tasks.sort(Comparator.comparingInt(this::group).thenComparing((x,y)->Long.compare(y.optLong("updated"),x.optLong("updated"))));
  render();
 }
 int group(JSONObject t){return TaskScope.matches(t,0)?1:"running".equals(t.optString("activity"))?2:3;}
 void render(){
  for(int i=0;i<tabs.length;i++){
   TextView v=tabs[i];boolean active=selected==i;
   v.setSelected(active);v.setTextColor(active?INK:GREY);
   v.setBackground(ui.touch(active?WHITE:0,12));
   v.setElevation(active?a.dp(1):0);
  }
  tabs[3].setText(unread.isEmpty()?"未读":"未读 "+(unread.size()>99?"99+":unread.size()));
  message.setVisibility(offline?View.VISIBLE:View.GONE);
  if(offline){message.setText("未能同步，点右上角刷新");a.pad(message,0,6);}
  buildRows();notifyDataSetChanged();
 }
 void buildRows(){
  rows.clear();
  int[] count=new int[4];
  for(JSONObject t:tasks)if(selected!=0||TaskScope.visible(t))count[group(t)]++;
  int prev=0;
  for(JSONObject t:tasks){
   int g=group(t);
   if(selected==0?!TaskScope.visible(t):selected==3?!t.optBoolean("unread"):selected!=g)continue;
   if(selected==3){
    if(rows.isEmpty())rows.add("未读任务");
   }else if(g!=prev){
    rows.add(new String[]{"","等你处理","正在执行","已完成未读"}[g]+(g==3?"":"  "+count[g]));prev=g;
   }
   rows.add(t);
  }
  if(rows.isEmpty())rows.add(null);
 }
 public int getCount(){return rows.size();}
 public Object getItem(int i){return rows.get(i);}
 public long getItemId(int i){return i;}
 public int getViewTypeCount(){return 3;}
 public int getItemViewType(int i){return rows.get(i)==null?2:rows.get(i) instanceof String?1:0;}
 public boolean areAllItemsEnabled(){return false;}
 public boolean isEnabled(int i){return getItemViewType(i)==0;}
 public View getView(int i,View recycled,ViewGroup parent){
  Object item=rows.get(i);
  if(item==null){
   LinearLayout empty=a.box(true);empty.setGravity(Gravity.CENTER_HORIZONTAL);a.gap(empty,64);
   ImageView glyph=ui.glyph(offline?"refresh":selected==2?"clock":"tasks",GREY,26);
   glyph.setBackground(a.bg(LIGHT,28));a.add(empty,glyph,56,56);a.gap(empty,15);
   String label=busy?"正在同步任务…":offline?"暂时无法获取任务":new String[]{"暂无任务","没有需要处理的任务","没有正在执行的任务","已全部读完"}[selected];
   empty.addView(ui.center(label,16,INK));return empty;
  }
  if(item instanceof String){
   LinearLayout section=a.box(false);a.pad(section,11,0);section.setMinimumHeight(a.dp(46));
   a.fill(section,a.txt((String)item,13,GREY,true));
   if(selected==3){
    TextView read=a.button(busy?"同步中…":unread.size()>1000?"标记前 1000 条已读":"全部标为已读",0,a.BLUE,()->load(true));
    read.setTextSize(13);read.setEnabled(!busy&&!offline);if(!read.isEnabled())read.setAlpha(.5f);
    a.pad(read,5,0);a.add(section,read,-2,44);
   }
   return section;
  }
  TaskRow row=recycled==null?new TaskRow():(TaskRow)recycled.getTag();
  row.bind((JSONObject)item);return row.view;
 }
 final class TaskRow {
  final LinearLayout view=a.box(false);
  final ImageView icon=ui.glyph("check",GREY,19);
  final TextView title=a.txt("",16,INK,true),project=a.txt("",13,GREY,false),extra=a.txt("",13,GREY,true);
  JSONObject task;
  TaskRow(){
   view.setTag(this);view.setBackground(ui.touch(0,16));a.pad(view,6,11);view.setMinimumHeight(a.dp(68));
   a.add(view,icon,30,30);a.space(view,9);
   LinearLayout info=a.box(true);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
   a.one(project);title.setLineSpacing(a.dp(2),1.08f);
   a.add(info,title,-1,-2);a.gap(info,4);info.addView(project);a.fill(view,info);a.space(view,8);
   extra.setGravity(Gravity.CENTER);extra.setFontFeatureSettings("tnum");a.add(view,extra,-2,-2);
   view.setOnClickListener(v->{panel.dismiss();a.board.open(task);a.ws.notice=a.thread;});
  }
  void bind(JSONObject t){
   task=t;String state=a.state(t),status=t.optString("status");
   int p=a.priority(state);boolean failed="failed".equals(status),stopped="interrupted".equals(status);
   int color=p<3?a.color(state):failed?ui.danger:GREY;
   String glyph=p<3?new String[]{"approval","chat","running"}[p]:failed?"approval":stopped?"stop":"completed".equals(status)?"check":"clock";
   icon.setImageDrawable(ui.icon(glyph,color,19));icon.setBackground(a.bg(p==3&&!failed?LIGHT:ui.shade(color),18));
   boolean unseen=t.optBoolean("unread");
   icon.setContentDescription((unseen?"未读，":"")+studio.state(t));
   if(unseen)ui.trail(title,"dot",a.BLUE,9);else title.setCompoundDrawablesRelative(null,null,null,null);
   String name=t.optString("title").trim();title.setText(name.isEmpty()?"未命名任务":name);
   String label=t.optString("project","未分组");
   project.setText(label+(p==3&&(failed||stopped||"unknown".equals(state))?"  ·  "+studio.state(t):p<2?"  ·  "+a.time(t):""));
   if(t.has("queueIssue")){
    project.setText("队列暂停 · "+t.optString("queueIssue"));project.setTextColor(a.AMBER);
    project.setSingleLine(false);project.setMaxLines(3);
   }else{a.one(project);project.setTextColor(GREY);}
   extra.setMaxWidth(a.dp(82));a.one(extra);extra.setTextColor(color);extra.setBackground(p<2?a.bg(ui.shade(color),13):null);a.pad(extra,p<2?10:1,p<2?5:0);
   if(p<2)extra.setText(a.caption(state));else if(p==2)time();else extra.setText(a.time(t));
  }
  void time(){
   if(!"running".equals(a.state(task)))return;
   String duration=studio.duration(task.optLong("started"));
   extra.setText(duration.isEmpty()?"执行中":duration);
  }
 }
}
