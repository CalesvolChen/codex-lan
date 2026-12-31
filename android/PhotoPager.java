package lan.codex.mobile;

import android.animation.*;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;

// Move the entire image layer, including its loading/error state. The toolbar
// and its save/share target stay with the committed page until settling ends.
final class PhotoPager extends FrameLayout {
 final PhotoViewer viewer;
 final FrameLayout page;
 final ImageView adjacent;
 final int slop,gap,fling;
 VelocityTracker velocity;
 ValueAnimator settle;
 float downX,downY,offset,start;
 boolean watching,dragging;
 int index;
 JSONObject neighbor;

 PhotoPager(Main a,PhotoViewer owner){
  super(a);viewer=owner;
  slop=ViewConfiguration.get(a).getScaledTouchSlop();
  gap=a.dp(12);fling=a.dp(520);
  page=new FrameLayout(a);page.setClickable(true);addView(page,-1,-1);
  adjacent=new ImageView(a);adjacent.setScaleType(ImageView.ScaleType.FIT_CENTER);
  adjacent.setVisibility(INVISIBLE);addView(adjacent,-1,-1);
 }
 void release(){
  if(velocity!=null){velocity.recycle();velocity=null;}
  watching=dragging=false;
 }
 void cancel(){
  release();
  if(settle!=null){settle.removeAllListeners();settle.cancel();settle=null;}
  position(0);
 }
 protected void onDetachedFromWindow(){cancel();super.onDetachedFromWindow();}
 protected void onSizeChanged(int w,int h,int oldW,int oldH){
  super.onSizeChanged(w,h,oldW,oldH);
  if(w!=oldW)cancel();
 }
 JSONObject target(float distance){
  if(distance==0||index<0||viewer.images==null)return null;
  int i=index+(distance<0?1:-1);
  return i>=0&&i<viewer.images.size()?viewer.images.get(i):null;
 }
 void position(float x){
  offset=x;page.setTranslationX(x);
  JSONObject next=target(x);
  if(neighbor!=next){
   neighbor=next;
   adjacent.setImageBitmap(next==null?null:viewer.preview(next));
   if(next!=null&&adjacent.getDrawable()==null){
    adjacent.setScaleType(ImageView.ScaleType.CENTER);
    adjacent.setImageDrawable(viewer.a.ui.icon(Clip.video(next.optString("name"))?"play":"image",Main.GREY,32));
   }else adjacent.setScaleType(ImageView.ScaleType.FIT_CENTER);
   adjacent.setVisibility(next==null?INVISIBLE:VISIBLE);
  }
  if(next!=null)adjacent.setTranslationX(x+(x<0?1:-1)*(getWidth()+gap));
 }
 void move(float x){
  float w=getWidth()+gap;
  // Increasing resistance at the ends, without moving beyond one page.
  position(PhotoSwipe.drag(x,w,target(x)!=null));
 }
 public boolean onInterceptTouchEvent(MotionEvent e){
  int action=e.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN){
   release();
   Figures.Zoom zoom=viewer.current;
   if(viewer.closing||viewer.transition!=null||viewer.images==null||viewer.images.size()<2||
      zoom!=null&&(zoom.scale!=1||zoom.pull!=0||zoom.motion!=null))return false;
   index=viewer.images.indexOf(viewer.source);
   if(index<0)return false;
   watching=true;downX=e.getX();downY=e.getY();start=offset;
   velocity=VelocityTracker.obtain();velocity.addMovement(e);
   if(settle!=null){
    settle.removeAllListeners();settle.cancel();settle=null;dragging=true;
    return true;
   }
  }else if(watching){
   if(action!=MotionEvent.ACTION_MOVE){release();return false;}
   velocity.addMovement(e);
   float dx=e.getX()-downX,dy=e.getY()-downY;
   if(Math.max(Math.abs(dx),Math.abs(dy))>slop){
    if(Math.abs(dx)<=Math.abs(dy)*1.12f||e.getPointerCount()!=1||
       viewer.current!=null&&(viewer.current.scale!=1||viewer.current.motion!=null)){
     release();return false;
    }
    dragging=true;downX+=Math.copySign(slop,dx);move(e.getX()-downX);return true;
   }
  }
  return false;
 }
 public boolean onTouchEvent(MotionEvent e){
  if(!dragging)return true;
  velocity.addMovement(e);
  switch(e.getActionMasked()){
   case MotionEvent.ACTION_MOVE:move(start+e.getX()-downX);break;
   case MotionEvent.ACTION_UP:
    velocity.computeCurrentVelocity(1000);
    float vx=velocity.getXVelocity(),vy=velocity.getYVelocity();
    finish(Math.abs(vx)>Math.abs(vy)?vx:0,false);break;
   case MotionEvent.ACTION_CANCEL:
   case MotionEvent.ACTION_POINTER_DOWN:finish(0,true);break;
  }
  return true;
 }
 void finish(float vx,boolean cancelled){
  release();
  boolean advance=!cancelled&&neighbor!=null&&PhotoSwipe.commit(offset,vx,getWidth(),slop,fling);
  JSONObject dest=advance?neighbor:null;
  float end=advance?Math.copySign(getWidth()+gap,offset):0;
  settle=ValueAnimator.ofFloat(offset,end);
  settle.setDuration(PhotoSwipe.duration(end-offset,vx,getWidth()));
  settle.setInterpolator(new android.view.animation.PathInterpolator(.2f,.65f,.25f,1));
  settle.addUpdateListener(v->position((float)v.getAnimatedValue()));
  settle.addListener(new AnimatorListenerAdapter(){
   public void onAnimationEnd(Animator anim){
    settle=null;position(0);
    if(dest!=null&&!viewer.closing&&viewer.dialog.isShowing())viewer.switchTo(dest);
   }
  });
  settle.start();
 }
}
