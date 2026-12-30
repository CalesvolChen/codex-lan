package lan.codex.mobile;

import android.app.*;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.util.function.Consumer;
import static lan.codex.mobile.Main.*;

final class ActionSheet {
 static void position(Main a,Window window,View box,android.graphics.Rect origin,float ratio,boolean tall,int maxWidth){
  position(a,window,box,origin,ratio,tall,maxWidth,true);
 }
 static void position(Main a,Window window,View box,android.graphics.Rect origin,float ratio,boolean tall,int maxWidth,boolean allowSide){
  android.graphics.Rect frame=new android.graphics.Rect();a.frame.getWindowVisibleDisplayFrame(frame);
  int pad=a.dp(8),gap=a.dp(6);
  int width=Math.max(1,Math.min(frame.width()-2*pad,a.dp(Math.min(maxWidth,maxWidth<=380?292:368))));
  int limit=Math.max(1,(int)(frame.height()*ratio));
  box.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
    View.MeasureSpec.makeMeasureSpec(limit,tall?View.MeasureSpec.EXACTLY:View.MeasureSpec.AT_MOST));
  PopupBounds bounds=new PopupBounds(frame.width(),frame.height(),origin.left-frame.left,origin.top-frame.top,
    origin.right-frame.left,origin.bottom-frame.top,width,box.getMeasuredHeight(),pad,gap,allowSide);
  window.setGravity(Gravity.TOP|Gravity.LEFT);
  WindowManager.LayoutParams p=window.getAttributes();
  p.x=bounds.x;p.y=bounds.y;p.width=width;p.height=bounds.height;window.setAttributes(p);
 }
 static void open(Studio s,String title,String[] names,Consumer<Integer> pick,String icons){
  open(s,title,names,pick,icons,null);
 }
 static void open(Studio s,String title,String[] names,Consumer<Integer> pick,String icons,String[] shortcuts){
  open(s,title,names,pick,icons,shortcuts,null);
 }
 static void open(Studio s,String title,String[] names,Consumer<Integer> pick,String icons,String[] shortcuts,Studio.Menu spec){
  Main a=s.a;Ui ui=a.ui;
  if(a.isFinishing()||a.isDestroyed()||s.w.locked)return;
  MenuWindow current=s.sheet instanceof MenuWindow?(MenuWindow)s.sheet:null;
  boolean nested=current!=null&&current.picking!=null;
  if(!nested){s.close();a.hide();}
  MenuWindow d=nested?current:new MenuWindow(s);s.sheet=d;
  LinearLayout box=a.box(true);box.setBackground(a.bg(ui.panel,20));a.pad(box,8,7);
  LinearLayout head=a.box(false);a.add(box,head,-1,-2);
  ImageView back=ui.action("back","返回上一级",19,INK,d::back);
  back.setVisibility(View.GONE);a.add(head,back,40,44);
  TextView label=ui.heading(title,16);a.one(label);a.pad(label,12,10);a.fill(head,label);
  ScrollView sc=new ScrollView(a);sc.setVerticalScrollBarEnabled(false);
  LinearLayout rows=a.box(true);sc.addView(rows);a.add(box,sc,-1,-2);
  MenuWindow.Page page=new MenuWindow.Page(box,rows,back);
  String[] keys=icons.isEmpty()?new String[0]:icons.split(" ");
  int first=0;
  if(shortcuts!=null){
   LinearLayout grid=a.box(false);a.pad(grid,4,0);a.gap(rows,4);a.add(rows,grid,-1,-2);a.gap(rows,10);
   first=shortcuts.length;
   for(int j=0;j<first;j++){
    int i=j;String key=keys[i];
    TextView tile=a.button(shortcuts[i],a.LIGHT,INK,()->{d.dismiss();pick.accept(i);});
    tile.setBackground(ui.touch(a.LIGHT,16));tile.setTextSize(13);tile.setContentDescription(names[i]);tile.setMinimumHeight(a.dp(76));
    tile.setCompoundDrawablesRelativeWithIntrinsicBounds(null,ui.icon(key,key.equals("folder")?a.BLUE:INK,22),null,null);
    tile.setCompoundDrawablePadding(a.dp(7));a.pad(tile,3,12);
    if(i>0)a.space(grid,8);a.fill(grid,tile);
   }
  }
  for(int n=first;n<names.length;n++){
   int i=n;String name=names[n],key=i<keys.length?keys[i]:"";
   boolean split=key.startsWith("|");if(split)key=key.substring(1);
   if(split){a.gap(rows,7);a.line(rows);a.gap(rows,7);}
   if(spec!=null&&spec.controls.containsKey(i)){
    spec.controls.get(i).accept(rows);continue;
   }
   boolean branch=key.endsWith(">");
   if(branch)key=key.substring(0,key.length()-1);
   boolean destructive=name.startsWith("停止当前")||name.startsWith("移入")||name.startsWith("清除");
   int color=destructive?ui.danger:INK;
   TextView t=a.txt(name,16,color,false);
   int splitAt=name.indexOf('\n');
   if(splitAt<0&&name.startsWith("/"))splitAt=name.indexOf("    ");
   if(splitAt>0){
    android.text.SpannableString rich=new android.text.SpannableString(name);
    rich.setSpan(new android.text.style.ForegroundColorSpan(GREY),splitAt,name.length(),33);
    rich.setSpan(new android.text.style.RelativeSizeSpan(.84f),splitAt,name.length(),33);
    t.setText(rich);t.setLineSpacing(a.dp(4),1.04f);
   }
   t.setMinHeight(a.dp(48));a.pad(t,11,9);t.setGravity(Gravity.CENTER_VERTICAL);t.setMaxLines(5);
   t.setEllipsize(android.text.TextUtils.TruncateAt.END);t.setBackground(ui.touch(0,14));
   if(key.startsWith("project:")){
    t.setCompoundDrawablesRelativeWithIntrinsicBounds(ui.projectIcon(Integer.parseInt(key.substring(8)),20),null,null,null);
    t.setCompoundDrawablePadding(a.dp(10));
   }else if(!key.isEmpty())ui.lead(t,key,destructive?color:key.equals("folder")?a.BLUE:INK,19,10);
   if(branch)t.setCompoundDrawablesRelativeWithIntrinsicBounds(t.getCompoundDrawablesRelative()[0],null,ui.icon("right",GREY,15),null);
   t.setOnClickListener(v->{
    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    d.pick(page,v,()->pick.accept(i));
   });
   a.add(rows,t,-1,-2);
  }
  d.push(page);
 }
 static void present(Main a,Dialog d,LinearLayout box,View top,float ratio,boolean tall,boolean outside){
  present(a,d,box,top,ratio,tall,outside,520,.28f);
 }
 static void present(Main a,Dialog d,LinearLayout box,View top,float ratio,boolean tall,boolean outside,int maxWidth,float dim){
  Ui ui=a.ui;
  d.setContentView(box);Window window=d.getWindow();
  if(!a.ws.get("lock").isEmpty())window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  if(ui.origin!=null){
   window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
   window.setDimAmount(.08f);window.setWindowAnimations(0);d.setCanceledOnTouchOutside(outside);
   android.graphics.Rect origin=ui.origin;
   Runnable position=()->position(a,window,box,origin,ratio,tall,maxWidth,!(d instanceof Panel&&((Panel)d).verticalOnly));
   position.run();d.show();ui.intro(box,0,window.getAttributes().y==0?0:4);
   // Keep the popover attached when the keyboard opens or closes.
   android.view.ViewTreeObserver.OnGlobalLayoutListener listener=new android.view.ViewTreeObserver.OnGlobalLayoutListener(){
    final android.graphics.Rect last=new android.graphics.Rect(),now=new android.graphics.Rect();
    public void onGlobalLayout(){
     a.frame.getWindowVisibleDisplayFrame(now);
     if(!now.equals(last)){last.set(now);position.run();}
    }
   };
   a.frame.getViewTreeObserver().addOnGlobalLayoutListener(listener);
   box.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
    public void onViewAttachedToWindow(View v){}
    public void onViewDetachedFromWindow(View v){
     a.frame.getViewTreeObserver().removeOnGlobalLayoutListener(listener);
    }
   });
   return;
  }
  boolean centered=a.tablet.desktop();
  window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));window.setGravity(centered?Gravity.CENTER:Gravity.BOTTOM);window.setDimAmount(dim);
  window.setWindowAnimations(0);d.setCanceledOnTouchOutside(outside);d.show();
  android.util.DisplayMetrics metrics=a.getResources().getDisplayMetrics();
  int width=Math.min(a.dp(maxWidth),(a.frame.getWidth()>0?a.frame.getWidth():metrics.widthPixels)-a.dp(16));
  int max=(int)((a.frame.getHeight()>0?a.frame.getHeight():metrics.heightPixels)*ratio);
  box.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(max,tall?View.MeasureSpec.EXACTLY:View.MeasureSpec.AT_MOST));
  WindowManager.LayoutParams params=window.getAttributes();params.y=centered?0:a.dp(8);window.setAttributes(params);
  window.setLayout(width,Math.min(max,box.getMeasuredHeight()));ui.intro(box,0,18);
  if(centered)return;
  top.setOnTouchListener(new View.OnTouchListener(){
   float y;
   public boolean onTouch(View v,MotionEvent e){
    int k=e.getActionMasked();
    if(k==MotionEvent.ACTION_DOWN){box.animate().cancel();box.setAlpha(1);y=e.getRawY();}
    if(k==MotionEvent.ACTION_MOVE)box.setTranslationY(Math.max(0,(e.getRawY()-y)*.8f));
    if(k==MotionEvent.ACTION_UP&&e.getRawY()-y>a.dp(62))d.cancel();
    else if(k==MotionEvent.ACTION_UP||k==MotionEvent.ACTION_CANCEL)box.animate().translationY(0).setDuration(Ui.MOTION_MS);
    return true;
   }
  });
 }
}
