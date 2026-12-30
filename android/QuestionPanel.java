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
 final ScrollView sc;
 final LinearLayout content;
 JSONObject form;
 JSONArray rows;
 String[] answers,custom;
 int index;
 boolean posting;
 long nextTap;
 String finished="";
 QuestionPanel(Main a){
  this.a=a;
  banner=a.box(true);banner.setBackground(a.ui.border(a.ui.panel,a.ui.line,18));
  banner.setVisibility(View.GONE);
  sc=new ScrollView(a){
   @Override protected void onMeasure(int width,int height){
    int limit=Math.round(MeasureSpec.getSize(height)*.42f);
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
  form=null;banner.setVisibility(View.GONE);
  setText(draft);draft=null;a.composer.hint();a.composer.state();
 }
 void update(JSONObject data){
  JSONObject f=data.optJSONObject("form");
  JSONArray qs=f==null?null:f.optJSONArray("questions");
  if(qs==null||qs.length()==0||finished.equals(f.optString("key"))||!"input".equals(a.activity)||!f.optString("turn").equals(a.turn)){
   unavailable();return;
  }
  if(form!=null&&form.optString("key").equals(f.optString("key")))return;
  unavailable();draft=a.editor.getText().toString();
  banner.setVisibility(View.VISIBLE);
  form=f;rows=qs;index=0;posting=false;nextTap=0;
  answers=new String[rows.length()];custom=new String[rows.length()];
  Arrays.fill(answers,"");Arrays.fill(custom,"");
  setText("");draw();
 }
 void go(int i){
  custom[index]=a.editor.getText().toString();index=i;
  setText(custom[i]);draw();
 }
 void sendText(){
  if(customAllowed())choose(a.editor,a.editor.getText().toString());
 }
 boolean ready(View v){
  return !posting&&a.resumed&&a.questions==this&&form!=null&&v.isShown()&&"input".equals(a.activity)&&form.optString("turn").equals(a.turn)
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
  TextView state=a.txt(posting?"正在发送…":title,13,a.BLUE,true);
  a.fill(head,state);
  if(!posting&&i>0){
   TextView prev=a.button("上一题",0,a.BLUE,()->{if(!posting&&index==i){go(index-1);}});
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
   card.setOnClickListener(v->choose(v,label));card.setEnabled(!posting);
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
  posting=true;draw();
  a.io.execute(()->{
   String error=null;boolean conflict=false;
   try{
    JSONObject r=link.post("/answer",new JSONObject().put("id",id).put("key",key).put("turn",turn).put("answers",values));
    if(!r.optBoolean("resolved"))error="请核对电脑端处理结果";
   }catch(Exception e){conflict="HTTP409".equals(e.getMessage());error=conflict?"问题状态已变化，正在刷新":"未确认提交，请先核对会话记录";}
   String msg=error;boolean reload=conflict;
   a.h.post(()->{
    if(a.questions!=this)return;
    if(msg==null)finished=key;
    if(form!=null&&key.equals(form.optString("key"))){
     posting=false;
     if(msg==null||reload)unavailable();
     else draw();
     if(msg!=null)a.toast(msg);
    }
    a.etag="";a.refresh();
   });
  });
 }
}
