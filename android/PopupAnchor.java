package lan.codex.mobile;

import android.graphics.Rect;
import android.view.*;
import java.lang.ref.WeakReference;

// Keep a snapshot for transient menu rows, but follow buttons in the activity.
final class PopupAnchor {
 final Rect rect=new Rect();
 private final WeakReference<View> source;
 private final int[] xy=new int[2];
 private final boolean inComposer;
 private final Rect visible=new Rect();
 PopupAnchor(Main a,View button){
  source=new WeakReference<>(button);
  if(!button.getGlobalVisibleRect(rect)){inComposer=false;return;}
  button.getRootView().getLocationOnScreen(xy);
  rect.offset(xy[0],xy[1]);
  View bar=a.composer==null?null:a.composer.surface;
  View parent=button;
  while(parent!=null&&parent!=bar)parent=parent.getParent() instanceof View?(View)parent.getParent():null;
  inComposer=parent!=null;
 }
 private int tapX=-1;
 PopupAnchor(Main a,View button,int x){
  this(a,button);
  tapX=Math.max(0,x);
  read(a);
 }
 boolean point(){return tapX>=0;}
 Rect read(Main a){
  View v=source.get();
  if(v!=null&&v.isAttachedToWindow()&&v.isShown()&&v.getRootView()==a.frame.getRootView()){
   v.getLocationOnScreen(xy);
   if(point()){
    int x=xy[0]+Math.min(tapX,v.getWidth()-1);
    rect.set(x,xy[1],x+1,xy[1]+v.getHeight());
   }else rect.set(xy[0],xy[1],xy[0]+v.getWidth(),xy[1]+v.getHeight());
  }
  return rect;
 }
 void frame(Main a,Rect out){
  a.frame.getWindowVisibleDisplayFrame(out);
  if(inComposer){
   a.root.getLocationOnScreen(xy);
   out.bottom=Math.max(rect.bottom,Math.min(out.bottom,xy[1]+a.root.getHeight()));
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
  popup.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
   public void onViewAttachedToWindow(View v){}
   public void onViewDetachedFromWindow(View v){
    v.removeOnAttachStateChangeListener(this);
    a.frame.getViewTreeObserver().removeOnPreDrawListener(listener);
   }
  });
 }
}
