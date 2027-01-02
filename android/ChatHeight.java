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

 static void install(Main a){
  if(android.os.Build.VERSION.SDK_INT>=30){
   // Keep the window full height. Otherwise DecorView clips the composer to
   // the keyboard's final top edge before the first frame of the animation.
   a.getWindow().setDecorFitsSystemWindows(false);
   a.frame.setClipToPadding(false);
  }
  a.frame.setOnApplyWindowInsetsListener((v,i)->{
   if(android.os.Build.VERSION.SDK_INT>=30){
    android.graphics.Insets edges=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
    v.setPadding(edges.left,edges.top,edges.right,edges.bottom);
   }else v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
   if(a.deck.shade!=null)a.deck.shade.requestLayout();
   return i;
  });
 }
 ChatHeight(Main a,View surface){
  this.a=a;page=a.column;
  if(android.os.Build.VERSION.SDK_INT>=30)Ime.install(surface,this);
 }
 int measure(int widthSpec,int heightSpec){
  int w=View.MeasureSpec.getSize(widthSpec),h=View.MeasureSpec.getSize(heightSpec);
  if(w!=width||!a.resumed||!ValueAnimator.areAnimatorsEnabled()){
   finish();
  }else if(!system&&available>0&&Math.abs(h-available)>a.dp(72)&&page.getHeight()>0){
   // Older keyboards can deliver the entire resize in a single traversal.
   begin(false);
   fallback=ValueAnimator.ofFloat(0,1);
   fallback.setDuration(220);
   fallback.addUpdateListener(v->move((float)v.getAnimatedValue()));
   fallback.start();
  }
  width=w;available=h;
  if(progress>=1||start<=0||start==h)return heightSpec;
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
 boolean keyboardVisible(){
  WindowInsets insets=page.getRootWindowInsets();
  if(insets==null)return false;
  if(android.os.Build.VERSION.SDK_INT>=30)return insets.isVisible(WindowInsets.Type.ime());
  android.graphics.Rect visible=new android.graphics.Rect();
  page.getWindowVisibleDisplayFrame(visible);
  return page.getRootView().getHeight()-visible.bottom-insets.getStableInsetBottom()>a.dp(72);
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
    if(height.start>height.available){
     // On entry the keyboard can rise much faster than a symmetric easing
     // curve. Follow its actual edge so it never overtakes the composer.
     int bottom=insets.getInsets(WindowInsets.Type.ime()|WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()).bottom;
     int remaining=height.a.windowOwner().frame.getPaddingBottom()-bottom;
     float t=1f-remaining/(float)(height.start-height.available);
     height.move(Math.max(0,Math.min(1,t)));
    }else{
     float t=active.getFraction();
     height.move(t*t*(3-2*t));
    }
   }
   return insets;
  }
  @Override public void onEnd(WindowInsetsAnimation animation){
   if(active==animation){active=null;if(height.system)height.finish();}
  }
 }
}
