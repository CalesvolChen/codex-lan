package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import java.util.function.*;

// Shared by tab strips and lists. Let a vertical scroll, text selection or
// horizontal pinned rail own its gesture from the first movement.
class TabSwipe extends LinearLayout {
 final int slop,threshold;
 private VelocityTracker velocity;
 private final Main owner;
 static boolean advance(float progress,float speed,int fling){
  return progress>.30f?speed>-fling:progress>.04f&&speed>fling;
 }
 private void release(){
  watching=false;
  if(velocity!=null){velocity.recycle();velocity=null;}
 }
 @Override protected void onDetachedFromWindow(){
  release();drag=false;
  if(content!=null){content.animate().cancel();content.setTranslationX(0);}
  super.onDetachedFromWindow();
 }
 private float x,y;
 private boolean watching,drag;
 private int start,count;
 private IntSupplier current;
 private IntConsumer select;
 private View content;
 TabSwipe(Main a){
  super(a);owner=a;slop=ViewConfiguration.get(a).getScaledTouchSlop();threshold=a.dp(44);
 }
 void pages(int n,IntSupplier index,IntConsumer change,View body){
  count=n;current=index;select=change;content=body;
 }
 private boolean excluded(View v,float px,float py){
  if(v instanceof EditText||v instanceof HorizontalScrollView)return true;
  if(v instanceof ViewGroup){
   ViewGroup group=(ViewGroup)v;
   for(int i=group.getChildCount()-1;i>=0;i--){
    View child=group.getChildAt(i);
    float dx=px+group.getScrollX()-child.getX(),dy=py+group.getScrollY()-child.getY();
    if(child.isShown()&&dx>=0&&dy>=0&&dx<child.getWidth()&&dy<child.getHeight())return excluded(child,dx,dy);
   }
  }
  return false;
 }
 @Override public boolean dispatchTouchEvent(MotionEvent e){
  int action=e.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN){
   release();x=e.getX();y=e.getY();drag=false;
   start=current==null?-1:current.getAsInt();
   watching=start>=0&&start<count&&!excluded(this,x,y);
   if(watching){velocity=VelocityTracker.obtain();velocity.addMovement(e);}
   return super.dispatchTouchEvent(e)||watching;
  }
  if(!watching)return super.dispatchTouchEvent(e);
  velocity.addMovement(e);
  float dx=e.getX()-x,dy=e.getY()-y;
  if(action==MotionEvent.ACTION_POINTER_DOWN||action==MotionEvent.ACTION_CANCEL){
   release();
   if(drag){reset();return true;}
  }else if(action==MotionEvent.ACTION_MOVE){
   if(!drag&&Math.max(Math.abs(dx),Math.abs(dy))>slop){
    if(Math.abs(dx)<=Math.abs(dy)*1.35f){release();return super.dispatchTouchEvent(e);}
    drag=true;
    MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);
    super.dispatchTouchEvent(cancel);cancel.recycle();
    if(content!=null)content.animate().cancel();
    getParent().requestDisallowInterceptTouchEvent(true);
   }
   if(drag){
    boolean edge=dx>0&&start==0||dx<0&&start==count-1;
    if(content!=null)content.setTranslationX(Math.max(-2*threshold,Math.min(2*threshold,dx*(edge?.10f:.55f))));
    return true;
   }
  }else if(action==MotionEvent.ACTION_UP){
   velocity.computeCurrentVelocity(1000);
   int direction=dx<0?1:-1,next=start+direction;
   boolean change=advance(Math.abs(dx)/Math.max(1,getWidth()),-direction*velocity.getXVelocity(),owner.dp(650));
   release();
   if(drag){
    reset();
    if(start==current.getAsInt()&&next>=0&&next<count&&change&&Math.abs(dx)>Math.abs(dy))select.accept(next);
    return true;
   }
  }
  return super.dispatchTouchEvent(e);
 }
 private void reset(){
  drag=false;
  if(content!=null)content.animate().translationX(0).setDuration(140).start();
 }
}
