package lan.codex.mobile;

import android.animation.*;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.widget.*;

// Only the list area pages. The floating compose button sits above this view.
final class HomePager extends FrameLayout {
 final Library library;
 final Main a;
 final LinearLayout[] pages=new LinearLayout[3], bodies=new LinearLayout[3];
 final RefreshList[] lists=new RefreshList[3];
 final int slop;
 float startX,startY,position;
 boolean dragging,tracking;
 VelocityTracker velocity;
 ValueAnimator animation;

 HomePager(Library owner){
  super(owner.a);library=owner;a=owner.a;
  slop=ViewConfiguration.get(a).getScaledTouchSlop();
  for(int i=0;i<3;i++){
   LinearLayout page=pages[i]=a.box(true);
   if(i==0)page.addView(library.pinned,-1,-2);
   if(i==(library.page)){
    lists[i]=(RefreshList)a.scroll;bodies[i]=a.body;
   }else{
    lists[i]=new RefreshList(a);bodies[i]=a.box(true);
    lists[i].setFillViewport(true);lists[i].setVerticalScrollBarEnabled(false);
    lists[i].addView(bodies[i],-1,-2);
   }
   a.fill(page,lists[i]);addView(page,-1,-1);
  }
  move(library.page);
 }
 void move(float value){
  position=Math.max(0,Math.min(2,value));
  for(int i=0;i<3;i++){
   pages[i].setTranslationX((i-position)*getWidth());
   pages[i].setVisibility(Math.abs(i-position)<1?VISIBLE:INVISIBLE);
  }
  library.indicate(position);
 }
 protected void onSizeChanged(int w,int h,int oldW,int oldH){
  super.onSizeChanged(w,h,oldW,oldH);move(position);
 }
 void select(int i){
  a.scroll=lists[i];a.body=bodies[i];
  if(library.page!=i){
   library.page=i;
   a.ws.put("orderList",i==2?"tasks":i==1?"recent":"project");
  }
  library.filters();move(i);
 }
 void settle(int target){
  if(animation!=null)animation.cancel();
  float end=target;
  if(position==end||!ValueAnimator.areAnimatorsEnabled()){select(target);return;}
  animation=ValueAnimator.ofFloat(position,end);
  animation.setDuration(125+Math.round(115*Math.abs(end-position)));
  animation.setInterpolator(new PathInterpolator(.2f,.65f,.2f,1));
  animation.addUpdateListener(v->move((float)v.getAnimatedValue()));
  animation.addListener(new AnimatorListenerAdapter(){
   public void onAnimationCancel(Animator v){animation=null;}
   public void onAnimationEnd(Animator v){
    if(animation==v){animation=null;select(target);}
   }
  });
  animation.start();
 }
 void resetGesture(){
  tracking=dragging=false;
  if(velocity!=null){velocity.recycle();velocity=null;}
 }
 protected void onDetachedFromWindow(){
  if(animation!=null)animation.cancel();
  resetGesture();super.onDetachedFromWindow();
 }
 public boolean dispatchTouchEvent(MotionEvent e){
  int action=e.getActionMasked();
  if(animation!=null)return true;
  if(action==MotionEvent.ACTION_DOWN){
   resetGesture();startX=e.getX();startY=e.getY();
   RefreshList list=lists[library.page];
   tracking=a.ws.folder.isEmpty()&&a.hasSnapshot&&!list.waiting&&startY>=list.getTop();
   if(tracking){velocity=VelocityTracker.obtain();velocity.addMovement(e);}
  }else if(tracking){
   velocity.addMovement(e);
   float dx=e.getX()-startX,dy=e.getY()-startY;
   if(action==MotionEvent.ACTION_POINTER_DOWN||action==MotionEvent.ACTION_CANCEL){
    boolean consumed=dragging;resetGesture();
    if(consumed){settle(library.page);return true;}
   }else if(action==MotionEvent.ACTION_MOVE){
    if(!dragging&&Math.max(Math.abs(dx),Math.abs(dy))>slop){
     if(Math.abs(dx)<=Math.abs(dy)*1.35f||(dx>0&&library.page==0||dx<0&&library.page==2)||a.ws.drawer!=null&&a.ws.drawer.isShowing()){
      resetGesture();
     }else{
      dragging=true;
      MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);
      super.dispatchTouchEvent(cancel);cancel.recycle();
     }
    }
    if(dragging){move((library.page)-dx/Math.max(1,getWidth()));return true;}
   }else if(action==MotionEvent.ACTION_UP){
    if(dragging){
     velocity.computeCurrentVelocity(1000);
     int direction=position>library.page?1:-1;
     float speed=-velocity.getXVelocity()*direction;
     float progress=Math.abs(position-library.page);
     boolean change=progress>.30f?speed>-a.dp(650):progress>.04f&&speed>a.dp(650);
     resetGesture();settle(library.page+(change?direction:0));return true;
    }
    resetGesture();
   }
  }
  return super.dispatchTouchEvent(e);
 }
}
