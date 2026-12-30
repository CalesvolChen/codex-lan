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
  android.graphics.Rect frame=new android.graphics.Rect();a.frame.getWindowVisibleDisplayFrame(frame);
  int pad=a.dp(8),gap=a.dp(6);
  int width=Math.max(1,Math.min(frame.width()-2*pad,a.dp(maxWidth<=380?292:Math.min(maxWidth,368))));
  int limit=Math.max(1,(int)(frame.height()*ratio));
  box.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
    View.MeasureSpec.makeMeasureSpec(limit,tall?View.MeasureSpec.EXACTLY:View.MeasureSpec.AT_MOST));
  PopupBounds bounds=new PopupBounds(frame.width(),frame.height(),origin.left-frame.left,origin.top-frame.top,
    origin.right-frame.left,origin.bottom-frame.top,width,box.getMeasuredHeight(),pad,gap);
  window.setGravity(Gravity.TOP|Gravity.LEFT);
  WindowManager.LayoutParams p=window.getAttributes();
  p.x=bounds.x;p.y=bounds.y;p.width=width;p.height=bounds.height;window.setAttributes(p);
 }
 static void open(Studio s,String title,String[] names,Consumer<Integer> pick,String icons){
  open(s,title,names,pick,icons,null);
 }
 static void open(Studio s,String title,String[] names,Consumer<Integer> pick,String icons,String[] shortcuts){
  Main a=s.a;Ui ui=a.ui;
  if(a.isFinishing()||a.isDestroyed()||s.w.locked)return;
  s.close();a.hide();Dialog d=s.sheet=new Dialog(a);d.requestWindowFeature(Window.FEATURE_NO_TITLE);
  LinearLayout box=a.box(true);box.setBackground(a.bg(WHITE,26));a.pad(box,12,9);
  LinearLayout top=a.box(true);top.setGravity(Gravity.CENTER_HORIZONTAL);
  if(ui.origin==null&&!a.tablet.desktop()){View grip=new View(a);grip.setBackground(a.bg(ui.mix(WHITE,INK,.21f),3));a.add(top,grip,36,4);}
  a.gap(top,6);
  LinearLayout head=a.box(false);head.setPadding(a.dp(11),0,0,0);
  TextView label=ui.heading(title,18);label.setMaxLines(3);label.setEllipsize(android.text.TextUtils.TruncateAt.END);a.pad(label,0,10);a.fill(head,label);
  if(ui.origin==null){a.space(head,10);a.add(head,ui.action("clear","关闭",20,GREY,d::dismiss),44,44);}
  else a.space(head,11);
  a.add(top,head,-1,-2);a.add(box,top,-1,-2);
  a.gap(box,5);
  ScrollView sc=new ScrollView(a);sc.setVerticalScrollBarEnabled(false);LinearLayout rows=s.choices=a.box(true);sc.addView(rows);box.addView(sc,new LinearLayout.LayoutParams(-1,-2));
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
   t.setMinHeight(a.dp(52));a.pad(t,12,12);t.setGravity(Gravity.CENTER_VERTICAL);t.setMaxLines(5);
   t.setEllipsize(android.text.TextUtils.TruncateAt.END);t.setBackground(ui.touch(0,14));
   if(key.startsWith("project:")){
    t.setCompoundDrawablesRelativeWithIntrinsicBounds(ui.projectIcon(Integer.parseInt(key.substring(8)),20),null,null,null);
    t.setCompoundDrawablePadding(a.dp(16));
   }else if(!key.isEmpty())ui.lead(t,key,destructive?color:key.equals("folder")?a.BLUE:INK,20,16);
   t.setOnClickListener(v->ui.from(v,()->{v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);d.dismiss();pick.accept(i);}));
   a.add(rows,t,-1,-2);
  }
  a.gap(rows,12);
  present(a,d,box,top,.81f,false,true);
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
   Runnable position=()->position(a,window,box,origin,ratio,tall,maxWidth);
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
