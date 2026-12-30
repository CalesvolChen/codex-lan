package lan.codex.mobile;

import android.graphics.Rect;
import android.view.*;
import java.lang.ref.WeakReference;
import java.util.List;

// Keep a snapshot for transient menu rows, but follow buttons in the activity.
final class PopupAnchor {
 final Rect rect=new Rect();
 private final WeakReference<View> source;
 private final int[] xy=new int[2];
 private final Motion dock;
 private final Rect visible=new Rect();
 PopupAnchor(Main a,View button){
  source=new WeakReference<>(button);
  if(!button.getGlobalVisibleRect(rect)){dock=null;return;}
  button.getRootView().getLocationOnScreen(xy);
  rect.offset(xy[0],xy[1]);
  View bar=a.composer==null?null:a.composer.surface;
  View parent=button;
  while(parent!=null&&parent!=bar)parent=parent.getParent() instanceof View?(View)parent.getParent():null;
  dock=parent==null?null:a.composer.motion;
 }
 Rect read(Main a){
  View v=source.get();
  if(v!=null&&v.isAttachedToWindow()&&v.isShown()&&v.getRootView()==a.frame.getRootView()){
   v.getLocationOnScreen(xy);
   rect.set(xy[0],xy[1],xy[0]+v.getWidth(),xy[1]+v.getHeight());
  }
  return rect;
 }
 void frame(Main a,Rect out){
  a.frame.getWindowVisibleDisplayFrame(out);
  // During IME dismissal Android can report the final viewport on the first frame.
  if(dock!=null&&dock.bar.getTranslationY()<0){
   dock.bar.getLocationOnScreen(xy);
   int bottom=xy[1]+dock.bar.getHeight()+((ViewGroup.MarginLayoutParams)dock.bar.getLayoutParams()).bottomMargin;
   out.bottom=Math.max(rect.bottom,Math.min(out.bottom,bottom));
  }
 }
 void follow(Main a,View popup,Runnable place){
  Rect previous=new Rect(read(a)),last=new Rect();
  frame(a,last);
  ViewTreeObserver.OnPreDrawListener listener=()->{
   read(a);frame(a,visible);
   if(!previous.equals(rect)||!last.equals(visible)){
    previous.set(rect);last.set(visible);place.run();
   }
   return true;
  };
  a.frame.getViewTreeObserver().addOnPreDrawListener(listener);
  if(dock!=null)dock.followers++;
  popup.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
   public void onViewAttachedToWindow(View v){}
   public void onViewDetachedFromWindow(View v){
    v.removeOnAttachStateChangeListener(this);
    if(dock!=null)dock.followers--;
    a.frame.getViewTreeObserver().removeOnPreDrawListener(listener);
   }
  });
 }
 // Translate the composer from its old layout to its new one using the IME clock.
 static final class Motion {
  final View bar;
  int followers;
  boolean running;
  Motion(Main a,View bar){
   this.bar=bar;
   if(android.os.Build.VERSION.SDK_INT>=30)Ime.install(this);
   // Some keyboards only report one resize, without IME animation callbacks.
   bar.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
    if(followers==0||running||ob<=0||b-ob<=a.dp(48)||!android.animation.ValueAnimator.areAnimatorsEnabled())return;
    v.animate().cancel();
    v.setTranslationY(v.getTranslationY()+ob-b);
    v.animate().translationY(0).setDuration(Ui.MOTION_MS).setInterpolator(Ui.EASE);
   });
  }
 }
 private static final class Ime extends WindowInsetsAnimation.Callback {
  final View bar;
  final Motion motion;
  WindowInsetsAnimation active;
  float start,delta;
  static void install(Motion m){m.bar.setWindowInsetsAnimationCallback(new Ime(m));}
  Ime(Motion m){super(DISPATCH_MODE_CONTINUE_ON_SUBTREE);motion=m;bar=m.bar;}
  @Override public void onPrepare(WindowInsetsAnimation animation){
   if(motion.followers==0||(animation.getTypeMask()&WindowInsets.Type.ime())==0||!bar.isLaidOut())return;
   bar.animate().cancel();motion.running=true;
   active=animation;start=bar.getY()+bar.getHeight();
  }
  @Override public WindowInsetsAnimation.Bounds onStart(WindowInsetsAnimation animation,WindowInsetsAnimation.Bounds bounds){
   if(active==animation){
    delta=Math.min(0,start-bar.getBottom());
    bar.setTranslationY(delta);
   }
   return bounds;
  }
  @Override public WindowInsets onProgress(WindowInsets insets,List<WindowInsetsAnimation> running){
   if(active!=null&&running.contains(active))bar.setTranslationY(delta*(1-active.getInterpolatedFraction()));
   return insets;
  }
  @Override public void onEnd(WindowInsetsAnimation animation){
   if(active==animation){active=null;motion.running=false;bar.setTranslationY(0);}
  }
 }
}
