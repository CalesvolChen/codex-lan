package lan.codex.mobile;

import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import android.animation.ValueAnimator;
import static lan.codex.mobile.Main.*;

// One modal window owns the entire path. Pages retain their scroll views on back.
final class MenuWindow extends PopupDialog {
 final PopupAnchor target;
 final Studio studio;
 final Main a;
 final Rect anchor;
 final ArrayList<Page> path=new ArrayList<>();
 final FrameLayout surface;
 final ArrayList<FrameLayout> columns=new ArrayList<>();
 Page picking;
 android.app.Dialog child;
 boolean wide(){return !path.isEmpty()&&last().wide&&!closing();}
 ValueAnimator resize;
 int generation;
 boolean waiting;
 float startX,startY;
 boolean swiping;
 static final class Page {
  final LinearLayout box,rows;
  final View back;
  View selected;
  boolean wide;
  java.util.function.BooleanSupplier intercept;
  int x,y,width,height,slot;
  Page(LinearLayout box,LinearLayout rows,View back){
   this.box=box;this.rows=rows;this.back=back;
  }
 }
 MenuWindow(Studio s){
  super(s.a);studio=s;a=s.a;target=a.ui.origin;anchor=target==null?null:target.read(a);
  requestWindowFeature(Window.FEATURE_NO_TITLE);
  surface=new FrameLayout(a);surface.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
  surface.setOnClickListener(v->cancel());setContentView(surface);
  Window w=getWindow();w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
  // Keep the native window fixed. Only the menu columns change size.
  w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT);
  // A full-size floating window otherwise gives the gesture bar a black backdrop.
  w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
  w.setNavigationBarColor(Color.TRANSPARENT);
  w.setNavigationBarDividerColor(Color.TRANSPARENT);
  if(android.os.Build.VERSION.SDK_INT>=29)w.setNavigationBarContrastEnforced(false);
  if(android.os.Build.VERSION.SDK_INT>=30){
   int light=WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
   w.getInsetsController().setSystemBarsAppearance(Main.dark?0:light,light);
  }else if(!Main.dark){
   View decor=w.getDecorView();
   decor.setSystemUiVisibility(decor.getSystemUiVisibility()|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
  }
  w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
  surface.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
   if(wide()&&(b-t!=ob-ot||r-l!=or-ol))render(0);
  });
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
  if(child!=null)child.dismiss();
  super.dismiss();
  if(studio.sheet==this){studio.sheet=null;studio.choices=null;}
 }
 Page last(){return path.get(path.size()-1);}
 void trim(Page p){
  while(last()!=p){Page gone=path.remove(path.size()-1);columns.get(gone.slot).removeView(gone.box);}
  if(p.selected!=null){
   p.selected.setBackground(a.ui.touch(0,12));p.selected.setSelected(false);p.selected=null;
  }
 }
 @Override void fadeChildren(float value){
  for(int i=1;i<columns.size();i++)columns.get(i).setAlpha(value);
 }
 void back(){
  if(closing())return;
  if(last().intercept!=null&&last().intercept.getAsBoolean())return;
  generation++;
  if(path.size()<2){cancel();return;}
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
   if(child!=null&&child.isShowing()){trim(page);render(0);}
   else if(!waiting)cancel();
   else render(0);
  }
 }
 // Ignore delayed submenu replies if their parent has changed or closed.
 Runnable deferred(Runnable open){
  if(picking==null)return open;
  int ticket=generation;Page parent=picking;waiting=true;
  return ()->{
   if(closing()||!isShowing()||ticket!=generation||last()!=parent)return;
   picking=parent;
   try{open.run();}finally{picking=null;}
   if(last()==parent){trim(parent);render(0);}
  };
 }
 void push(Page page){
  if(path.size()>=3){a.toast("请先返回上一级");return;}
  path.add(page);render(1);
  if(!isShowing()){
   reveal(columns.get(0),anchor);
   if(target!=null)target.follow(a,surface,()->{if(isShowing()&&!closing()&&!path.isEmpty())render(0);});
  }
 }
 void render(int motion){
  if(resize!=null)resize.cancel();

  Rect frame=new Rect();
  if(target==null)a.frame.getWindowVisibleDisplayFrame(frame);
  else{target.read(a);target.frame(a,frame);}
  int w=frame.width(),h=frame.height(),pad=a.dp(8),gap=a.dp(6);
  if(wide()&&surface.getHeight()>0)h=Math.min(h,surface.getHeight());
  int small=Math.max(1,Math.min(w-2*pad,a.dp(256)));
  int max=Math.max(1,Math.min(h-pad*2,(int)(h*.86f)));
  int available=w-2*pad;
  int minLast=wide()?a.dp(352):small;
  int parents=a.tablet.tablet?Math.max(0,Math.min(path.size()-1,(available-minLast)/(small+gap))):0;
  int wideStart=path.size()-1;
  while(wideStart>0&&path.get(wideStart-1).wide)wideStart--;
  parents=Math.min(parents,wideStart);
  int first=wideStart-parents;
  int endWidth=wide()?Math.max(1,Math.min(available-parents*(small+gap),a.dp(520))):small;
  boolean leftward=anchor!=null&&anchor.centerX()-frame.left>w/2;
  // Reserve space around the existing columns before moving any parent.
  int childX=-1;
  int originalX=path.get(0).x,secondX=path.size()>1?path.get(1).x:0;
  if(parents>0&&first==0&&path.get(parents-1).width==small){
   Page root=path.get(0),near=path.get(parents-1);
   int left=Math.min(root.x,near.x),right=Math.max(root.x,near.x)+small;
   int roomLeft=left-gap-pad,roomRight=w-pad-right-gap;
   if(Math.max(roomLeft,roomRight)>=minLast){
    boolean useLeft=roomLeft>=minLast&&(roomRight<minLast||leftward);
    endWidth=Math.min(endWidth,useLeft?roomLeft:roomRight);
    childX=useLeft?left-gap-endWidth:right+gap;
   }else if(parents==2){
    parents=1;first=1;
    leftward=near.x>w/2;
    endWidth=Math.min(endWidth,available-small-gap);
   }
  }
  Page prev=null;
  for(int index=0;index<path.size();index++){
   Page p=path.get(index);
   int width=p.wide?endWidth:small;
   p.slot=Math.min(parents,Math.max(0,index-first));
   if(prev!=null){
    boolean next=p.slot!=prev.slot;
    p.x=next?(leftward?prev.x-gap-width:prev.x+prev.width+gap):prev.x;
    if(p.wide&&!next)p.x=prev.wide?prev.x:(w-width)/2;
    p.back.setVisibility(next&&!p.wide?View.GONE:View.VISIBLE);
   }
   p.width=width;
   p.box.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
     View.MeasureSpec.makeMeasureSpec(max,View.MeasureSpec.AT_MOST));
   p.height=Math.min(max,Math.max(p.wide?a.dp(236):0,p.box.getMeasuredHeight()));
   if(p.wide){
    if(prev==null)p.x=(w-width)/2;
    p.y=(h-p.height)/2;
   }else if(prev==null){
    if(anchor==null){p.x=(w-width)/2;p.y=(h-p.height)/2;}
    else{
     PopupBounds b=new PopupBounds(w,h,anchor.left-frame.left,anchor.top-frame.top,
       anchor.right-frame.left,anchor.bottom-frame.top,width,p.height,pad,gap,false);
     p.x=b.x;p.y=b.y;p.height=b.height;
    }
   }else if(p.slot==prev.slot){
    boolean up=anchor!=null&&p.slot==0&&anchor.centerY()-frame.top>h/2;
    p.y=PopupBounds.clamp(up?prev.y+prev.height-p.height:prev.y,pad,h-pad-p.height);
   }else{
    Rect r=new Rect();prev.selected.getDrawingRect(r);prev.box.offsetDescendantRectToMyCoords(prev.selected,r);
    p.y=PopupBounds.clamp(prev.y+r.top,pad,h-pad-p.height);
   }

   if(childX>=0){
    if(index==path.size()-1)p.x=childX;
    else p.x=index==0?originalX:secondX;
   }else if(index==first&&parents>0){
    int extra=(parents-1)*(small+gap)+gap+endWidth;
    p.x=PopupBounds.clamp(p.x,pad+(leftward?extra:0),w-pad-width-(leftward?0:extra));
   }
   prev=p;
  }
  while(columns.size()<=last().slot){
   FrameLayout col=new FrameLayout(a);col.setBackground(a.bg(a.ui.panel,20));
   col.setClickable(true);col.setElevation(a.dp(3));col.setClipToOutline(true);
   columns.add(col);surface.addView(col);
  }
  for(int i=0;i<columns.size();i++)columns.get(i).setVisibility(i<=last().slot?View.VISIBLE:View.GONE);
  for(int i=0;i<path.size();i++){
   Page p=path.get(i);FrameLayout col=columns.get(p.slot);
   boolean active=i+1==path.size()||path.get(i+1).slot!=p.slot;
   if(last().wide&&last().slot==0&&p!=last())active=false;
   if(p.box.getParent()!=col){
    if(p.box.getParent()!=null)((ViewGroup)p.box.getParent()).removeView(p.box);
    col.addView(p.box,new FrameLayout.LayoutParams(p.width,p.height));
   }
   p.box.setVisibility(active?View.VISIBLE:View.INVISIBLE);
   if(!active)continue;
   if(p.box.getLayoutParams().height!=p.height||p.box.getLayoutParams().width!=p.width)
    p.box.setLayoutParams(new FrameLayout.LayoutParams(p.width,p.height));
   place(col,p,motion!=0&&p==last()&&!a.tablet.tablet);
  }
  studio.choices=last().rows;
  // Never replay the entrance animation on the panel or on retained ancestors.
  if(motion!=0&&isShowing()&&ValueAnimator.areAnimatorsEnabled()){
   View content=last().box;
   int shift=motion*14;
   if(motion>0&&path.size()>1){
    Page parent=path.get(path.size()-2);
    if(last().slot!=parent.slot)shift=last().x>parent.x?-10:10;
   }
   content.animate().cancel();content.setTranslationX(a.dp(shift));content.setAlpha(.72f);
   content.animate().translationX(0).alpha(1).setDuration(Ui.MOTION_MS).setInterpolator(Ui.EASE);
  }
 }
 void place(FrameLayout col,Page page,boolean animate){
  FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)col.getLayoutParams();
  if(lp.width==page.width&&lp.height==page.height&&lp.leftMargin==page.x&&lp.topMargin==page.y)return;
  int oldTop=lp.topMargin,oldHeight=lp.height;
  lp.leftMargin=page.x;lp.width=page.width;
  if(animate&&oldHeight>0&&ValueAnimator.areAnimatorsEnabled()){
   resize=ValueAnimator.ofFloat(0,1);resize.setDuration(Ui.MOTION_MS);resize.setInterpolator(Ui.EASE);
   resize.addUpdateListener(anim->{
    float f=(float)anim.getAnimatedValue();
    lp.topMargin=oldTop+Math.round((page.y-oldTop)*f);
    lp.height=oldHeight+Math.round((page.height-oldHeight)*f);
    col.setLayoutParams(lp);
   });
   resize.start();
  }else{
   lp.topMargin=page.y;lp.height=page.height;col.setLayoutParams(lp);
  }
 }
 @Override public boolean dispatchTouchEvent(MotionEvent event){
  if(closing())return true;
  int action=event.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN){startX=event.getX();startY=event.getY();swiping=false;}
  float dx=event.getX()-startX,dy=Math.abs(event.getY()-startY);
  if(action==MotionEvent.ACTION_MOVE&&!swiping&&(last().intercept!=null||path.size()>1)&&(!wide()||(startX>=last().x&&startX<last().x+a.dp(28)))&&last().back.getVisibility()==View.VISIBLE&&dx>a.dp(22)&&dx>dy*1.6f){
   MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);
   super.dispatchTouchEvent(cancel);cancel.recycle();swiping=true;
  }
  if(swiping){
   View content=last().box;
   if(action==MotionEvent.ACTION_MOVE&&ValueAnimator.areAnimatorsEnabled()){
    float fraction=Math.max(0,Math.min(1,dx/a.dp(100)));
    content.animate().cancel();content.setTranslationX(a.dp(30)*fraction);content.setAlpha(1-.24f*fraction);
   }
   if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
    swiping=false;
    if(action==MotionEvent.ACTION_UP&&dx>a.dp(52)&&dx>dy*1.4f){content.setTranslationX(0);content.setAlpha(1);back();}
    else content.animate().translationX(0).alpha(1).setDuration(130).setInterpolator(Ui.EASE);
   }
   return true;
  }
  return super.dispatchTouchEvent(event);
 }
}
