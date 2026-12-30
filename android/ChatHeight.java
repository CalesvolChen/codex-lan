package lan.codex.mobile;

import android.animation.ValueAnimator;
import android.view.*;
import java.util.List;

// Limit the entire chat to the interpolated viewport. The message list and
// controls share one layout pass, including the scroll range and hit targets.
final class ChatHeight {
 final Main a;
 final View page;
 int width,available,start;
 float progress=1;
 boolean system;
 ValueAnimator fallback;

 ChatHeight(Main a,View surface){
  this.a=a;page=a.root;
  if(android.os.Build.VERSION.SDK_INT>=30)Ime.install(surface,this);
 }
 int measure(int widthSpec,int heightSpec){
  int w=View.MeasureSpec.getSize(widthSpec),h=View.MeasureSpec.getSize(heightSpec);
  if(w!=width||h<available||!a.resumed||!ValueAnimator.areAnimatorsEnabled()){
   finish();
  }else if(!system&&available>0&&h-available>a.dp(72)&&page.getHeight()>0){
   // Older keyboards can deliver the entire resize in a single traversal.
   begin(false);
   fallback=ValueAnimator.ofFloat(0,1);
   fallback.setDuration(220);
   fallback.addUpdateListener(v->move((float)v.getAnimatedValue()));
   fallback.start();
  }
  width=w;available=h;
  if(progress>=1||start<=0||start>=h)return heightSpec;
  return View.MeasureSpec.makeMeasureSpec(start+Math.round((h-start)*progress),View.MeasureSpec.EXACTLY);
 }
 void begin(boolean nativeAnimation){
  cancelFallback();system=nativeAnimation;start=page.getHeight();progress=0;
 }
 void cancelFallback(){
  if(fallback!=null){fallback.removeAllUpdateListeners();fallback.cancel();fallback=null;}
 }
 void move(float fraction){
  if(progress==fraction)return;
  progress=fraction;
  if(a.composer!=null&&a.composer.motion==this&&page.isAttachedToWindow())page.requestLayout();
 }
 void finish(){
  cancelFallback();system=false;move(1);
 }
 private static final class Ime extends WindowInsetsAnimation.Callback {
  final ChatHeight height;
  WindowInsetsAnimation active;
  static void install(View surface,ChatHeight height){surface.setWindowInsetsAnimationCallback(new Ime(height));}
  Ime(ChatHeight height){super(DISPATCH_MODE_CONTINUE_ON_SUBTREE);this.height=height;}
  @Override public void onPrepare(WindowInsetsAnimation animation){
   if((animation.getTypeMask()&WindowInsets.Type.ime())==0||!height.page.isLaidOut())return;
   active=animation;height.begin(true);
  }
  @Override public WindowInsets onProgress(WindowInsets insets,List<WindowInsetsAnimation> running){
   if(active!=null&&height.system&&running.contains(active)){
    // Keep the system duration but ease both ends, including keyboards whose
    // interpolator moves most of the distance in the first few frames.
    float t=active.getFraction();
    height.move(t*t*(3-2*t));
   }
   return insets;
  }
  @Override public void onEnd(WindowInsetsAnimation animation){
   if(active==animation){active=null;if(height.system)height.finish();}
  }
 }
}
