package lan.codex.mobile;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.*;
import android.widget.FrameLayout;

final class Drawer extends Dialog {
 final Main a;
 final SideList side;
 final View shade;
 final int width,slop;
 ValueAnimator motion;
 float startX,startY,offset;
 boolean tracking,drag,outside,ignoreSwipe;
 Drawer(Main a){
  // A floating dialog can be laid out below the status bar before insets arrive.
  super(a,Main.dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  this.a=a;requestWindowFeature(Window.FEATURE_NO_TITLE);
  width=Math.min(a.dp(356),a.frame.getWidth()*88/100);
  slop=ViewConfiguration.get(a).getScaledTouchSlop();
  Window w=getWindow();w.setWindowAnimations(0);w.setBackgroundDrawableResource(android.R.color.transparent);
  w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
  if(!a.ws.get("lock").isEmpty())w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  FrameLayout root=new FrameLayout(a);
  shade=new View(a);shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0x80000000,0x42000000}));
  root.addView(shade,-1,-1);side=new SideList(a);root.addView(side,width,-1);
  root.setOnApplyWindowInsetsListener((v,i)->{
   // The surface and scrim cover the bars. Only the controls need safe margins.
   int left,top,bottom;
   if(Build.VERSION.SDK_INT>=30){
    android.graphics.Insets bars=i.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
    left=bars.left;top=bars.top;bottom=Math.max(bars.bottom,i.getInsets(WindowInsets.Type.ime()).bottom);
   }else{
    DisplayCutout cutout=i.getDisplayCutout();
    left=Math.max(i.getSystemWindowInsetLeft(),cutout==null?0:cutout.getSafeInsetLeft());
    top=Math.max(i.getSystemWindowInsetTop(),cutout==null?0:cutout.getSafeInsetTop());
    bottom=Math.max(i.getSystemWindowInsetBottom(),cutout==null?0:cutout.getSafeInsetBottom());
   }
   side.setPadding(a.dp(12)+left,a.dp(10)+top,a.dp(12),a.dp(10)+bottom);return i;
  });
  setContentView(root);edgeToEdge(w);place(-width);
 }
 static void edgeToEdge(Window w){
  w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
  w.setStatusBarColor(0);w.setNavigationBarColor(0);
  w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
  WindowManager.LayoutParams lp=w.getAttributes();
  lp.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
  w.setAttributes(lp);
  if(Build.VERSION.SDK_INT>=29){
   w.setStatusBarContrastEnforced(false);w.setNavigationBarContrastEnforced(false);
  }
  if(Build.VERSION.SDK_INT>=30){
   w.setDecorFitsSystemWindows(false);
   int light=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
   w.getInsetsController().setSystemBarsAppearance(Main.dark?0:light,light);
  }else{
   int light=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
   w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|
     View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|(Main.dark?0:light));
  }
 }
 // The activity owns the opening pointer until release, even while the dialog is visible.
 static final class Gesture {
  Drawer panel;
  float startX,startY;
  boolean tracking,justStarted;
  final int[] position=new int[2];
  void reset(){
   if(panel!=null)panel.dismiss();
   panel=null;tracking=justStarted=false;
  }
  boolean handle(Main a,MotionEvent e){
   int action=e.getActionMasked();
   justStarted=false;
   if(action==MotionEvent.ACTION_DOWN){
    reset();
    if(!a.screen.equals("chat")||a.ws.locked||a.scroll==null||a.ws.drawer!=null&&a.ws.drawer.isShowing())return false;
    startX=e.getRawX();startY=e.getRawY();
    a.scroll.getLocationOnScreen(position);
    float x=startX-position[0],y=startY-position[1];
    tracking=x>=0&&x<a.scroll.getWidth()&&y>=0&&y<a.scroll.getHeight()&&!insideStrip(a.scroll,x,y,-1);
    return false;
   }
   if(!tracking)return false;
   if(e.getPointerCount()>1||action==MotionEvent.ACTION_CANCEL||a.ws.locked){
    boolean consumed=panel!=null;
    if(consumed)panel.settle(true);
    panel=null;tracking=false;return consumed;
   }
   float dx=e.getRawX()-startX,dy=Math.abs(e.getRawY()-startY);
   if(panel==null){
    if(action!=MotionEvent.ACTION_MOVE)return false;
    int slop=ViewConfiguration.get(a).getScaledTouchSlop();
    if(dy>slop&&dy>=Math.abs(dx)){tracking=false;return false;}
    if(a.sidebar!=null||dx<=slop||dx<dy*1.35f)return false;
    if(e.getEventTime()-e.getDownTime()>ViewConfiguration.getLongPressTimeout()){tracking=false;return false;}
    panel=new Drawer(a);a.ws.drawer=panel;
    panel.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
    panel.show();panel.getWindow().setLayout(-1,-1);panel.side.update();justStarted=true;
   }
   float distance=Math.max(0,dx-panel.slop);
   panel.place(distance-panel.width);
   if(action==MotionEvent.ACTION_UP){
    boolean fling=distance>a.dp(40)&&e.getEventTime()-e.getDownTime()<230;
    boolean open=fling||distance>=panel.width*.26f;
    if(open){
     a.hide();panel.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
     panel.side.refreshOnOpen();
    }
    panel.settle(!open);panel=null;tracking=false;
   }
   return true;
  }
 }
 void open(){
  show();getWindow().setLayout(-1,-1);side.refreshOnOpen();settle(false);
 }
 void place(float x){
  float pos=Math.max(-width,Math.min(0,x));side.setTranslationX(pos);shade.setAlpha(1+pos/width);
 }
 void settle(boolean close){
  if(motion!=null)motion.cancel();
  motion=ValueAnimator.ofFloat(side.getTranslationX(),close?-width:0);
  motion.setDuration(Ui.MOTION_MS);motion.setInterpolator(Ui.EASE);
  motion.addUpdateListener(v->{
   place((float)v.getAnimatedValue());
   if(close&&v.getAnimatedFraction()>=1)dismiss();
  });motion.start();
 }
 @Override public void onBackPressed(){settle(true);}
 @Override public boolean dispatchTouchEvent(MotionEvent e){
  int action=e.getActionMasked();float x=e.getX(),y=e.getY();
  if(action==MotionEvent.ACTION_DOWN){
   startX=x;startY=y;drag=ignoreSwipe=false;outside=x>width+side.getTranslationX();
   tracking=!outside&&!insideStrip(side,x-side.getTranslationX(),y,1);
  }else if(action==MotionEvent.ACTION_MOVE&&tracking&&!drag){
   float dx=startX-x,dy=Math.abs(y-startY);
   if(e.getPointerCount()>1||dy>slop&&dy>=Math.abs(dx))tracking=false;
   else if(dx< -slop){
    tracking=false;
    // A right drag across a full-width row must not become a tap or long press.
    if(-dx>dy*1.35f&&startY>=side.sc.getTop()&&startY<side.sc.getBottom()){
     ignoreSwipe=true;
     cancelPress(e);
    }
   }
   else if(dx>slop&&dx>dy*1.35f){
    if(motion!=null)motion.cancel();offset=side.getTranslationX();drag=true;
    cancelPress(e);
   }
  }
  if(ignoreSwipe)return true;
  if(outside||drag){
   if(drag)place(offset+x-startX);
   if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
    boolean fling=startX-x>a.dp(40)&&e.getEventTime()-e.getDownTime()<230;
    settle(action==MotionEvent.ACTION_UP&&(outside||fling||side.getTranslationX()<-width*.26f));
    drag=tracking=outside=false;
   }
   return true;
  }
  return super.dispatchTouchEvent(e);
 }
 void cancelPress(MotionEvent e){
  MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);
  super.dispatchTouchEvent(cancel);cancel.recycle();
 }
 static boolean insideStrip(View v,float x,float y,int direction){
  if(v instanceof android.widget.HorizontalScrollView)return v.canScrollHorizontally(direction)||direction<0&&v.canScrollHorizontally(1);
  if(v instanceof ViewGroup){
   ViewGroup group=(ViewGroup)v;
   for(int i=0;i<group.getChildCount();i++){
    View child=group.getChildAt(i);float cx=x+v.getScrollX()-child.getLeft(),cy=y+v.getScrollY()-child.getTop();
    if(cx>=0&&cy>=0&&cx<child.getWidth()&&cy<child.getHeight()&&insideStrip(child,cx,cy,direction))return true;
   }
  }
  return false;
 }
}
