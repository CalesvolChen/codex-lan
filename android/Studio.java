package lan.codex.mobile;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import android.os.*;
import android.text.*;
import android.speech.tts.*;
import java.util.*;
import java.util.function.*;
import org.json.*;
import static lan.codex.mobile.Workspace.obj;

final class Studio {
 final Main a;final Workspace w;
 Dialog sheet;
 LinearLayout choices;
 String speaking="";volatile int speechAt;
 void hit(JSONArray hits,int index,String term){
  JSONObject t=hits.optJSONObject(index);if(t==null)return;
  w.open(w.row(t.optString("id")));a.timeline.explicitJump=true;w.offset=0;needle=term;w.target=t.optLong("pos");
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
 TextView model,progress,quote,receipt;
 String reference="",needle="";
 
 int scale,leading;
 TextToSpeech tts;int speechTicket;
 Studio(Main a){this.a=a;this.w=a.ws;}
 void init(){scale=a.prefs.getInt("scale",0);leading=a.prefs.getInt("leading",0);}
 void close(){if(sheet!=null)sheet.dismiss();sheet=null;}
 void detach(){
  stopClock();close();model=progress=quote=receipt=null;reference="";needle="";
 }
 void release(){speechTicket++;close();if(tts!=null){tts.stop();tts.shutdown();tts=null;}}
 void speak(String text){
  int token=++speechTicket;speaking=text;speechAt=0;
  if(tts!=null){tts.shutdown();tts=null;}
  tts=new TextToSpeech(a,code->a.h.post(()->{
   if(tts==null||token!=speechTicket)return;
   if(code!=0){a.toast("请先在系统设置中安装语音引擎");return;}
   if(tts.setLanguage(Locale.getDefault())<0){a.toast("系统未安装当前语言的朗读数据");return;}
   Set<Voice> voices=tts.getVoices();Voice selected=null;
   if(voices!=null)for(Voice v:voices)if(!v.isNetworkConnectionRequired()&&v.getLocale().getLanguage().equals(Locale.getDefault().getLanguage())){selected=v;break;}
   if(selected==null||tts.setVoice(selected)!=TextToSpeech.SUCCESS){a.toast("未找到本地语音包");return;}
   tts.setSpeechRate(a.prefs.getFloat("rate",1f));
   tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
    public void onStart(String s){if(token==speechTicket)speechAt=Integer.parseInt(s.substring(3));}
    public void onRangeStart(String s,int begin,int end,int frame){if(token==speechTicket)speechAt=Integer.parseInt(s.substring(3))+begin;}
    public void onDone(String s){if(token==speechTicket&&Integer.parseInt(s.substring(3))+2500>=text.length()){speechAt=text.length();}}
    public void onError(String s){a.h.post(()->{if(token==speechTicket){speechTicket++;a.toast("朗读失败，请检查本地语音包");}});}
   });
   for(int i=0;i<text.length();i+=2500)if(tts.speak(text.substring(i,Math.min(text.length(),i+2500)),i==0?0:1,null,"lan"+i)!=TextToSpeech.SUCCESS){speechTicket++;tts.stop();a.toast("语音引擎无法朗读");return;}
   a.toast("正在朗读 · 更多菜单中停止");
  }));
 }
 void speech(String text){
  menu("本地朗读",new String[]{"正常速度","慢速 0.8×","快速 1.3×","停止朗读","暂停 / 继续"},i->{
   if(i==4){toggleVoice();return;}
   if(i==3){speechTicket++;speaking="";if(tts!=null)tts.stop();return;}
   a.prefs.edit().putFloat("rate",new float[]{1f,.8f,1.3f}[i]).apply();speak(text);
  });
 }
 void toggleVoice(){
  if(tts==null||speaking.isEmpty()){a.toast("请先在消息菜单启动朗读");return;}
  if(tts.isSpeaking()){speechTicket++;tts.stop();a.toast("已暂停");}
  else if(speechAt<speaking.length())speak(speaking.substring(speechAt));
 }
 void menu(String title,String[] names,Consumer<Integer> pick){ActionSheet.open(this,title,names,pick,"");}
 void menu(String title,String icons,String[] names,Consumer<Integer> pick){ActionSheet.open(this,title,names,pick,icons);}
 void hub(){
  if(!a.resumed||w.locked||a.isFinishing())return;
  close();a.hide();
  if(a.sidebar!=null&&a.tablet.split()){a.sidebar.filter("tasks");return;}
  if(a.screen.equals("list")&&a.library.pager!=null){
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
  updateModel(w.row(a.thread));
  if(a.thread.startsWith("new:"))w.api("/info",obj(),r->{w.rememberModel(r);updateModel(w.row(a.thread));});
 }
 String modelLabel="";
 void updateModel(JSONObject data){
  if(model==null)return;String slug=w.get("model"+a.thread),effort=w.get("effort"+a.thread);
  if(slug.isEmpty()){slug=data.isNull("model")?"":data.optString("model");effort=data.isNull("effort")?"":data.optString("effort");}
  if(slug.isEmpty()){slug=w.get("baseModel");effort=w.get("baseEffort");}
  String shortLabel=slug.isEmpty()?"选择模型":ModelPanel.title(slug);model.setMaxWidth(a.dp(a.tablet.tablet?220:158));
  String label=shortLabel+(effort.isEmpty()?"":" · "+ModelPanel.strength(effort));
  boolean fast="1".equals(w.get("fast"+a.thread));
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
 void quote(String s){reference=s;if(a.composer!=null&&a.composer.voice!=null)a.composer.voice.refreshMode();quote.setText(s.isEmpty()?"":QuotedText.preview(s));a.ui.show(quote,!s.isEmpty());}
 String text(String draft){return reference.isEmpty()?draft:"> "+reference.replace("\n","\n> ")+"\n\n"+draft;}
 void ack(String s){
  if(receipt==null)return;TextView v=receipt;v.setText(s);a.ui.show(v,true);a.h.postDelayed(()->v.setVisibility(View.GONE),2200);
 }
 boolean canQueue(){
  return a.composer.files.isEmpty()&&!a.editor.getText().toString().matches("(?s).*【(技能|插件)·.*");
 }
 void send(){
  if(a.sending||a.composer.queueing)return;
  if(a.composer.answering()||!"running".equals(a.activity)){a.submit();return;}
  if(a.editor.length()==0&&a.composer.files.isEmpty()){w.stop();return;}
  if(a.prefs.contains("check:"+a.thread)){w.recover(a.thread);return;}
  if(a.mobile.readonly){a.toast("只读模式");return;}
  switch(w.followUp()){
   case APPEND:a.submit();break;
   case QUEUE:if(canQueue())enqueue();else chooseFollowUp();break;
   case ASK:chooseFollowUp();break;
  }
 }
 void chooseFollowUp(){
  if(a.sending||a.composer.queueing||!"running".equals(a.activity))return;
  String turn=a.turn,id=a.thread;
  boolean supported=canQueue();
  String[] names=supported?new String[]{"追加到当前轮次","排队 · 完成后自动发送","保存为草稿","修改默认方式"}:
    new String[]{"追加到当前轮次","保存为草稿","修改默认方式"};
  menu(supported?"本次发送方式":"附件或技能引用无法排队",supported?"send queue edit |tools":"send edit |tools",names,index->{
   int i=!supported&&index>0?index+1:index;
   if(i==3){w.followUpSettings();return;}
   if(!id.equals(a.thread)||!turn.equals(a.turn)||!"running".equals(a.activity)){a.toast("轮次已变化，请重新选择");return;}
   if(i==0)a.submit();if(i==1)enqueue();if(i==2){a.save();ack("已保存当前草稿");}
  });
 }
 void enqueue(){
  if(a.sending||a.composer.queueing||a.mobile.readonly)return;
  if(a.editor.getText().toString().matches("(?s).*【(技能|插件)·.*")){a.toast("技能和插件引用请直接发送");return;}
  if(!a.composer.files.isEmpty()){a.toast("自动队列只支持文字，请立即追加附件");return;}
  String draft=a.editor.getText().toString(),s=text(draft),id=a.thread,turn=a.turn;
  if(s.trim().isEmpty()||s.length()>32000){a.toast("请输入 1 至 32000 字");return;}
  final String request=UUID.randomUUID().toString();
  Composer composer=a.composer;composer.queueing=true;composer.state();
  Runnable done=()->{composer.queueing=false;composer.state();};
  w.api("/queue",obj("id",id),d->w.api("/queue",obj("id",id,"turn",turn,"op","add","request",request,"revision",d.optInt("revision"),"text",s,"model",w.get("model"+id),"fast","1".equals(w.get("fast"+id)),"effort",w.get("effort"+id)),r->{
   done.run();if(draft.equals(a.editor.getText().toString())){a.editor.setText("");quote("");a.save();}ack("电脑已接收 · 排队 "+r.optJSONArray("items").length()+" 项");a.refresh();
  },done),done);
 }
 void jobs(){w.api("/queue",obj("id",a.thread),this::jobs);}
 void jobs(JSONObject data){
  JSONArray arr=data.optJSONArray("items");boolean paused=data.optBoolean("paused");
  ArrayList<String> names=new ArrayList<>();names.add(paused?"核对记录并恢复队列":"暂停队列");names.add("将输入框文字加入队列");names.add("本机草稿箱");
  for(int i=0;i<arr.length();i++)names.add((i+1)+"   "+arr.optJSONObject(i).optString("text"));
  menu("电脑队列 · "+arr.length()+" 项  "+(arr.length()>1?"长按拖动排序 ":"")+data.optString("reason"),names.toArray(new String[0]),i->{
   if(i==0){if(arr.length()==0){a.toast("队列为空");return;}if(paused)w.confirm("请确认上轮记录。恢复后若任务已结束，队首会立即发送。",()->job(data,"resume","",0,""));else job(data,"pause","",0,"");return;}
   if(i==1){enqueue();return;}if(i==2){w.queue();return;}
   int pos=i-3;JSONObject entry=arr.optJSONObject(pos);String key=entry.optString("key");
   menu("排队消息 "+(pos+1),new String[]{"修改","置顶","上移","下移","移除"},j->{
    if(j==0)w.input("编辑待发文字",entry.optString("text"),s->job(data,"edit",key,pos,s));
    else job(data,j==4?"drop":"move",key,j==1?0:Math.min(arr.length()-1,Math.max(0,pos+(j==2?-1:1))),"");
   });
  });
  if(arr.length()>1&&sheet!=null&&sheet.isShowing()){
   Dialog dialog=sheet;
   for(int j=0;j<arr.length();j++){
    int dest=j;View row=choices.getChildAt(j+3);if(row==null)continue;
    row.setOnLongClickListener(v->v.startDragAndDrop(ClipData.newPlainText("Queue",""),new View.DragShadowBuilder(v),dest,0));
    row.setOnDragListener((v,e)->{
     if(!(e.getLocalState() instanceof Integer))return false;
     if(e.getAction()==DragEvent.ACTION_DRAG_ENTERED)v.setAlpha(.45f);
     if(e.getAction()==DragEvent.ACTION_DRAG_EXITED||e.getAction()==DragEvent.ACTION_DRAG_ENDED)v.setAlpha(1);
     if(e.getAction()==DragEvent.ACTION_DROP){
      int from=(Integer)e.getLocalState();if(from!=dest){dialog.dismiss();job(data,"move",arr.optJSONObject(from).optString("key"),dest,"");}
     }return true;
    });
   }
  }
 }
 void job(JSONObject data,String op,String key,int index,String text){
  w.api("/queue",obj("id",a.thread,"turn",a.turn,"op",op,"key",key,"index",index,"text",text,"revision",data.optInt("revision")),this::jobs);
 }
 void execution(){
  boolean running="running".equals(a.activity);
  menu("执行详情",running?"clock queue code tasks |stop":"clock queue code tasks",
   running?new String[]{"执行时间线","排队消息","审查文件变更","任务中心","停止当前任务"}
          :new String[]{"执行时间线","排队消息","审查文件变更","任务中心"},i->{
    switch(i){
     case 0:timeline(0);break;
     case 1:jobs();break;
     case 2:a.files.review();break;
     case 3:hub();break;
     case 4:if("running".equals(a.activity))w.stop();else a.toast("当前没有运行中的任务");
    }
   });
 }
 void timeline(long before){
  w.api("/tasks",obj("id",a.thread,"before",before),r->{
   JSONArray rows=r.optJSONArray("steps");ArrayList<String> names=new ArrayList<>();names.add("刷新最新进度");
   for(int i=0;i<rows.length();i++){JSONObject x=rows.optJSONObject(i);names.add(summary(x));}
   if(rows.length()==30)names.add("更早步骤");
   menu("执行时间线 · 累计 "+r.optLong("tokens")+" tokens",names.toArray(new String[0]),i->{
    if(i==0)timeline(0);else if(i>rows.length())timeline(rows.optJSONObject(29).optLong("pos"));else step(rows.optJSONObject(i-1),0);
   });
  });
 }
 void step(JSONObject x,int offset){
  boolean command="commandExecution".equals(x.optString("type"));
  String title=x.optString("title"),body=x.optString("body");
  if(command&&offset==0)body=title+"\n\n"+body;
  a.files.document(command?"命令与输出":title,body,true,x.optBoolean("cut")?()->w.api("/tasks",obj("id",a.thread,"before",x.optLong("pos")+1,"offset",offset+65536),r->{JSONObject next=r.optJSONArray("steps").optJSONObject(0);if(next!=null)step(next,offset+65536);}):null);
 }
 void tools(){
  boolean fresh=a.thread.startsWith("new:");
  menu("工具",fresh?"tools clock |more":"tools folder clock |more",
   fresh?new String[]{"快捷指令","草稿接续","更多工具"}:new String[]{"快捷指令","引用项目文件","草稿接续","更多工具"},i->{
    if(i==0)a.mobile.commands();else if(!fresh&&i==1)a.files.find();else if(i==(fresh?1:2))a.handoff.menu();else advancedTools();
   });
 }
 void advancedTools(){
  if(a.thread.startsWith("new:")){
   menu("更多工具","tasks share select volume",new String[]{"任务中心","接收的分享","阅读设置","暂停或继续朗读"},i->{
    if(i==0)hub();if(i==1)a.files.applyShare();if(i==2)type();if(i==3)toggleVoice();
   });return;
  }
  menu("更多工具","folder branch |select volume share",
   new String[]{"文件中心","会话分支","阅读设置","暂停或继续朗读","接收的分享"},i->{
    switch(i){
     case 0:a.mobile.files();break;case 1:a.mobile.branches();break;
     case 2:type();break;case 3:toggleVoice();break;case 4:a.files.applyShare();
    }
   });
 }
 void type(){
  menu("阅读设置",new String[]{"标准","舒展","大字","紧凑"},i->{a.save();a.prefs.edit().putInt("scale",new int[]{0,1,3,-1}[i]).putInt("leading",new int[]{0,3,4,-1}[i]).apply();a.recreate();});
 }
 void actions(String s,boolean user,long pos){
  ActionSheet.open(this,"消息",new String[]{"复制原文","复制纯文本","选择文本","引用",user?"编辑为新消息":"以新指令请求重答","朗读","分享文本","分支与对比"},i->{
   if(i==7){
    menu("分支与对比","branch edit chat compose",new String[]{"从本轮结束处创建分支","从本轮分支并编辑草稿","比较本轮与分支回答","在新分支重新提问"},j->{
     if(j==2){a.mobile.variants(pos);return;}
     a.mobile.branchDraft=j==3?(user?s:"请重新回答上一轮的问题，给出另一种思路。"):j==1?s:"";a.mobile.action("fork",pos,"");
    });return;
   }
   if(i==0)a.copyText(s);if(i==1)a.copyText(s.replaceAll("(?m)^#{1,6} |\\*\\*|__","").replaceAll("\\[([^\\]]+)\\]\\([^)]+\\)","$1"));if(i==2)a.timeline.select(s);
   if(i==3){quote(s);a.editor.requestFocus();a.getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(a.editor,1);}
   if(i==4)w.insert(user?s:"请重新回答以下内容所对应的问题：\n"+s.substring(0,Math.min(3000,s.length())));
   if(i==5)speech(s);if(i==6)a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,s),"分享"));
  },"copy file select quote edit volume share |branch",new String[]{"复制","纯文本","选择","引用"});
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
