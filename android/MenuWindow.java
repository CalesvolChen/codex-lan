package lan.codex.mobile;

import android.app.Dialog;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import android.animation.ValueAnimator;
import static lan.codex.mobile.Main.*;

// One modal window owns the entire path. Pages retain their scroll views on back.
final class MenuWindow extends Dialog {
 final Studio studio;
 final Main a;
 final Rect anchor,bounds=new Rect();
 final ArrayList<Page> path=new ArrayList<>();
 final FrameLayout surface;
 Page picking;
 ValueAnimator resize;
 int generation;
 boolean waiting;
 float startX,startY;
 boolean swiping;
 static final class Page {
  final LinearLayout box,rows;
  final View back;
  View selected;
  int x,y,width,height,slot;
  Page(LinearLayout box,LinearLayout rows,View back){
   this.box=box;this.rows=rows;this.back=back;
  }
 }
 MenuWindow(Studio s){
  super(s.a);studio=s;a=s.a;anchor=a.ui.origin==null?null:new Rect(a.ui.origin);
  requestWindowFeature(Window.FEATURE_NO_TITLE);
  surface=new FrameLayout(a);surface.setOnClickListener(v->dismiss());setContentView(surface);
  Window w=getWindow();w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
  w.setDimAmount(.08f);w.setWindowAnimations(0);w.setGravity(Gravity.TOP|Gravity.LEFT);
  if(!a.ws.get("lock").isEmpty())w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  setCanceledOnTouchOutside(true);
  setOnKeyListener((d,key,e)->{
   if(key!=KeyEvent.KEYCODE_ESCAPE&&key!=KeyEvent.KEYCODE_BACK)return false;
   if(e.getAction()==KeyEvent.ACTION_UP&&!e.isCanceled())back();
   return true;
  });
 }
 @Override public void onBackPressed(){back();}
 @Override public void onAttachedToWindow(){
  super.onAttachedToWindow();
  if(android.os.Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
   android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY,this::back);
 }
 @Override public void dismiss(){
  if(resize!=null)resize.cancel();
  super.dismiss();
  if(studio.sheet==this){studio.sheet=null;studio.choices=null;}
 }
 Page last(){return path.get(path.size()-1);}
 void trim(Page p){
  while(last()!=p){Page gone=path.remove(path.size()-1);surface.removeView(gone.box);}
  if(p.selected!=null){
   p.selected.setBackground(a.ui.touch(0,12));p.selected.setSelected(false);p.selected=null;
  }
 }
 void back(){
  generation++;
  if(path.size()<2){dismiss();return;}
  Page parent=path.get(path.size()-2);
  boolean replace=last().slot==parent.slot;
  trim(parent);render(replace?-1:0);
 }
 void pick(Page page,View row,Runnable run){
  if(!isShowing()||!path.contains(page))return;
  trim(page);page.selected=row;row.setSelected(true);row.setBackground(a.ui.touch(LIGHT,12));
  picking=page;waiting=false;generation++;
  try{a.ui.from(row,run);}finally{picking=null;}
  if(last()==page&&isShowing()){
   if(!waiting)dismiss();
  }
 }
 // Ignore delayed submenu replies if their parent has changed or closed.
 Runnable deferred(Runnable open){
  if(picking==null)return open;
  int ticket=generation;Page parent=picking;waiting=true;
  return ()->{
   if(!isShowing()||ticket!=generation||last()!=parent)return;
   picking=parent;
   try{open.run();}finally{picking=null;}
   if(last()==parent){trim(parent);render(0);}
  };
 }
 void push(Page page){
  page.box.setClickable(true);page.box.setElevation(a.dp(3));page.box.setClipToOutline(true);
  path.add(page);surface.addView(page.box);render(1);
  if(!isShowing())show();
 }
 void render(int motion){
  if(resize!=null)resize.cancel();
  Rect old=new Rect(bounds);
  Rect frame=new Rect();a.frame.getWindowVisibleDisplayFrame(frame);
  int w=frame.width(),h=frame.height(),pad=a.dp(8),gap=a.dp(6);
  int width=Math.max(1,Math.min(w-2*pad,a.dp(256)));
  int max=Math.max(1,Math.min(h-pad*2,(int)(h*.86f)));
  bounds.setEmpty();
  Page prev=null;
  for(Page p:path){
   p.width=width;p.slot=0;
   if(prev!=null){
    int right=prev.x+width+gap,left=prev.x-gap-width;
    boolean canRight=right+width<=w-pad&&right>=bounds.right;
    boolean canLeft=left>=pad&&left+width<=bounds.left;
    boolean next=a.tablet.tablet&&prev.slot<2&&(canRight||canLeft);
    p.slot=prev.slot+(next?1:0);
    p.x=next?(canRight?right:left):prev.x;
    p.back.setVisibility(next?View.GONE:View.VISIBLE);
   }
   p.box.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
     View.MeasureSpec.makeMeasureSpec(max,View.MeasureSpec.AT_MOST));
   p.height=Math.min(max,p.box.getMeasuredHeight());
   if(prev==null){
    if(anchor==null){p.x=(w-width)/2;p.y=(h-p.height)/2;}
    else{
     PopupBounds b=new PopupBounds(w,h,anchor.left-frame.left,anchor.top-frame.top,
       anchor.right-frame.left,anchor.bottom-frame.top,width,p.height,pad,gap,false);
     p.x=b.x;p.y=b.y;p.height=b.height;
    }
   }else if(p.slot==prev.slot){
    prev.box.setVisibility(View.INVISIBLE);
    boolean up=anchor!=null&&p.slot==0&&anchor.centerY()-frame.top>h/2;
    p.y=PopupBounds.clamp(up?prev.y+prev.height-p.height:prev.y,pad,h-pad-p.height);
   }else{
    Rect r=new Rect();prev.selected.getDrawingRect(r);prev.box.offsetDescendantRectToMyCoords(prev.selected,r);
    p.y=PopupBounds.clamp(prev.y+r.top,pad,h-pad-p.height);
   }
   p.box.setVisibility(View.VISIBLE);
   bounds.union(p.x,p.y,p.x+width,p.y+p.height);
   prev=p;
  }
  bounds.setEmpty();
  for(Page p:path)if(p.box.getVisibility()==View.VISIBLE)bounds.union(p.x,p.y,p.x+width,p.y+p.height);
  for(Page p:path){
   FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(width,p.height);
   lp.leftMargin=p.x-bounds.left;lp.topMargin=p.y-bounds.top;p.box.setLayoutParams(lp);
  }
  Window win=getWindow();WindowManager.LayoutParams params=win.getAttributes();
  params.x=bounds.left;params.y=bounds.top;params.width=bounds.width();params.height=bounds.height();
  studio.choices=last().rows;
  if(!a.tablet.tablet&&!old.isEmpty()&&old.height()!=bounds.height()&&ValueAnimator.areAnimatorsEnabled()){
   resize=ValueAnimator.ofFloat(0,1);resize.setDuration(Ui.MOTION_MS);resize.setInterpolator(Ui.EASE);
   resize.addUpdateListener(anim->{
    float f=(float)anim.getAnimatedValue();
    params.y=old.top+Math.round((bounds.top-old.top)*f);
    params.height=old.height()+Math.round((bounds.height()-old.height())*f);
    win.setAttributes(params);
   });
   resize.start();
  }else win.setAttributes(params);
  if(motion!=0)a.ui.intro(last().box,path.size()==1&&motion>0?0:motion*22,0);
 }
 @Override public boolean dispatchTouchEvent(MotionEvent event){
  int action=event.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN){startX=event.getX();startY=event.getY();swiping=false;}
  float dx=event.getX()-startX,dy=Math.abs(event.getY()-startY);
  if(action==MotionEvent.ACTION_MOVE&&!swiping&&path.size()>1&&last().back.getVisibility()==View.VISIBLE&&dx>a.dp(22)&&dx>dy*1.6f){
   MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);
   super.dispatchTouchEvent(cancel);cancel.recycle();swiping=true;
  }
  if(swiping){
   if(action==MotionEvent.ACTION_UP&&dx>a.dp(52)&&dx>dy*1.4f)back();
   return true;
  }
  return super.dispatchTouchEvent(event);
 }
}
