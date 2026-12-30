package lan.codex.mobile;
import android.view.*;
import android.widget.*;
import static lan.codex.mobile.Main.*;

final class VoicePanel {
 final Dictation session;
 final Main a;
 final Panel panel;
 final TextView label,note;
 final DictationMode modes;
 final ImageView mic;
 boolean holding,discard;
 float start;
 VoicePanel(Dictation d){
  session=d;a=d.a;panel=new Panel(a,"Codex 听写");panel.setOnDismissListener(x->d.cancel());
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
  LinearLayout b=a.box(true);b.setGravity(Gravity.CENTER_HORIZONTAL);a.pad(b,12,16);
  a.add(b,mic,114,114);a.gap(b,18);b.addView(label);a.gap(b,7);b.addView(note);
  a.gap(b,18);
  a.add(b,modes,-1,-2);
  update();panel.showBody(b,true);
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
