package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;
import static lan.codex.mobile.Main.*;

final class ModelPanel {
 final Main a;
 final PopupAnchor origin;
 LinearLayout content;
 final Ui ui;
 final android.app.Dialog panel;
 final ScrollView list;
 final TextView model;
 final ImageView fast;
 final String thread;
 final LinearLayout rows;
 final TextView level;
 final EffortBar bar;
 final Set<String> accelerated=new HashSet<>();
 boolean quick;
 final LinkedHashMap<String,List<String>> choices=new LinkedHashMap<>();
 String slug,effort,preferred;

 static String title(String id){
  String name=id.replace("gpt-","GPT-");
  for(String family:new String[]{"astra","sol","luna","terra","codex"}){
   if(name.endsWith("-"+family))return name.substring(0,name.length()-family.length()-1)+" "+Character.toUpperCase(family.charAt(0))+family.substring(1);
  }
  return name;
 }
 static String strength(String value){
  switch(value){
   case "low":return "低";
   case "medium":return "中";
   case "high":return "高";
   case "xhigh":return "极高";
   case "max":return "Max";
   case "ultra":return "Ultra";
   case "persistent":return "持续";
   case "minimal":return "最低";
   case "none":return "关闭";
   default:return value;
  }
 }
 static void open(Main a,JSONArray data){
  if(a.mobile.readonly){a.toast("只读模式");return;}
  ModelPanel chooser=new ModelPanel(a,data);
  if(chooser.choices.isEmpty()){a.toast("电脑未返回可用的模型与推理强度");return;}
  chooser.show();
 }
 ModelPanel(Main a,JSONArray data){
  this.a=a;ui=a.ui;origin=ui.origin;thread=a.thread;panel=new PopupDialog(a);panel.requestWindowFeature(Window.FEATURE_NO_TITLE);
  list=new ScrollView(a);model=a.txt("",14,GREY,false);a.one(model);
  rows=a.box(true);bar=new EffortBar(a);level=a.txt("",16,a.BLUE,true);
  fast=ui.action("bolt","快速模式",22,GREY,()->{
   if(!accelerated.contains(slug)){a.toast("当前模型或电脑端暂不支持快速模式");return;}
   quick=!quick;bind();save();
   if(quick)a.toast("快速模式会增加用量");
  });
  for(int i=0;data!=null&&i<data.length();i++){
   JSONObject m=data.optJSONObject(i);if(m==null)continue;
   String id=m.optString("model");JSONArray list=m.optJSONArray("levels");
   if(id.isEmpty()||list==null)continue;
   List<String> options=new ArrayList<>();
   for(int j=0;j<list.length();j++){
    String key=list.optString(j);if(!key.isEmpty()&&!options.contains(key))options.add(key);
   }
   if(m.optBoolean("fast"))accelerated.add(id);
   if(!options.isEmpty())choices.put(id,options);
  }
 }
 void show(){
  Workspace w=a.ws;
  String base=w.get("baseModel");
  slug=w.get("model"+thread);preferred=w.get("effort"+thread);
  if(slug.isEmpty()){
   JSONObject data=a.studio.last!=null?a.studio.last:w.row(thread);
   slug=data.isNull("model")?"":data.optString("model");preferred=data.isNull("effort")?"":data.optString("effort");
  }
  if(!choices.containsKey(slug))slug=choices.containsKey(base)?base:choices.keySet().iterator().next();
  if(preferred.isEmpty())preferred=w.get("baseEffort");
  quick="1".equals(w.get("fast"+thread));
  if(!thread.startsWith("new:")){
   SessionModel sync=a.studio.selection;
   if(sync!=null&&sync.confirmed==null){sync.retryAt=0;a.toast(sync.status+"，正在重新检查");return;}
   if(sync==null||sync.writing){a.toast("请等待电脑端同步模型");return;}
   sync.panel=this;
   slug=sync.confirmed.optString("model");preferred=sync.confirmed.optString("effort");quick=sync.confirmed.optBoolean("fast");
   if(!choices.containsKey(slug))slug=choices.keySet().iterator().next();
  }
  a.studio.close();a.studio.sheet=panel;a.hide();

  for(String id:choices.keySet()){
   LinearLayout line=a.box(false);a.pad(line,13,0);line.setMinimumHeight(a.dp(48));
   TextView name=a.txt(title(id),16,INK,false);a.one(name);a.fill(line,name);
   if(id.equals(base)){
    TextView badge=a.txt("默认",12,GREY,false);a.pad(badge,9,3);badge.setBackground(a.bg(ui.soft,10));line.addView(badge);
   }
   a.space(line,10);a.add(line,ui.glyph("check",INK,19),21,32);
   Ui.click(line,v->{if(!id.equals(slug)){slug=id;bind();save();ui.intro(level,0,2);}expand(false);});
   line.setFocusable(true);rows.addView(line);
  }
  LinearLayout box=a.box(true);box.setBackground(a.bg(WHITE,25));a.pad(box,12,8);
  // Only the list shrinks when the anchor or keyboard limits the window.
  list.addView(rows);list.setVisibility(View.GONE);
  box.addView(list,new LinearLayout.LayoutParams(-1,-2,1));
  LinearLayout header=a.box(false);a.add(header,fast,48,48);
  LinearLayout toggle=a.box(true);toggle.setGravity(Gravity.CENTER);toggle.setMinimumHeight(a.dp(52));
  toggle.setBackground(ui.touch(0,16));toggle.setFocusable(true);
  Ui.click(toggle,v->expand(list.getVisibility()!=View.VISIBLE));
  toggle.addView(level,-2,-2);toggle.addView(model,-2,-2);a.fill(header,toggle);
  a.add(header,ui.action("reset","恢复默认强度",20,GREY,()->{
   preferred=w.get("baseEffort");bind();save();
  }),48,48);
  box.addView(header);a.add(box,bar,-1,52);
  bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onStartTrackingTouch(SeekBar s){}
   public void onStopTrackingTouch(SeekBar s){s.invalidate();}
   public void onProgressChanged(SeekBar s,int index,boolean user){
    if(!user)return;
    preferred=effort=choices.get(slug).get(index);
    describe();save();s.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
   }
  });
  bind();
  content=box;ActionSheet.present(a,panel,box,header,.48f,false,true,400,.18f);
  if(origin!=null)return;
  int width=Math.min(a.dp(348),a.frame.getWidth()-a.dp(28));
  panel.getWindow().setLayout(width,WindowManager.LayoutParams.WRAP_CONTENT);
  panel.getWindow().setDimAmount(.18f);
 }
 void expand(boolean open){
  if(open){
   list.getLayoutParams().height=a.dp(Math.min(6,rows.getChildCount())*48);
   list.setVisibility(View.VISIBLE);ui.intro(list,0,6);
   list.post(()->{
    for(int i=0;i<rows.getChildCount();i++)if(rows.getChildAt(i).isSelected())
     list.scrollTo(0,Math.max(0,rows.getChildAt(i).getTop()-list.getHeight()/2+a.dp(24)));
   });
  }else list.setVisibility(View.GONE);
  if(panel.isShowing()){
   Window window=panel.getWindow();
   if(origin!=null)ActionSheet.position(a,window,content,origin,.48f,false,400);
   else{
    int width=window.getAttributes().width;
    content.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec((int)(a.frame.getHeight()*.48f),View.MeasureSpec.AT_MOST));
    window.setLayout(width,content.getMeasuredHeight());
   }
  }
  ui.trail(model,open?"down":"right",GREY,14);
  model.setContentDescription(title(slug)+(open?"，收起模型列表":"，展开模型列表"));
 }
 void describe(){
  String value=strength(effort);level.setText(value);boolean high=bar.strength(effort);
  level.setTextColor(high?(dark?0xffc7acff:0xff532d8d):a.BLUE);
  if(android.os.Build.VERSION.SDK_INT>=30)bar.setStateDescription(value);
  else bar.setContentDescription("推理强度，"+value);
 }
 void bind(){
  int n=0;
  for(String key:choices.keySet()){
   LinearLayout row=(LinearLayout)rows.getChildAt(n++);
   boolean current=slug.equals(key);
   row.setBackground(ui.touch(current?LIGHT:0,14));row.setSelected(current);
   row.getChildAt(row.getChildCount()-1).setVisibility(current?View.VISIBLE:View.INVISIBLE);
  }
  List<String> available=choices.get(slug);
  effort=available.contains(preferred)?preferred:available.contains("medium")?"medium":available.get(0);
  model.setText(title(slug));
  if(list.getVisibility()!=View.VISIBLE)expand(false);
  bar.setEnabled(available.size()>1);bar.setMax(available.size()-1);
  bar.setKeyProgressIncrement(1);bar.setProgress(available.indexOf(effort));describe();
  boolean supported=accelerated.contains(slug);quick&=supported;
  int color=quick?a.BLUE:GREY;
  fast.setAlpha(supported?1f:.45f);fast.setSelected(quick);fast.setImageDrawable(ui.icon("bolt",color,22));
  fast.setTooltipText(quick?"关闭快速模式":"快速模式 · 增加用量");
  fast.setContentDescription("快速模式，"+(!supported?"不可用":quick?"已开启":"已关闭，开启会增加用量"));
 }
 void receive(JSONObject data){
  String key=data.optString("model"),value=data.optString("effort");
  boolean speed=data.optBoolean("fast");
  if(!choices.containsKey(key)||key.equals(slug)&&value.equals(effort)&&speed==quick)return;
  slug=key;preferred=value;quick=speed;bind();
 }
 void save(){
  if(!a.resumed||a.ws.locked||!thread.equals(a.thread))return;
  if(!thread.startsWith("new:")){a.studio.selection.select(slug,effort,quick);return;}
  a.prefs.edit().putString("model"+thread,slug).putString("effort"+thread,effort).putString("fast"+thread,quick?"1":"").apply();
  a.studio.updateModel(a.ws.row(thread));
 }
}
