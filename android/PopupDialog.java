package lan.codex.mobile;

import android.animation.*;
import android.app.Dialog;
import android.graphics.Rect;
import android.view.*;

// User-initiated cancellation can animate. Programmatic dismissals stay synchronous
// so navigation, transfers and activity teardown never wait for an animation.
class PopupDialog extends Dialog {
 private final Main owner;
 private View panel;
 private ValueAnimator transition;
 private float progress=1,dim;
 private boolean closing;
 private Rect source;
 private final int[] location=new int[2];

 PopupDialog(Main a){super(a);owner=a;}
 final boolean closing(){return closing;}
 final void reveal(View target,Rect anchor){
  panel=target;source=anchor==null?null:new Rect(anchor);
  dim=getWindow().getAttributes().dimAmount;
  if(!ValueAnimator.areAnimatorsEnabled()){show();return;}
  apply(0);show();
  panel.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
   public boolean onPreDraw(){
    panel.getViewTreeObserver().removeOnPreDrawListener(this);
    if(isShowing()&&!closing){
     pivot();animateTo(1);
    }
    return true;
   }
  });
 }
 private void pivot(){
  if(source==null)return;
  panel.getLocationOnScreen(location);
  panel.setPivotX(Math.max(0,Math.min(panel.getWidth(),source.centerX()-location[0])));
  panel.setPivotY(Math.max(0,Math.min(panel.getHeight(),source.centerY()-location[1])));
 }
 private void apply(float value){
  progress=value;
  getWindow().setDimAmount(dim*value);
  panel.setAlpha(value);
  float scale=1-(1-value)*.045f;
  panel.setScaleX(scale);panel.setScaleY(scale);
  if(closing)fadeChildren(value);
 }
 void fadeChildren(float value){}
 private void stopTransition(){
  if(transition!=null){
   transition.removeAllListeners();transition.cancel();transition=null;
  }
 }
 private void animateTo(float end){
  stopTransition();
  transition=ValueAnimator.ofFloat(progress,end);
  transition.setDuration(Math.round((closing?120:185)*Math.abs(end-progress)));
  transition.setInterpolator(closing?new android.view.animation.AccelerateInterpolator():Ui.EASE);
  transition.addUpdateListener(v->apply((float)v.getAnimatedValue()));
  transition.addListener(new AnimatorListenerAdapter(){
   @Override public void onAnimationEnd(Animator animation){
    transition=null;
    if(closing)PopupDialog.super.cancel();
   }
  });
  transition.start();
 }
 @Override public void cancel(){
  if(closing)return;
  if(panel==null||!isShowing()||!owner.resumed||owner.isFinishing()||progress==0||!ValueAnimator.areAnimatorsEnabled()){
   super.cancel();return;
  }
  closing=true;animateTo(0);
 }
 @Override public void dismiss(){
  stopTransition();super.dismiss();
 }
 @Override public boolean dispatchTouchEvent(MotionEvent e){return closing||super.dispatchTouchEvent(e);}
 @Override public boolean dispatchKeyEvent(KeyEvent e){return closing||super.dispatchKeyEvent(e);}
}
