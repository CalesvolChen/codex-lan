package lan.codex.mobile;

import android.os.SystemClock;
import android.text.*;
import android.view.*;

import android.widget.*;
import org.json.*;
import java.util.Arrays;

// In the chat layout, above the existing composer. Keep normal and answer drafts separate.
final class QuestionPanel {
 final Main a;
 final LinearLayout banner;
 VoicePanel listening;
 int questionLimit;
 void limit(int height){
  if(height==questionLimit)return;
  questionLimit=height;
  // Parent specs can stay unchanged when the IME moves or the voice panel opens.
  sc.forceLayout();banner.forceLayout();
 }
 final ScrollView sc;
 final LinearLayout content;
 JSONObject form;
 JSONArray rows;
 String[] answers,custom;
 int index;
 boolean posting,offline,uncertain;
 final String storage;
 String savedKey="";
 final Runnable persistLater=this::persist;
 void changed(){
  if(form==null||a.composer.insertingDictation)return;
  a.h.removeCallbacks(persistLater);a.h.postDelayed(persistLater,350);
 }
 void persist(){
  a.h.removeCallbacks(persistLater);
  if(form==null||a.questions!=this||a.editor==null)return;
  custom[index]=a.editor.getText().toString();
  savedKey=form.optString("key");
  a.ws.put(storage,Workspace.obj("key",savedKey,"index",index,"answers",new JSONArray(Arrays.asList(answers)),
   "custom",new JSONArray(Arrays.asList(custom)),"uncertain",posting||uncertain).toString());
 }
 void forget(){
  a.h.removeCallbacks(persistLater);savedKey="";a.prefs.edit().remove(storage).apply();
 }
 void restore(){
  try{
   JSONObject saved=new JSONObject(a.ws.get(storage));
   JSONArray values=saved.getJSONArray("answers"),texts=saved.getJSONArray("custom");
   if(!AnswerState.restore(form.optString("key"),saved.getString("key"),rows.length(),values.length(),texts.length()))return;
   index=Math.min(rows.length()-1,Math.max(0,saved.optInt("index")));
   for(int i=0;i<rows.length();i++){answers[i]=values.optString(i);custom[i]=texts.optString(i);}
   uncertain=saved.optBoolean("uncertain");
  }catch(JSONException ignored){}
 }
 void disconnected(){
  if(form==null||offline)return;
  offline=true;persist();draw();
 }
 long nextTap;
 String finished="";
 QuestionPanel(Main a){
  this.a=a;storage="answerDraft:"+a.thread;
  try{savedKey=new JSONObject(a.ws.get(storage)).optString("key");}catch(JSONException ignored){}
  banner=a.box(true);banner.setBackground(a.ui.border(a.ui.panel,a.ui.line,18));
  banner.setVisibility(View.GONE);
  sc=new ScrollView(a){
   @Override protected void onMeasure(int width,int height){
    int limit=questionLimit>0?questionLimit:Math.round(MeasureSpec.getSize(height)*.42f);
    if(limit>0)height=MeasureSpec.makeMeasureSpec(limit,MeasureSpec.AT_MOST);
    super.onMeasure(width,height);
   }
  };
  content=a.box(true);a.pad(content,12,10);sc.addView(content,-1,-2);
  a.add(banner,sc,-1,-2);
  LinearLayout.LayoutParams lp=a.ui.inset(-2,12,4);lp.bottomMargin=a.dp(4);a.root.addView(banner,lp);
 }
 String draft;
 boolean customAllowed(){return form!=null&&rows.optJSONObject(index).optBoolean("custom");}
 boolean last(){return index+1==rows.length();}
 String context(){return form==null?"":form.optString("key")+":"+index;}
 void setText(String s){
  a.composer.insertingDictation=true;
  try{a.editor.setText(s);a.editor.setSelection(s.length());}
  finally{a.composer.insertingDictation=false;}
 }
 void unavailable(){
  if(form==null)return;
  custom[index]=a.editor.getText().toString();
  if(listening!=null)listening.session.cancel();
  form=null;banner.setVisibility(View.GONE);
  setText(draft);draft=null;a.composer.hint();a.composer.state();
 }
 void update(JSONObject data){
  JSONObject receipt=data.optJSONObject("answerReceipt");
  if(receipt!=null&&receipt.optString("key").equals(savedKey)){
   String status=receipt.optString("status");
   finished=savedKey;forget();unavailable();
   a.toast("mine".equals(status)?"电脑已收到本机回答":"other".equals(status)?"已在其他设备回答":"问题已处理");
  }
  JSONObject f=data.optJSONObject("form");
  JSONArray qs=f==null?null:f.optJSONArray("questions");
  AnswerState.Action action=AnswerState.refresh(form==null?null:form.optString("key"),form==null?"":form.optString("turn"),
   qs==null||qs.length()==0?"":f.optString("key"),f==null?"":f.optString("turn"),a.turn,a.activity,
   data.optBoolean("live"),data.optBoolean("readonly"),finished);
  if(action==AnswerState.Action.PAUSE){disconnected();return;}
  if(action==AnswerState.Action.CLOSE){
   if(data.optBoolean("live")&&!savedKey.isEmpty()&&!"approval".equals(a.activity)&&!"input".equals(a.activity)){
    if(uncertain&&!posting)a.toast("问题已关闭，未找到本机回执，请核对会话");
    forget();
   }else persist();
   unavailable();return;
  }
  if(action==AnswerState.Action.KEEP){
   if(offline){offline=false;draw();}
   return;
  }
  unavailable();draft=a.editor.getText().toString();
  banner.setVisibility(View.VISIBLE);
  form=f;rows=qs;index=0;offline=uncertain=posting=false;nextTap=0;
  answers=new String[rows.length()];custom=new String[rows.length()];
  Arrays.fill(answers,"");Arrays.fill(custom,"");
  restore();setText(custom[index]);persist();draw();
 }
 void go(int i){
  custom[index]=a.editor.getText().toString();index=i;
  setText(custom[i]);persist();draw();
 }
 void sendText(){
  if(customAllowed())choose(a.editor,a.editor.getText().toString());
 }
 boolean ready(View v){
  return listening==null&&!offline&&!posting&&a.resumed&&a.questions==this&&form!=null&&v.isShown()&&"input".equals(a.activity)&&form.optString("turn").equals(a.turn)
   &&!a.ws.locked&&SystemClock.uptimeMillis()>=nextTap;
 }
 void choose(View v,String value){
  if(!ready(v))return;
  String s=value.trim();
  if(s.isEmpty())return;
  if(s.length()>8000){a.toast("每题最多 8000 字");return;}
  answers[index]=s;
  if(index+1<rows.length()){
   nextTap=SystemClock.uptimeMillis()+300;
   go(index+1);
  }else if(uncertain){
   String key=form.optString("key");
   a.ws.confirm("上次提交结果未确认，请先核对会话。确定再次提交？",()->{
    if(form!=null&&key.equals(form.optString("key"))&&!offline&&!posting&&a.questions==this)submit();
   });
  }else submit();
 }
 void draw(){
  if(content.hasFocus())a.hide();
  content.removeAllViews();sc.scrollTo(0,0);
  int i=index;
  boolean last=i+1==rows.length();
  JSONObject q=rows.optJSONObject(i);
  JSONArray options=q.optJSONArray("options");
  int count=options==null?0:options.length();
  LinearLayout head=a.box(false);
  String title=rows.length()==1?"待回复":"待回复  "+(i+1)+" / "+rows.length();
  TextView state=a.txt(offline?"连接中断 · 回答已暂存":posting?"正在发送…":uncertain?"未确认送达 · 请核对会话":title,13,a.BLUE,true);
  a.fill(head,state);
  if(!posting&&i>0){
   TextView prev=a.button("上一题",0,a.BLUE,()->{if(listening==null&&!posting&&index==i){go(index-1);}});
   prev.setTextSize(13);a.add(head,prev,72,36);
  }
  a.add(content,head,-1,i>0?36:24);
  TextView question=a.txt(q.optString("title"),15,a.INK,true);
  a.pad(question,0,5);a.add(content,question,-1,-2);
  for(int n=0;n<count;n++){
   JSONObject option=options.optJSONObject(n);String label=option.optString("label");
   boolean selected=label.equals(answers[i]);
   LinearLayout card=a.box(true);a.pad(card,12,9);card.setMinimumHeight(a.dp(46));
   card.setGravity(Gravity.CENTER_VERTICAL);
   card.setBackground(selected?a.ui.border(a.ui.shade(a.BLUE),a.BLUE,12):a.ui.touch(a.LIGHT,12));
   TextView choice=a.txt(label,14,selected?a.BLUE:a.INK,true);
   a.ui.trail(choice,selected?"check":last?"send":"right",a.BLUE,16);
   a.add(card,choice,-1,-2);
   String desc=option.optString("description");
   if(!desc.isEmpty()){a.gap(card,3);card.addView(a.txt(desc,13,a.GREY,false));}
   card.setSelected(selected);card.setFocusable(true);card.setFilterTouchesWhenObscured(true);
   card.setOnClickListener(v->choose(v,label));card.setEnabled(!posting&&!offline);
   a.gap(content,5);a.add(content,card,-1,-2);
  }
  a.composer.hint();a.composer.state();
 }
 void submit(){
  JSONArray values=new JSONArray();int length=0;
  for(String answer:answers){
   if(answer.isEmpty())return;
   if((length+=answer.length())>12000){a.toast("回答合计最多 12000 字");return;}
   values.put(answer);
  }
  String key=form.optString("key"),turn=form.optString("turn"),id=a.thread;Link link=a.link;
  posting=true;persist();draw();
  a.io.execute(()->{
   String error=null;boolean conflict=false,busy=false;
   try{
    JSONObject r=link.post("/answer",new JSONObject().put("id",id).put("key",key).put("turn",turn).put("answers",values));
    if(!r.optBoolean("resolved"))error="请核对电脑端处理结果";
   }catch(Exception e){
    conflict="HTTP409".equals(e.getMessage());busy="HTTP423".equals(e.getMessage());
    error=conflict?"问题已变化，正在核对回执":busy?"正在处理其他操作，回答已暂存":"未确认提交，请先核对会话记录";
   }
   String msg=error;boolean reload=conflict,unknown=!conflict&&!busy;
   a.h.post(()->{
    if(a.questions!=this)return;
    if(msg==null)finished=key;
    if(form!=null&&key.equals(form.optString("key"))){
     posting=false;
     if(msg==null){forget();unavailable();a.toast("电脑已收到回答");}
     else{uncertain=unknown;offline=reload;persist();draw();}
     if(msg!=null)a.toast(msg);
    }
    a.etag="";a.signal();
   });
  });
 }
}
