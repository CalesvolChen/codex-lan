package lan.codex.mobile;
import android.view.*;
import android.widget.*;
import static lan.codex.mobile.Main.*;

final class VoicePanel {
 final Dictation session;
 final Main a;
 final Panel panel;
 final QuestionPanel question;
 ScrollView dock;
 final TextView label,note;
 final DictationMode modes;
 final ImageView mic;
 boolean holding,discard;
 float start;
 VoicePanel(Dictation d){
  session=d;a=d.a;
  question=d.owner.answering()&&a.questions.customAllowed()?a.questions:null;
  panel=new Panel(a,"Codex 听写");panel.setOnDismissListener(x->d.cancel());
  label=a.ui.center("",17,INK);note=a.ui.center("",13,GREY);
  modes=new DictationMode(d);
  label.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
  mic=a.ui.action("mic","按住说话，松开转写",48,WHITE,()->{
   if(holding)finish(false);else press();
  });
  mic.setOnTouchListener((v,e)->{
   switch(e.getActionMasked()){
    case MotionEvent.ACTION_DOWN:
     if(d.uploading||d.phase==Dictation.Phase.STOPPING)return true;
     v.getParent().requestDisallowInterceptTouchEvent(true);start=e.getRawY();press();break;
    case MotionEvent.ACTION_MOVE:
     boolean up=start-e.getRawY()>a.dp(70);
     if(holding&&up!=discard){discard=up;update();}break;
    case MotionEvent.ACTION_UP:finish(discard);break;
    case MotionEvent.ACTION_CANCEL:finish(true);break;
   }
   return true;
  });
 }
 void press(){
  if(holding||session.uploading||session.phase==Dictation.Phase.STOPPING)return;
  holding=true;discard=false;mic.performHapticFeedback(1);session.capture();
 }
 void finish(boolean drop){
  if(!holding)return;
  holding=false;discard=false;session.finish(drop);
 }
 void show(){
  boolean compact=question!=null&&a.getResources().getConfiguration().screenHeightDp<780;
  int size=compact?78:114,gap=compact?6:18;
  LinearLayout b=a.box(true);b.setGravity(Gravity.CENTER_HORIZONTAL);a.pad(b,12,compact?4:16);
  a.add(b,mic,size,size);a.gap(b,gap);b.addView(label);a.gap(b,compact?2:7);b.addView(note);
  a.gap(b,gap);
  a.add(b,modes,-1,-2);
  update();
  if(question==null){panel.showBody(b,true);return;}
  // Occupy the composer slot. The live question remains in its own scroll view.
  panel.close.setVisibility(View.VISIBLE);
  panel.close.setOnClickListener(v->session.cancel());
  panel.box.addView(b);
  dock=new ScrollView(a);
  panel.box.setBackground(null);
  dock.setBackground(a.ui.border(a.ui.panel,a.ui.line,24));dock.setElevation(a.dp(4));
  dock.setClipToOutline(true);dock.setVerticalScrollBarEnabled(false);
  dock.addView(panel.box,-1,-2);
  LinearLayout.LayoutParams lp=a.ui.inset(-2,12,4);lp.bottomMargin=a.dp(12);
  a.root.addView(dock,lp);
  question.listening=this;
  a.root.requestFocus();session.owner.state();a.ui.intro(dock,0,8);
 }
 // The header, question and voice controls share the chat column. Reserve space
 // for the controls first and give long questions all remaining scrollable room.
 void reserve(int width,int height){
  int room=height;
  for(int i=0;i<a.root.getChildCount();i++){
   View child=a.root.getChildAt(i);
   if(child.getVisibility()==View.GONE||child==a.scroll)continue;
   LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)child.getLayoutParams();
   room-=lp.topMargin+lp.bottomMargin;
   if(child==question.banner||child==dock)continue;
   if(lp.height>=0)room-=lp.height;
   else{
    child.measure(View.MeasureSpec.makeMeasureSpec(Math.max(1,width-lp.leftMargin-lp.rightMargin),View.MeasureSpec.EXACTLY),
     View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.AT_MOST));
    room-=child.getMeasuredHeight();
   }
  }
  LinearLayout.LayoutParams voice=(LinearLayout.LayoutParams)dock.getLayoutParams();
  width-=voice.leftMargin+voice.rightMargin;
  int cap=Math.max(1,Math.round(room*.62f));
  dock.measure(View.MeasureSpec.makeMeasureSpec(Math.max(1,width),View.MeasureSpec.EXACTLY),
    View.MeasureSpec.makeMeasureSpec(cap,View.MeasureSpec.AT_MOST));
  voice.height=dock.getMeasuredHeight();
  question.limit(Math.max(1,room-voice.height));
 }
 boolean showing(){
  return question==null?panel.isShowing():question.listening==this&&dock.isShown()&&a.hasWindowFocus();
 }
 void dismiss(){
  if(question==null){if(panel.isShowing())panel.dismiss();return;}
  if(question.listening!=this)return;
  question.listening=null;question.limit(0);
  a.root.removeView(dock);session.owner.state();
 }
 boolean contains(View v,MotionEvent event){
  android.graphics.Rect r=new android.graphics.Rect();
  return v.getGlobalVisibleRect(r)&&r.contains((int)event.getX(),(int)event.getY());
 }
 boolean outside(MotionEvent e){
  return !contains(dock,e)&&!contains(question.banner,e);
 }
 String releaseLabel(){
  if(!session.sendOnRelease)return "松开转文字";
  if("running".equals(session.capturedActivity)){
   switch(a.ws.followUp()){
    case ASK:return "松开识别后选择发送方式";
    case QUEUE:return "松开识别并排队";
    default:return "松开识别并追加";
   }
  }
  return "松开识别并发送";
 }
 void update(){
  boolean sending=session.uploading;
  boolean idle=!holding&&session.phase==Dictation.Phase.IDLE;
  boolean allowed=idle?session.eligible():session.sendOnRelease;
  boolean direct=idle?session.direct&&allowed:session.sendOnRelease;
  modes.sync(direct,idle,allowed);
  mic.setContentDescription(direct?"按住说话，识别后发送":"按住说话，识别后填入输入框");
  mic.setBackground(a.bg(discard?a.ui.danger:holding?a.BLUE:sending?GREY:INK,60));
  mic.setImageDrawable(a.ui.icon(sending?"transcript":"mic",WHITE,48));
  float scale=holding?.95f:1f;mic.animate().scaleX(scale).scaleY(scale).setDuration(125);
  label.setTextColor(discard?a.ui.danger:INK);
  label.setText(sending?"正在识别…":holding?discard?"松开取消":releaseLabel():session.error.isEmpty()?"按住说话":session.error);
  boolean hasDraft=!session.original.isEmpty()||!session.owner.files.isEmpty()||!a.studio.reference.isEmpty();
  String hint=!allowed?(hasDraft?"已有草稿、附件或引用，本次只填入输入框":"当前仅支持填入输入框"):"由 Codex 云端识别 · 上滑取消";
  if(direct&&"running".equals(a.activity))hint="云端识别后"+a.ws.followUp().label;
  note.setText(sending?direct?"关闭可取消发送":"关闭可放弃回填":holding?"上滑取消  ·  最长 60 秒":hint);
 }
}
