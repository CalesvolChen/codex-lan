package lan.codex.mobile;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import android.os.*;
import android.text.*;
import java.util.*;
import java.util.function.*;
import org.json.*;
import static lan.codex.mobile.Workspace.obj;

final class Studio {
 final Main a;final Workspace w;
 Dialog sheet;
 LinearLayout choices;
 void hit(JSONArray hits,int index,String term){
  JSONObject t=hits.optJSONObject(index);if(t==null)return;
  w.open(w.row(t.optString("id")));a.composer.mode.readChat();a.timeline.explicitJump=true;w.offset=0;needle=term;w.target=t.optLong("pos");
  LinearLayout b=a.box(false);a.pad(b,12,2);
  TextView info=a.txt((index+1)+" / "+hits.length()+"   "+(term.isEmpty()?"问题目录":term),14,a.GREEN,true);a.one(info);a.fill(b,info);
  for(int step:new int[]{-1,1}){
   TextView arrow=a.button(step<0?"↑":"↓",a.LIGHT,a.INK,()->hit(hits,index+step,term));
   boolean ok=index+step>=0&&index+step<hits.length();arrow.setEnabled(ok);arrow.setAlpha(ok?1:.3f);a.add(b,arrow,42,38);
  }
  a.add(b,a.button("×",a.WHITE,a.GREY,()->{a.root.removeView(b);needle="";}),44,40);
  a.root.addView(b,1);
 }
 String summary(JSONObject s){
  String status=s.optString("state"),kind=s.optString("type"),title=s.optString("title").trim().replace('\n',' ');
  if(kind.equals("commandExecution")){
   int cut=title.toLowerCase(Locale.ROOT).indexOf(" -command ");if(cut>=0)title=title.substring(cut+10);
   if(title.startsWith("'")||title.startsWith("\""))title=title.substring(1);
   if(title.startsWith("$")||title.contains("�"))title="查看命令与输出";
  }
  if(kind.equals("fileChange")||kind.equals("plan"))title=s.optString("body").split("\n",2)[0];
  if(title.length()>82)title=title.substring(0,81)+"…";
  return stepName(kind)+"   ·   "+("completed".equals(status)?"已完成":"failed".equals(status)?"失败":"inProgress".equals(status)?"执行中":status)+"\n"+title;
 }
 SessionModel selection;
 TextView model,progress,quote,receipt;
 String reference="",needle="";
 
 int scale,leading;
 Studio(Main a){this.a=a;this.w=a.ws;}
 void init(){scale=a.prefs.getInt("scale",0);leading=a.prefs.getInt("leading",0);}
 // Async dialogs belong to the branch that requested them.
 java.util.function.BooleanSupplier dialogTarget(){
  if(!(sheet instanceof MenuWindow))return ()->true;
  MenuWindow host=(MenuWindow)sheet;
  int ticket=host.generation;
  if(host.picking!=null)host.waiting=true;
  return ()->sheet==host&&host.isShowing()&&!host.closing()&&ticket==host.generation;
 }
 void close(){if(sheet!=null)sheet.dismiss();sheet=null;}
 void detach(){
  a.h.removeCallbacks(hideReceipt);if(receipt!=null)receipt.animate().cancel();
  stopClock();close();selection=null;model=progress=quote=receipt=null;reference="";needle="";
 }
 void release(){close();}
 void menu(String title,String[] names,Consumer<Integer> pick){ActionSheet.open(this,title,names,pick,"");}
 void menu(String title,String icons,String[] names,Consumer<Integer> pick){ActionSheet.open(this,title,names,pick,icons);}
 void hub(){
  if(!a.resumed||w.locked||a.isFinishing())return;
  a.hide();
  if(a.sidebar!=null&&a.tablet.split()){close();a.sidebar.filter("tasks");return;}
  if(a.screen.equals("list")&&a.library.pager!=null){
   close();
   if(!w.folder.isEmpty()){w.folder="";a.library.pager.select(2);a.renderList();a.etag="";a.refresh();}
   else a.library.pager.settle(2);
   return;
  }
  new TaskCenter(this).open();
 }
 String state(JSONObject t){
  String s=a.state(t);if(!s.equals("idle"))return a.caption(s);
  switch(t.optString("status")){case "completed":return "已完成";case "failed":return "失败";case "interrupted":return "已中断";default:return "空闲";}
 }
 String duration(long start){
  return duration(start,System.currentTimeMillis());
 }
 long startMillis(long start){return start<100000000000L?start*1000:start;}
 String duration(long start,long now){
  if(start<=0)return "";long delta=Math.max(0,(now-startMillis(start))/1000);
  return String.format(Locale.ROOT,"%02d:%02d",delta/60,delta%60);
 }
 void toolbar(LinearLayout bar){
  ImageView more=a.ui.action("tools","工具",20,a.GREY,this::tools);
  more.setOnLongClickListener(v->{a.mobile.commands();return true;});a.add(bar,more,40,44);
  model=a.button("",0,a.INK,w::models);model.setTextSize(14);a.one(model);
  model.setMinimumHeight(a.dp(44));a.pad(model,5,0);
  LinearLayout modelArea=a.box(false);
  modelArea.setGravity((a.tablet.tablet?Gravity.START:Gravity.END)|Gravity.CENTER_VERTICAL);
  a.fill(bar,modelArea);a.add(modelArea,model,-2,44);
  if(!a.thread.startsWith("new:")){
   progress=a.button("",0,a.GREEN,this::execution);progress.setTextSize(13);a.one(progress);a.pad(progress,10,4);
   progress.setVisibility(View.GONE);a.root.addView(progress,a.ui.inset(38,14,0));
  }
  quote=a.button("",a.ui.soft,a.GREY,()->quote(""));quote.setTextSize(13);a.one(quote);a.pad(quote,12,4);
  quote.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);quote.setCompoundDrawablesRelativeWithIntrinsicBounds(a.ui.icon("quote",a.GREY,15),null,a.ui.icon("clear",a.GREY,16),null);
  quote.setCompoundDrawablePadding(a.dp(8));
  quote.setVisibility(View.GONE);a.root.addView(quote,a.ui.inset(42,14,2));
  receipt=a.txt("",12,a.GREY,false);receipt.setGravity(Gravity.CENTER);receipt.setVisibility(View.GONE);a.add(a.root,receipt,-1,26);
  selection=new SessionModel(a,model);
  updateModel(w.row(a.thread));
  if(a.thread.startsWith("new:"))w.api("/info",obj(),r->{w.rememberModel(r);updateModel(w.row(a.thread));});
 }
 String modelLabel="";
 void updateModel(JSONObject data){
  if(model==null)return;
  boolean draft=a.thread.startsWith("new:");
  if(!draft&&selection!=null){
   data=selection.display();
   if(data==null){
    modelLabel="";model.setCompoundDrawablesRelativeWithIntrinsicBounds(null,null,null,null);
    model.setText(selection.status);model.setContentDescription("模型与推理强度，"+selection.status);
    model.setTooltipText(selection.status);return;
   }
  }
  String slug=draft?w.get("model"+a.thread):"",effort=draft?w.get("effort"+a.thread):"";
  if(slug.isEmpty()){slug=data.isNull("model")?"":data.optString("model");effort=data.isNull("effort")?"":data.optString("effort");}
  if(slug.isEmpty()){slug=w.get("baseModel");effort=w.get("baseEffort");}
  String shortLabel=slug.isEmpty()?"选择模型":ModelPanel.title(slug);model.setMaxWidth(a.dp(a.tablet.tablet?220:158));
  String label=shortLabel+(effort.isEmpty()?"":" · "+ModelPanel.strength(effort));
  boolean fast=draft?"1".equals(w.get("fast"+a.thread)):data.optBoolean("fast");
  if(fast)label+=" · 快速";
  modelLabel=slug.isEmpty()?"":label;
  model.setCompoundDrawablesRelativeWithIntrinsicBounds(fast?a.ui.icon("bolt",a.BLUE,15):null,null,
    a.tablet.tablet?a.ui.icon("down",a.GREY,15):null,null);
  if(a.tablet.tablet)model.setCompoundDrawablePadding(a.dp(5));
  model.setText(label.replaceFirst("^GPT-","").replace(" · 快速","").replace(" · "," "));model.setContentDescription("模型与推理强度，"+label);model.setTooltipText(label);
 }
 JSONObject last;
 void update(JSONObject data){
  if(progress==null)return;
  if(!data.optBoolean("same")){last=data;updateModel(data);}
  if(last==null)return;
  renderProgress();
 }
 final Runnable clock=this::tickProgress;
 void stopClock(){a.h.removeCallbacks(clock);}
 void tickProgress(){
  if(!a.resumed||progress==null||last==null||!"running".equals(a.activity))return;
  renderProgress();
  a.mobile.refreshTime(last);
 }
 void renderProgress(){
  stopClock();
  boolean running="running".equals(a.activity);
  long now=System.currentTimeMillis(),started=last.optLong("started");
  // Align to elapsed seconds, independent of the network poll and UI delays.
  if(running&&a.resumed&&started>0){
   a.h.postDelayed(clock,1000-Math.floorMod(now-startMillis(started),1000L));
  }
  int n=last.optInt("queued");JSONObject step=last.optJSONObject("step");
  String kind=step==null?"正在执行":stepName(step.optString("type"));
  if(running&&step!=null&&"commandExecution".equals(step.optString("type")))kind="执行中 · 命令";
  boolean merged=running&&last.optJSONObject("card")!=null&&!last.optBoolean("readonly")&&!last.optBoolean("inherited");
  String label=running?kind+"  "+duration(started,now):"failed".equals(a.phase)?"执行失败":"interrupted".equals(a.phase)?"已中断":"";
  if(n>0)label+="   "+(last.optBoolean("paused")?"暂停 ":"排队 ")+n;
  if(!label.contentEquals(progress.getText()))progress.setText(label);
  progress.setTextColor("failed".equals(a.phase)?a.ui.danger:a.GREEN);
  a.ui.show(progress,!merged&&!label.isEmpty());
 }
 String stepName(String s){
  switch(s){case "commandExecution":return "命令";case "fileChange":return "文件变更";case "collabAgentToolCall":return "子任务";case "plan":return "计划";case "webSearch":return "搜索";case "mcpToolCall":return "工具";default:return s;}
 }
 void quote(String s){reference=s;a.handoff.extrasChanged();if(a.composer!=null&&a.composer.voice!=null)a.composer.voice.refreshMode();quote.setText(s.isEmpty()?"":QuotedText.preview(s));a.ui.show(quote,!s.isEmpty());}
 String text(String draft){return quoted(reference,draft);}
 static String quoted(String reference,String draft){return reference.isEmpty()?draft:"> "+reference.replace("\n","\n> ")+"\n\n"+draft;}
 final Runnable hideReceipt=this::fadeReceipt;
 void fadeReceipt(){
  TextView v=receipt;if(v==null)return;
  if(!android.animation.ValueAnimator.areAnimatorsEnabled()){v.setVisibility(View.GONE);return;}
  v.animate().alpha(0).translationY(a.dp(4)).setDuration(130).setInterpolator(Ui.EASE)
   .withEndAction(()->v.setVisibility(View.GONE));
 }
 void ack(String s){
  TextView v=receipt;if(v==null)return;
  a.h.removeCallbacks(hideReceipt);v.animate().cancel();v.setText(s);
  if(v.getVisibility()!=View.VISIBLE){v.setAlpha(0);v.setTranslationY(a.dp(5));v.setVisibility(View.VISIBLE);}
  if(android.animation.ValueAnimator.areAnimatorsEnabled())
   v.animate().alpha(1).translationY(0).setDuration(Ui.MOTION_MS).setInterpolator(Ui.EASE);
  else{v.setAlpha(1);v.setTranslationY(0);}
  a.h.postDelayed(hideReceipt,2200);
 }
 void send(){
  if(a.sending||a.composer.queueing)return;
  if(a.composer.sendPrediction())return;
  if(a.composer.answering()||!"running".equals(a.activity)){a.submit();return;}
  if(a.editor.length()==0&&a.composer.files.isEmpty()){w.stop();return;}
  if(a.prefs.contains("check:"+a.thread)){w.recover(a.thread);return;}
  if(a.mobile.readonly){a.toast("只读模式");return;}
  switch(w.followUp()){
   case APPEND:a.submit();break;
   case QUEUE:enqueue();break;
   case ASK:chooseFollowUp();break;
  }
 }
 void chooseFollowUp(){
  if(a.sending||a.composer.queueing||!"running".equals(a.activity))return;
  String turn=a.turn,id=a.thread;
  menu("本次发送方式","send queue",new String[]{"追加到当前轮次","排队 · 完成后自动发送"},index->{
   int i=index;
   if(!id.equals(a.thread)||!turn.equals(a.turn)||!"running".equals(a.activity)){a.toast("轮次已变化，请重新选择");return;}
   if(i==0)a.submit();if(i==1)enqueue();
  });
 }
 void enqueue(){enqueue(null);}
 void enqueue(ContentPane queue){
  if(a.sending||a.composer.queueing||a.mobile.readonly)return;
  String draft=a.editor.getText().toString(),s=text(draft),id=a.thread,turn=a.turn;
  if((s.trim().isEmpty()&&a.composer.files.isEmpty())||s.length()>32000){a.toast("请输入 1 至 32000 字");return;}
  if(a.composer.remind(()->enqueue(queue)))return;
  final String request=UUID.randomUUID().toString();
  Composer composer=a.composer;composer.queueing=true;composer.state();
  ArrayList<Composer.Part> parts=new ArrayList<>(composer.files);Link link=a.link;
  Runnable done=()->{composer.queueing=false;composer.state();};
  Consumer<JSONObject> accepted=r->{
   done.run();
   if(a.composer!=composer)return;
   if(parts.equals(composer.files)&&s.equals(text(a.editor.getText().toString()))){for(Composer.Part p:parts)p.discard();composer.files.clear();composer.render();composer.mode.sent();a.editor.setText("");quote("");a.save();}
   if(queue!=null&&queue.live()){
    if(r.has("items"))jobs(queue,r);
    else w.api("/queue",obj("id",id,"mine",a.restricted),fresh->jobs(queue,fresh),queue::failed);
   }
   ack(r.has("items")?"电脑已接收 · 排队 "+r.optJSONArray("items").length()+" 项":"已核对 · 电脑已接收排队消息");a.refresh();
  };
  Runnable uncertain=()->{
   done.run();
   if(a.composer==composer&&a.resumed&&!w.locked)a.toast("未确认入队，已保留输入，请先核对电脑队列和会话");
  };
  Consumer<JSONArray> submit=files->{
   if(a.composer!=composer||a.link!=link||!id.equals(a.thread)||!a.resumed||w.locked){done.run();return;}
   w.api("/queue",obj("id",id,"mine",a.restricted),d->{
   if(a.composer!=composer||a.mobile.readonly){done.run();return;}
   w.api("/queue",obj("id",id,"turn",turn,"op","add","request",request,"files",files,"revision",d.optInt("revision"),"text",s),accepted,()->{
    if(a.composer!=composer||!a.resumed||w.locked){done.run();return;}
    w.api("/queue",obj("id",id,"mine",true,"receipt",request),r->{
     if(r.optBoolean("accepted"))accepted.accept(r);else uncertain.run();
    },uncertain,true);
   },true);
   },done);
  };
  if(parts.isEmpty())submit.accept(new JSONArray());
  else a.io.execute(()->{
   try{JSONArray files=Transfers.upload(a,link,parts,id);a.h.post(()->submit.accept(files));}
   catch(Exception e){a.h.post(()->{done.run();if(a.composer==composer)a.toast("附件上传失败，已保留输入");});}
  });
 }
 void jobs(){
  ContentPane pane=new ContentPane(a,"电脑队列");
  w.api("/queue",obj("id",a.thread,"mine",a.restricted),r->jobs(pane,r),pane::failed);
 }
 void jobs(ContentPane pane,JSONObject data){
  if(!pane.live())return;
  JSONArray arr=data.optJSONArray("items");boolean paused=data.optBoolean("paused");
  if(data.optBoolean("held")){
   ArrayList<String> labels=new ArrayList<>();
   ArrayList<JSONObject> items=new ArrayList<>();
   for(int i=0;i<arr.length();i++){
    JSONObject item=arr.optJSONObject(i);
    if(!a.restricted&&!item.optBoolean("held"))continue;
    items.add(item);
    labels.add((a.restricted?"本机排队消息":item.optString("sender","已撤权设备")+" · 等待接管")+"\n"+item.optString("text"));
   }
   if(items.isEmpty())labels.add("暂无本机排队消息");
   pane.rows(a.restricted?"我的排队消息":"等待接管 · "+items.size()+" 条",labels.toArray(new String[0]),false,i->{
    if(a.restricted||i>=items.size())return;
    JSONObject item=items.get(i);
    pane.options(i,new String[]{"接管并继续","取消这条消息"},j->{
     if(j<0||j>1)return;
     Panel verify=new Panel(a,j==0?"接管这条消息？":"取消这条消息？");
     LinearLayout details=a.box(true);
     a.add(details,a.txt(item.optString("text"),15,a.INK,false),-1,-2);a.gap(details,14);
     a.add(details,a.txt(j==0?"以管理员身份继续。全部接管后队列将恢复，空闲时会自动发送。":"其他消息仍保留。",14,a.GREY,false),-1,-2);
     a.add(details,a.button(j==0?"接管并继续":"确认取消消息",0,j==0?a.BLUE:a.ui.danger,()->{
      verify.dismiss();if(pane.live())job(pane,data,j==0?"take":"drop",item.optString("key"),0,"");
     }),-1,48);
     a.add(details,a.button("返回",0,a.GREY,verify::dismiss),-1,48);
     verify.showBody(details,true);
    });
   });
   return;
  }
  ArrayList<String> names=new ArrayList<>();names.add(paused?"核对记录并恢复队列":"暂停队列");names.add("将输入框文字加入队列");names.add("本机草稿箱");
  for(int i=0;i<arr.length();i++)names.add("排队消息 "+(i+1)+(arr.optJSONObject(i).optInt("fileCount")>0?" · 附件 "+arr.optJSONObject(i).optInt("fileCount"):"")+"\n"+arr.optJSONObject(i).optString("text"));
  pane.rows("电脑队列 · "+arr.length()+" 项  "+(arr.length()>1?"长按拖动排序 ":"")+data.optString("reason"),names.toArray(new String[0]),false,i->{
   if(i==0){if(arr.length()==0){a.toast("队列为空");return;}if(paused)w.confirm("请确认上轮记录。恢复后若任务已结束，队首会立即发送。",()->job(pane,data,"resume","",0,""));else job(pane,data,"pause","",0,"");return;}
   if(i==1){enqueue(pane);return;}if(i==2){w.queue(pane,()->jobs(pane,data));return;}
   int pos=i-3;JSONObject entry=arr.optJSONObject(pos);String key=entry.optString("key");
   pane.options(i,new String[]{"修改","置顶","上移","下移","移除"},j->{
    if(j==0)w.input("编辑待发文字",entry.optString("text"),s->job(pane,data,"edit",key,pos,s));
    else job(pane,data,j==4?"drop":"move",key,j==1?0:Math.min(arr.length()-1,Math.max(0,pos+(j==2?-1:1))),"");
   });
  });
  if(arr.length()==0)pane.page.rows.getChildAt(0).setVisibility(View.GONE);
  if(arr.length()>1&&sheet!=null&&sheet.isShowing()){
   for(int j=0;j<arr.length();j++){
    int dest=j;View row=pane.page.rows.getChildAt(j+3);if(row==null)continue;
    row.setOnLongClickListener(v->v.startDragAndDrop(ClipData.newPlainText("Queue",""),new View.DragShadowBuilder(v),dest,0));
    row.setOnDragListener((v,e)->{
     if(!(e.getLocalState() instanceof Integer))return false;
     if(e.getAction()==DragEvent.ACTION_DRAG_ENTERED)v.setAlpha(.45f);
     if(e.getAction()==DragEvent.ACTION_DRAG_EXITED||e.getAction()==DragEvent.ACTION_DRAG_ENDED)v.setAlpha(1);
     if(e.getAction()==DragEvent.ACTION_DROP){
      int from=(Integer)e.getLocalState();if(from!=dest){job(pane,data,"move",arr.optJSONObject(from).optString("key"),dest,"");}
     }return true;
    });
   }
  }
 }
 void job(ContentPane pane,JSONObject data,String op,String key,int index,String text){
  w.api("/queue",obj("id",a.thread,"turn",a.turn,"op",op,"key",key,"index",index,"text",text,"revision",data.optInt("revision")),r->jobs(pane,r));
 }
 void execution(){
  boolean running="running".equals(a.activity);
  Menu actions=new Menu(this,"执行详情");
  actions.add("clock>","执行时间线",()->timeline(0));
  JSONObject card=last==null?null:last.optJSONObject("card");
  JSONArray changes=card==null?null:card.optJSONArray("changes");
  if(changes!=null&&changes.length()>0)actions.add("file>","文件变更",()->{
   StringBuilder summary=new StringBuilder();
   for(int i=0;i<changes.length();i++){
    JSONObject f=changes.optJSONObject(i);
    summary.append(f.optString("name")).append("   +").append(f.optInt("plus")).append("  −").append(f.optInt("minus")).append("\n");
   }
   new Prompt(a).setTitle("文件变更").setMessage(summary.toString()).setNegativeButton("返回",null).show();
  });
  if(!a.mobile.readonly)actions.add("tasks>","子代理进度",()->new NativeTools(a).open("agents"));
  if(!a.mobile.readonly)actions.add("queue>","排队消息",this::jobs);
  if(!a.tablet.split()||a.sidebar==null)actions.add("tasks>","任务中心",this::hub);
  if(running&&!a.mobile.readonly)actions.add("|stop","停止当前轮次",()->{if("running".equals(a.activity))w.stop();else a.toast("当前没有运行中的任务");});
  actions.show();
 }
 void timeline(long before){
  new Steps().load(before);
 }
 final class Steps {
  final ContentPane pane=new ContentPane(a,"执行时间线");
  final ArrayList<JSONObject> steps=new ArrayList<>();
  boolean loading;
  void load(long before){
  if(loading||!pane.live())return;
  loading=true;
  w.api("/tasks",obj("id",a.thread,"before",before,"compact",true),r->{
   loading=false;
   if(!pane.live())return;
   JSONArray rows=r.optJSONArray("steps");
   int y=before==0?0:((ScrollView)pane.page.rows.getParent()).getScrollY();
   if(before==0)steps.clear();
   for(int i=0;i<rows.length();i++)steps.add(rows.optJSONObject(i));
   ArrayList<String> names=new ArrayList<>();names.add("刷新最新进度");
   for(JSONObject x:steps)names.add(summary(x));
   if(rows.length()==30)names.add("更早步骤");
   if(!pane.live())return;
   pane.metadata(String.format(java.util.Locale.US,"累计 %,d tokens",r.optLong("tokens")));
   pane.rows("执行时间线",names.toArray(new String[0]),false,i->{
    if(i==0)load(0);else if(i>steps.size())load(steps.get(steps.size()-1).optLong("pos"));else step(steps.get(i-1),0);
   });
   ScrollView list=(ScrollView)pane.page.rows.getParent();
   list.post(()->list.scrollTo(0,y));
  },()->{loading=false;if(!pane.live())return;if(steps.isEmpty())pane.failed();else a.toast("加载失败，请重试");});
  }
 }
 void step(JSONObject x,int offset){
  if(x.optBoolean("deferred")){
   long pos=x.optLong("pos");
   w.api("/tasks",obj("id",a.thread,"before",pos+1,"detail",true),r->{
    JSONArray list=r.optJSONArray("steps");JSONObject full=list==null?null:list.optJSONObject(0);
    if(full!=null&&full.optLong("pos")==pos&&!full.optBoolean("deferred"))step(full,0);
    else a.toast("这条工具结果已变化，请刷新");
   });
   return;
  }
  JSONArray assets=x.optJSONArray("assets");
  if(offset==0&&assets!=null&&assets.length()>0){
   String id=a.thread;
   String[] names=new String[assets.length()+1];names[0]="查看完整工具结果";
   for(int i=1;i<names.length;i++)names[i]=assets.optJSONObject(i-1).optString("name");
   menu("工具输出",names,i->{
    if(!a.thread.equals(id))return;
    if(i==0){stepText(x,0);return;}
    JSONObject part=assets.optJSONObject(i-1);
    a.media.fetch("/media",obj("id",id,"pos",x.optLong("pos"),"tool",part.optInt("index"),"name",names[i],"size",part.optLong("size")),names[i],true);
   });
  }else stepText(x,offset);
 }
 void stepText(JSONObject x,int offset){
  boolean command="commandExecution".equals(x.optString("type"));
  String title=x.optString("title"),body=x.optString("body");
  if(command&&offset==0)body=title+"\n\n"+body;
  a.files.document(command?"命令与输出":title,body,"fileChange".equals(x.optString("type")),x.optBoolean("cut")?()->w.api("/tasks",obj("id",a.thread,"before",x.optLong("pos")+1,"offset",offset+65536),r->{JSONObject next=r.optJSONArray("steps").optJSONObject(0);if(next!=null)step(next,offset+65536);}):null);
 }
 void tools(){
  boolean fresh=a.thread.startsWith("new:");
  Menu items=new Menu(this,"工具");
  if(!fresh)items.add("image>","会话媒体",a.mobile::files);
  items.add("clock>","草稿历史",a.handoff::menu);
  if(!a.mobile.readonly)items.add("tools>","快捷指令",a.mobile::commands);
  if(!fresh)items.add("|folder>","项目文件",()->new FileBrowser(a));
  if(!fresh)items.add("file>","Git 变更",()->FileBrowser.git(a));
  if(a.files.shared!=null)items.add("share","接收的分享",a.files::applyShare);
  items.show();
 }
 static final class Menu {
  final Studio studio;
  final String title;
  final ArrayList<String> labels=new ArrayList<>(),icons=new ArrayList<>();
  final ArrayList<Runnable> actions=new ArrayList<>();
  final java.util.Map<Integer,java.util.function.Consumer<LinearLayout>> controls=new java.util.HashMap<>();
  Menu control(String key,java.util.function.Consumer<LinearLayout> draw){
   controls.put(labels.size(),draw);return add(key,"",()->{});
  }
  Menu(Studio studio,String title){this.studio=studio;this.title=title;}
  Menu add(String icon,String label,Runnable action){
   icons.add(icon);labels.add(label);actions.add(action);return this;
  }
  void show(){ActionSheet.open(studio,title,labels.toArray(new String[0]),i->actions.get(i).run(),String.join(" ",icons),null,this);}
 }
 void actions(String s,boolean user,long pos){
  if(a.mobile.viewOnly){
   ActionSheet.open(this,"消息",new String[]{"复制原文","选择文本","分享文本"},i->{
    if(i==0)a.copyText(s);else if(i==1)a.timeline.select(s);else a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,s),"分享"));
   },"copy select share");return;
  }
  String[] labels={"复制原文","复制纯文本","选择文本","引用",user?"编辑为新消息":"以新指令请求重答","分享文本","从本轮结束处创建分支"};
  ActionSheet.open(this,"消息",a.mobile.readonly?Arrays.copyOf(labels,6):labels,i->{
   if(i==6)a.mobile.action("fork",pos,"");
   if(i==0)a.copyText(s);if(i==1)a.copyText(s.replaceAll("(?m)^#{1,6} |\\*\\*|__","").replaceAll("\\[([^\\]]+)\\]\\([^)]+\\)","$1"));if(i==2)a.timeline.select(s);
   if(i==3){quote(s);a.editor.requestFocus();a.getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(a.editor,1);}
   if(i==4)w.insert(user?s:"请重新回答以下内容所对应的问题：\n"+s.substring(0,Math.min(3000,s.length())));
   if(i==5)a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,s),"分享"));
  },"copy file select quote edit share |branch",new String[]{"复制","纯文本","选择","引用"});
 }
 void more(JSONObject m,int offset){
  w.api("/text",obj("id",a.thread,"pos",m.optLong("pos"),"offset",offset),r->a.files.document("消息续页",r.optString("text"),false,r.optInt("total")>offset+65000?()->more(m,offset+65000):null));
 }
 void remember(){
  if(a.timeline==null||a.thread.isEmpty()||a.timeline.rows.isEmpty())return;
  String k="read:"+a.thread;
  if(a.timeline.stick){w.put(k,"");return;}
  for(Map.Entry<Long,View> e:a.timeline.rows.entrySet())if(e.getValue().getBottom()>a.scroll.getScrollY()){
   w.put(k,e.getKey()+":"+(a.scroll.getScrollY()-e.getValue().getTop()));return;
  }
 }
 void restore(){
  if(a.timeline==null)return;
  try{String[] p=w.get("read:"+a.thread).split(":");if(p.length!=2)return;w.target=Long.parseLong(p[0]);w.offset=Integer.parseInt(p[1]);}catch(Exception ignored){}
 }
}
