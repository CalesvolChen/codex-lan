package lan.codex.mobile;

import android.animation.ValueAnimator;
import android.view.*;
import android.widget.*;

// Only a two-pane deck owns a draggable separator. Keep both editors mounted.
final class DeckMotion implements View.OnTouchListener {
 final ChatDeck deck;
 final Main a;
 final LinearLayout left,right;
 final ChatTabs.Group first,second;
 final FrameLayout handle;
 final View line,grip;

 DeckMotion(ChatDeck deck,LinearLayout left,LinearLayout right,ChatTabs.Group first,ChatTabs.Group second){
  this.deck=deck;a=deck.a;
  this.left=left;this.right=right;this.first=first;this.second=second;
  handle=new FrameLayout(a);
  handle.setContentDescription("左右拖动调整会话宽度");
  handle.setPointerIcon(PointerIcon.getSystemIcon(a,PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW));
  line=new View(a);line.setBackgroundColor(a.ui.line);
  grip=new View(a);grip.setBackground(a.bg(a.GREY,3));
  handle.addView(line,new FrameLayout.LayoutParams(a.dp(1),-1,Gravity.CENTER));
  handle.addView(grip,new FrameLayout.LayoutParams(a.dp(4),a.dp(40),Gravity.CENTER));
  handle.setOnTouchListener(this);
  a.add(deck.stage,handle,22,-1);
 }
 void active(boolean on){
  line.setBackgroundColor(on?a.BLUE:a.ui.line);
  grip.setBackground(a.bg(on?a.BLUE:a.GREY,3));
  float scale=on?1.35f:1;
  grip.animate().scaleX(scale).scaleY(scale).setDuration(110).setInterpolator(Ui.EASE);
 }
 // Width is derived from the current stage, never from a previous sidebar state.
 // Android batches all requestLayout calls in an input frame into one traversal.
 final java.util.HashSet<ReplyRow> deferred=new java.util.HashSet<>();
 int available,requested,initial,slop;
 float start,downY,lastX,lastY;
 long lastTap;
 boolean tracking,moving,secondTap;
 void measure(int size){
  int total=size-a.dp(22);
  if(total<2)return;
  if(available!=total){cancel();available=total;lastTap=0;}
  int w=tracking&&moving?requested:Math.round(total*deck.tabs.splitRatio);
  w=ChatTabs.clampWidth(w,total,a.dp(335));
  LinearLayout.LayoutParams l=(LinearLayout.LayoutParams)left.getLayoutParams();
  LinearLayout.LayoutParams r=(LinearLayout.LayoutParams)right.getLayoutParams();
  l.weight=r.weight=0;l.width=w;r.width=total-w;
 }
 void cancel(){
  if(!tracking)return;
  tracking=false;active(false);
  if(moving){
   for(ReplyRow row:deferred)row.requestLayout();
   deferred.clear();moving=false;
   for(ChatTabs.Group g:deck.tabs.groups){
    Main page=g.selected.equals(deck.base)?a:deck.page(g.selected);
    if(page!=null&&page.scroll!=null)page.scroll.requestLayout();
   }
   deck.stage.requestLayout();
  }
 }
 public boolean onTouch(View v,MotionEvent e){
  int action=e.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN){
   if(!deck.active()||!deck.tabs.adjustable()||a.ws.locked||!a.resumed||available<=0)return false;
   start=e.getRawX();downY=e.getRawY();initial=requested=left.getWidth();
   ViewConfiguration config=ViewConfiguration.get(a);slop=config.getScaledTouchSlop();
   secondTap=lastTap!=0&&e.getEventTime()-lastTap<=ViewConfiguration.getDoubleTapTimeout()
     &&Math.hypot(start-lastX,downY-lastY)<=config.getScaledDoubleTapSlop();
   lastTap=0;tracking=true;active(true);
   v.getParent().requestDisallowInterceptTouchEvent(true);
   return true;
  }
  if(!tracking)return true;
  if(action==MotionEvent.ACTION_CANCEL||e.getPointerCount()!=1||!deck.active()||!a.resumed||a.ws.locked){
   cancel();return true;
  }
  float dx=e.getRawX()-start;
  if(!moving&&Math.abs(dx)>slop)moving=true;
  if(moving){
   int next=ChatTabs.clampWidth(initial+Math.round(dx),available,a.dp(335));
   if(next!=requested){requested=next;deck.stage.requestLayout();}
  }
  if(action==MotionEvent.ACTION_UP){
   if(moving)deck.tabs.resize(first,second,requested,available);
   else if(Math.abs(e.getRawY()-downY)<=slop&&e.getEventTime()-e.getDownTime()<ViewConfiguration.getLongPressTimeout()){
    if(secondTap){
     deck.tabs.resize(first,second,1,2);
     deck.stage.requestLayout();
    }else{lastTap=e.getEventTime();lastX=start;lastY=downY;}
   }
   cancel();
  }
  return true;
 }
 static void arrive(Main a,View pane,int edge){
  if(pane==null||!ValueAnimator.areAnimatorsEnabled())return;
  pane.setTranslationX(a.dp(14)*edge);
  pane.setTranslationY(edge==0?a.dp(7):0);
  pane.animate().translationX(0).translationY(0).setDuration(Ui.MOTION_MS).setInterpolator(Ui.EASE);
 }
}
