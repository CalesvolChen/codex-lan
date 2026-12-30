package lan.codex.mobile;

import android.graphics.*;
import android.view.*;
import android.widget.ScrollView;

// Keep horizontal pinned-project swipes and native scrolling until a downward pull wins.
final class RefreshList extends ScrollView {
 final Main a;
 final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
 final Runnable reset=()->offset(0,true);
 float startX,startY,distance;
 boolean tracking,pulling,waiting;
 String label="";
 RefreshList(Main a){
  super(a);this.a=a;setOverScrollMode(OVER_SCROLL_NEVER);
  pen.setColor(Main.GREY);pen.setTextSize(13*getResources().getDisplayMetrics().scaledDensity);
  pen.setTextAlign(Paint.Align.CENTER);
 }
 void offset(float amount,boolean animate){
  distance=amount;View child=getChildAt(0);child.animate().cancel();
  if(animate)child.animate().translationY(amount).setDuration(160);
  else child.setTranslationY(amount);
  invalidate();
 }
 public boolean dispatchTouchEvent(MotionEvent event){
  int action=event.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN){
   tracking=!waiting&&!canScrollVertically(-1);startX=event.getX();startY=event.getY();
  }else if(tracking&&action==MotionEvent.ACTION_MOVE){
   float dy=event.getY()-startY,dx=Math.abs(event.getX()-startX);
   if(!pulling){
    if(dy<0||dx>Math.max(a.dp(9),dy)){tracking=false;}
    else if(dy>a.dp(10)){
     pulling=true;removeCallbacks(reset);
     MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);
     super.dispatchTouchEvent(cancel);cancel.recycle();
    }
   }
   if(pulling){
    float delta=Math.max(0,Math.min(a.dp(82),dy*.46f));
    if(distance<a.dp(52)&&delta>=a.dp(52))performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    label=delta>=a.dp(52)?"松开刷新":"下拉刷新";offset(delta,false);return true;
   }
  }else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
   tracking=false;
   if(pulling){
    pulling=false;
    if(action==MotionEvent.ACTION_UP&&distance>=a.dp(52)){
     waiting=true;label="正在刷新…";offset(a.dp(44),true);a.etag="";a.refresh();
    }else offset(0,true);
    return true;
   }
  }
  return super.dispatchTouchEvent(event);
 }
 void finish(boolean success){
  if(!waiting)return;
  waiting=false;label=success?"已刷新":"连接中断，稍后再试";invalidate();postDelayed(reset,600);
 }
 protected void dispatchDraw(Canvas c){
  super.dispatchDraw(c);
  if(distance>0)c.drawText(label,getWidth()/2f,getScrollY()+distance/2-(pen.descent()+pen.ascent())/2,pen);
 }
}
