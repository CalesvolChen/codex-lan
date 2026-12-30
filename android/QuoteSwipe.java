package lan.codex.mobile;

import android.animation.*;
import android.view.*;
import android.widget.*;
import org.json.*;

// One gesture owns the pointer through release, even if the user reverses direction.
final class QuoteSwipe {
 final Timeline timeline;
 final Main a;
 final ImageView icon;
 final int slop,threshold;
 final int[] location=new int[2];
 View row;
 float startX,startY,distance;
 boolean dragging,armed,ticked;
 ValueAnimator spring;

 QuoteSwipe(Timeline timeline,FrameLayout viewport){
  this.timeline=timeline;a=timeline.a;
  slop=ViewConfiguration.get(a).getScaledTouchSlop();threshold=a.dp(64);
  icon=a.ui.glyph("quote",a.INK,19);
  icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
  icon.setVisibility(View.INVISIBLE);
  FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(a.dp(36),a.dp(36),Gravity.RIGHT|Gravity.TOP);
  lp.rightMargin=a.dp(16);viewport.addView(icon,lp);
  style(false);
 }
 void style(boolean ready){
  armed=ready;
  icon.setBackground(a.bg(ready?a.INK:a.LIGHT,18));
  icon.setImageDrawable(a.ui.icon("quote",ready?a.WHITE:a.GREY,19));
 }
 void reset(){
  if(spring!=null){spring.removeAllListeners();spring.cancel();spring=null;}
  if(row!=null)row.setTranslationX(0);
  row=null;dragging=ticked=false;icon.setVisibility(View.INVISIBLE);
  if(armed)style(false);
 }
 boolean handle(MotionEvent event){
  int action=event.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN){
   reset();startX=event.getRawX();startY=event.getRawY();
   timeline.body.getLocationOnScreen(location);
   float y=startY-location[1];
   for(View candidate:timeline.rows.values()){
    if(candidate.getTop()>y)break;
    if(!(candidate instanceof Space)&&y<candidate.getBottom()){row=candidate;break;}
   }
   return false;
  }
  if(row==null||spring!=null)return false;
  if(action==MotionEvent.ACTION_CANCEL||event.getPointerCount()>1||a.ws.locked||!row.isAttachedToWindow()){
   boolean consumed=dragging;
   if(dragging&&row.isAttachedToWindow())rebound();else reset();
   return consumed;
  }
  float dx=startX-event.getRawX(),dy=Math.abs(event.getRawY()-startY);
  if(!dragging){
   if(action!=MotionEvent.ACTION_MOVE||event.getEventTime()-event.getDownTime()>ViewConfiguration.getLongPressTimeout()){
    row=null;return false;
   }
   if(dx<=slop||dx<dy*1.4f)return false;
   dragging=true;
   row.animate().cancel();row.setAlpha(1f);row.setTranslationY(0);
   timeline.scroll.getLocationOnScreen(location);
   float center=startY-location[1];
   if(row.getHeight()<a.dp(140))center=row.getTop()+row.getHeight()/2f-timeline.scroll.getScrollY();
   icon.setTranslationY(Math.max(a.dp(4),Math.min(timeline.scroll.getHeight()-a.dp(40),center-a.dp(18))));
   icon.setVisibility(View.VISIBLE);
  }
  float travel=Math.max(0,dx-slop);
  boolean ready=travel>=threshold;
  if(ready!=armed)style(ready);
  if(ready&&!ticked){
   ticked=true;row.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
  }
  // Soften the pull past the trigger and keep long messages on screen.
  float excess=Math.max(0,travel-threshold);
  move(Math.min(travel,threshold)+a.dp(24)*excess/(excess+a.dp(60)));
  if(action==MotionEvent.ACTION_UP){
   if(ready){
    try{
     String text=new JSONObject((String)row.getTag()).optString("text");
     if(!text.isEmpty()){a.studio.quote(text);a.editor.requestFocus();}
    }catch(JSONException ignored){}
   }
   rebound();
  }
  return true;
 }
 void move(float value){
  distance=value;row.setTranslationX(-value);
  float progress=Math.min(1,value/threshold);
  icon.setAlpha(progress*progress);
  icon.setTranslationX((1-progress)*a.dp(21));
  float scale=.6f+progress*.4f;
  icon.setScaleX(scale);icon.setScaleY(scale);
 }
 void rebound(){
  dragging=false;
  if(distance<=0||!ValueAnimator.areAnimatorsEnabled()){reset();return;}
  spring=ValueAnimator.ofFloat(distance,0);spring.setDuration(235);
  spring.setInterpolator(new android.view.animation.PathInterpolator(.17f,.82f,.24f,1));
  spring.addUpdateListener(v->move((float)v.getAnimatedValue()));
  spring.addListener(new AnimatorListenerAdapter(){
   public void onAnimationEnd(Animator animation){spring=null;reset();}
  });
  spring.start();
 }
}
