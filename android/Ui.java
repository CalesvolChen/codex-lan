package lan.codex.mobile;

import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import static lan.codex.mobile.Main.*;

// Shared visual language. All icon paths are expressed on the same 24 dp grid.
final class Ui {
 final Main a;
 int line,soft,panel,hint,danger;
 PopupAnchor origin;
 void from(View source,Runnable action){
  PopupAnchor anchor=new PopupAnchor(a,source);
  withOrigin(anchor.rect.isEmpty()?null:anchor,action);
 }
 void withOrigin(PopupAnchor anchor,Runnable action){
  PopupAnchor previous=origin;origin=anchor;
  try{action.run();}finally{origin=previous;}
 }
 Ui(Main a){this.a=a;}
 void theme(){
  line=dark?0xff393c42:0xffe6e8ed;
  soft=dark?0xff202226:0xfff8f9fb;
  panel=dark?0xff25272b:WHITE;
  hint=dark?0xffa0a5af:0xff747982;
  danger=dark?0xffff9389:0xffbf3933;
 }
 int mix(int from,int to,float amount){
  return Color.rgb((int)(Color.red(from)*(1-amount)+Color.red(to)*amount),
   (int)(Color.green(from)*(1-amount)+Color.green(to)*amount),
   (int)(Color.blue(from)*(1-amount)+Color.blue(to)*amount));
 }
 int shade(int ink){return mix(WHITE,ink,dark?.14f:.09f);}
 GradientDrawable border(int fill,int edge,int radius){
  GradientDrawable d=a.bg(fill,radius);d.setStroke(Math.max(1,a.dp(1)),edge);return d;
 }
 StateListDrawable checked(Drawable on,Drawable off){
  StateListDrawable states=new StateListDrawable();
  states.addState(new int[]{android.R.attr.state_checked},on);
  states.addState(new int[0],off);
  return states;
 }
 Switch toggle(){
  Switch v=new Switch(a);
  v.setShowText(false);v.setSplitTrack(false);
  v.setTrackTintList(null);v.setThumbTintList(null);
  GradientDrawable on=a.bg(a.BLUE,14),off=a.bg(mix(WHITE,INK,.24f),14);
  on.setSize(a.dp(46),a.dp(26));off.setSize(a.dp(46),a.dp(26));
  v.setTrackDrawable(checked(on,off));
  GradientDrawable knob=a.bg(Color.WHITE,10);knob.setSize(a.dp(20),a.dp(20));
  // Switch subtracts InsetDrawable optical insets from the track itself.
  LayerDrawable thumb=new LayerDrawable(new Drawable[]{knob});
  int gap=a.dp(3);
  thumb.setLayerInset(0,gap,gap,gap,gap);
  v.setThumbDrawable(thumb);
  v.setSwitchMinWidth(a.dp(46));v.setSwitchPadding(a.dp(12));
  v.setBackground(touch(0,10));
  return v;
 }
 CheckBox checkBox(){
  CheckBox row=new CheckBox(a);
  GradientDrawable fill=a.bg(a.BLUE,6),edge=border(0,mix(WHITE,INK,.42f),6);
  fill.setSize(a.dp(20),a.dp(20));edge.setSize(a.dp(20),a.dp(20));
  LayerDrawable mark=new LayerDrawable(new Drawable[]{fill,icon("check",Color.WHITE,16)});
  mark.setLayerInset(1,a.dp(2),a.dp(2),a.dp(2),a.dp(2));
  row.setButtonTintList(null);
  row.setButtonDrawable(new InsetDrawable(checked(mark,edge),a.dp(8)));
  row.setBackground(touch(0,12));
  return row;
 }
 Drawable touch(int fill,int radius){
  int ripple=(fill==INK?WHITE:INK)&0xffffff;
  return new RippleDrawable(ColorStateList.valueOf(ripple|0x22000000),a.bg(fill,radius),a.bg(Color.WHITE,radius));
 }
 // Bind feedback to the accepted click, never DOWN, so scrolling and cancelled taps stay quiet.
 static void tap(View view){
  if(view.isEnabled())view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
 }
 static void click(View view,View.OnClickListener action){
  if(action==null){view.setOnClickListener(null);return;}
  if(view.getBackground()==null&&view.getContext() instanceof Main)
   view.setBackground(((Main)view.getContext()).ui.touch(0,12));
  view.setOnClickListener(v->{
   if(!v.isEnabled())return;
   tap(v);action.onClick(v);
  });
 }
 static final int MOTION_MS=160;
 static final android.view.animation.Interpolator EASE=new android.view.animation.PathInterpolator(.2f,.65f,.2f,1);
 void intro(View view,int dx,int dy){
  if(!ValueAnimator.areAnimatorsEnabled())return;
  view.animate().cancel();view.setAlpha(.65f);view.setTranslationY(a.dp(dy));view.setTranslationX(a.dp(dx));
  view.animate().translationX(0).translationY(0).alpha(1).setDuration(MOTION_MS).setInterpolator(EASE);
 }
 void show(View v,boolean visible){
  int state=visible?View.VISIBLE:View.GONE;
  if(v.getVisibility()==state)return;
  v.setVisibility(state);if(visible)intro(v,0,4);
 }
 LinearLayout.LayoutParams inset(int h,int x,int y){
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,h>0?a.dp(h):h);
  lp.setMargins(a.dp(x),a.dp(y),a.dp(x),a.dp(y));return lp;
 }
 TextView menuRow(String text,String glyph,int color,Runnable pick){
  TextView v=a.txt(text,17,color,false);
  v.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);a.pad(v,15,10);
  v.setMinHeight(a.dp(54));v.setBackground(touch(0,16));lead(v,glyph,color,23,17);
  v.setFocusable(true);
  Ui.click(v,x->from(x,pick));
  return v;
 }
 void paintUnderline(View tab,TextView label,View mark,boolean selected){
  tab.setSelected(selected);label.setTextColor(selected?a.INK:a.GREY);
  label.setTypeface(selected?android.graphics.Typeface.DEFAULT_BOLD:android.graphics.Typeface.DEFAULT);
  mark.setBackground(a.bg(selected?a.INK:0,2));
 }
 void paintSegment(TextView tab,boolean selected){
  tab.setSelected(selected);tab.setTextColor(selected?a.INK:a.GREY);
  tab.setBackground(a.ui.touch(selected?a.ui.panel:0,11));
  tab.setElevation(selected?a.dp(1):0);
 }
 TextView heading(String text,int size){
  TextView t=a.txt(text,size,INK,true);t.setTypeface(Typeface.DEFAULT_BOLD);t.setLetterSpacing(-.015f);return t;
 }
 TextView center(String text,int size,int color){
  TextView t=a.txt(text,size,color,false);t.setGravity(Gravity.CENTER);t.setLineSpacing(a.dp(4),1.06f);return t;
 }
 Icon icon(String name,int color,int size){return new Icon(name,color,a.dp(size));}
 void lead(TextView v,String name,int color,int size,int gap){
  v.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(name,color,size),null,null,null);
  v.setCompoundDrawablePadding(a.dp(gap));
 }
 void trail(TextView v,String name,int color,int size){
  v.setCompoundDrawablesRelativeWithIntrinsicBounds(null,null,icon(name,color,size),null);
  v.setCompoundDrawablePadding(a.dp(5));
 }
 ImageView glyph(String name,int color,int size){
  ImageView v=new ImageView(a);v.setImageDrawable(icon(name,color,size));v.setScaleType(ImageView.ScaleType.CENTER);return v;
 }
 ImageView action(String name,String description,int size,int color,Runnable click){
  ImageView v=glyph(name,color,size);v.setContentDescription(description);v.setTooltipText(description);
  v.setBackground(touch(0,24));Ui.click(v,x->from(x,click));v.setFocusable(true);return v;
 }
 Icon projectIcon(int hash,int size){
  int[] colors=dark?new int[]{0xff84acff,0xff65d3b6,0xffc7a2ff,0xfff2ae72,0xff86bfda}:
   new int[]{0xff4479ea,0xff1eaa8c,0xff9368db,0xffe49941,0xff469fc5};
  return icon("folder",colors[Math.floorMod(hash,colors.length)],size);
 }
 ImageView folder(String id,int size){
  if(id.equals("none"))return glyph("chat",GREY,size);
  ImageView v=new ImageView(a);v.setImageDrawable(projectIcon(id.hashCode(),size));v.setScaleType(ImageView.ScaleType.CENTER);return v;
 }
 LinearLayout search(EditText e,Runnable clear){
  LinearLayout row=a.box(false);row.setBackground(a.bg(LIGHT,16));row.setPadding(a.dp(14),0,a.dp(3),0);
  a.add(row,glyph("search",GREY,20),22,42);a.space(row,9);
  e.setSingleLine();e.setTextSize(15);a.fill(row,e);
  // The icon and padding belong to the search field too. The clear button handles its own taps.
  row.setOnClickListener(v->{
   if(e.requestFocus())e.getContext().getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(e,0);
  });
  row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
  ImageView x=action("clear","清空搜索",18,GREY,clear);a.add(row,x,40,42);
  // Reserve the clear button slot so the text and caret never reflow as it fades.
  x.setVisibility(e.length()>0?View.VISIBLE:View.INVISIBLE);
  x.setAlpha(e.length()>0?1:0);
  e.addTextChangedListener(new android.text.TextWatcher(){
   public void beforeTextChanged(CharSequence s,int p,int b,int c){}
   public void onTextChanged(CharSequence s,int p,int b,int c){}
   boolean visible=e.length()>0;
   public void afterTextChanged(android.text.Editable s){
    boolean next=s.length()>0;if(next==visible)return;
    visible=next;x.animate().cancel();x.setEnabled(next);
    if(!x.isAttachedToWindow()||!ValueAnimator.areAnimatorsEnabled()){
     x.setAlpha(next?1:0);x.setScaleX(1);x.setScaleY(1);
     x.setVisibility(next?View.VISIBLE:View.INVISIBLE);return;
    }
    if(next){
     if(x.getVisibility()!=View.VISIBLE){x.setScaleX(.84f);x.setScaleY(.84f);}
     x.setVisibility(View.VISIBLE);
    }
    float scale=next?1:.84f;
    x.animate().alpha(next?1:0).scaleX(scale).scaleY(scale).setDuration(next?140:100)
     .setInterpolator(EASE).withEndAction(()->{if(!visible)x.setVisibility(View.INVISIBLE);});
   }
  });
  return row;
 }

 static final class Icon extends Drawable {
  final String name;final int size,color;
  final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  final Path path=new Path();
  Icon(String name,int color,int size){
   this.name=name;this.size=size;this.color=color;
   p.setColor(color);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
  }
  public int getIntrinsicWidth(){return size;}
  public int getIntrinsicHeight(){return size;}
  public void setAlpha(int alpha){p.setAlpha(alpha);invalidateSelf();}
  public void setColorFilter(ColorFilter f){p.setColorFilter(f);invalidateSelf();}
  public int getOpacity(){return PixelFormat.TRANSLUCENT;}
  void lines(Canvas c,float... xy){
   path.rewind();path.moveTo(xy[0],xy[1]);
   for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);
   c.drawPath(path,p);
  }
  void rect(Canvas c,float x,float y,float x2,float y2,float r){c.drawRoundRect(x,y,x2,y2,r,r,p);}
  public void draw(Canvas c){
   Rect b=getBounds();int save=c.save();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);path.rewind();
   switch(name){
    case "dot":p.setStyle(Paint.Style.FILL);c.drawCircle(12,12,9,p);break;
    case "keyboard":
     rect(c,1.5f,5,22.5f,19,3);p.setStrokeWidth(1.9f);
     for(int y=9;y<=12;y+=3)for(int x=6;x<=18;x+=3)c.drawPoint(x,y,p);
     lines(c,8,15.5f,16,15.5f);break;
    case "columns":rect(c,2,4,22,20,4);lines(c,8,4,8,20);lines(c,16,4,16,20);break;
    case "sidebar":rect(c,2,4,22,20,3);lines(c,9,4,9,20);lines(c,5,8,6,8);lines(c,5,11,6,11);break;
    case "menu":lines(c,3,7,21,7);lines(c,3,16,15,16);break;
    case "more":p.setStyle(Paint.Style.FILL);for(int x=5;x<22;x+=7)c.drawCircle(x,12,1.65f,p);break;
    case "search":c.drawCircle(10.5f,10.5f,7.2f,p);lines(c,16,16,21,21);break;
    case "compose":path.moveTo(12,4);path.lineTo(7,4);path.quadTo(3,4,3,8);path.lineTo(3,17);path.quadTo(3,21,7,21);path.lineTo(16,21);path.quadTo(20,21,20,17);path.lineTo(20,12);c.drawPath(path,p);
     lines(c,10,14,11,10,18.5f,2.5f,21.5f,5.5f,14,13,10,14);break;
    case "crop":lines(c,6,3,6,18,21,18);lines(c,3,6,18,6,18,21);break;
    case "rotate":rect(c,4,10,14,20,1.5f);c.drawArc(0,4,20,24,0,-90,false,p);lines(c,13,1.5f,10,4,13,6.5f);break;
    case "edit":lines(c,4,20,5,15,17,3,21,7,9,19,4,20);lines(c,14,6,18,10);break;
    case "tasks":rect(c,3,3,21,21,5);lines(c,7,12,10.5f,15.5f,17,9);break;
    case "folder":
     p.setStyle(Paint.Style.FILL);path.moveTo(1,7);path.quadTo(1,3.5f,4.5f,3.5f);path.lineTo(9,3.5f);path.quadTo(10,3.5f,11,4.5f);path.lineTo(13,6.5f);
     path.lineTo(19.5f,6.5f);path.quadTo(23,6.5f,23,10);path.lineTo(23,17);path.quadTo(23,20.5f,19.5f,20.5f);path.lineTo(4.5f,20.5f);path.quadTo(1,20.5f,1,17);path.close();c.drawPath(path,p);
     p.setColor(0x55ffffff);rect(c,1,8.6f,23,20.5f,3.2f);p.setColor(color);break;
    case "chat":rect(c,2,4,22,20,5);lines(c,7,10,17,10);lines(c,7,14,13,14);break;
    case "expand":lines(c,7,7,12,2,17,7);lines(c,7,17,12,22,17,17);break;
    case "collapse":lines(c,7,3,12,8,17,3);lines(c,7,21,12,16,17,21);break;
    case "right":case "down":case "back":case "up":
     if(name.equals("right"))c.rotate(-90,12,12);if(name.equals("back"))c.rotate(90,12,12);if(name.equals("up"))c.rotate(180,12,12);
     lines(c,6,9,12,15,18,9);break;
    case "gauge":c.drawArc(2.5f,4,21.5f,23,150,240,false,p);lines(c,12,14,17,9);c.drawCircle(12,14,1.3f,p);break;
    case "clock":c.drawCircle(12,12,9,p);lines(c,12,6,12,12,16,14);break;
    case "approval":c.drawCircle(12,12,9,p);lines(c,12,7,12,12);p.setStrokeWidth(2.6f);c.drawPoint(12,16.4f,p);break;
    case "running":c.drawArc(3,3,21,21,-70,265,false,p);p.setStyle(Paint.Style.FILL);c.drawCircle(12,12,3,p);break;
    case "pin":c.rotate(40,12,12);lines(c,6,3,18,3);lines(c,8,3,8,10,5,14,19,14,16,10,16,3);lines(c,12,14,12,22);break;
    case "check":lines(c,4,12,10,18,20,6);break;
    case "clear":lines(c,6,6,18,18);lines(c,18,6,6,18);break;
    case "plus":lines(c,4,12,20,12);lines(c,12,4,12,20);break;
    case "refresh":c.drawArc(3.5f,3.5f,20.5f,20.5f,0,320,false,p);lines(c,19,3,19,8,14,8);break;
    case "reset":c.drawArc(3.5f,3.5f,20.5f,20.5f,180,-320,false,p);lines(c,5,3,5,8,10,8);break;
    case "pause":p.setStyle(Paint.Style.FILL);rect(c,5,4,10,20,1.8f);rect(c,14,4,19,20,1.8f);break;
    case "save":lines(c,12,3,12,15);lines(c,7,10,12,15,17,10);lines(c,4,15,4,20,20,20,20,15);break;
    case "fullscreen":lines(c,3,9,3,4,9,4);lines(c,15,4,21,4,21,9);lines(c,21,15,21,20,15,20);lines(c,9,20,3,20,3,15);break;
    case "restore":lines(c,3,9,9,9,9,4);lines(c,15,4,15,9,21,9);lines(c,21,15,15,15,15,20);lines(c,9,20,9,15,3,15);break;
    case "play":p.setStyle(Paint.Style.FILL);lines(c,6,3,21,12,6,21,6,3);break;
    case "transcript":lines(c,3,10,3,14);lines(c,7,5,7,19);lines(c,11,8,11,16);lines(c,15,7,22,7);lines(c,15,12,22,12);lines(c,15,17,19,17);break;
    case "bolt":p.setStyle(Paint.Style.FILL);lines(c,14,1,3,14,10,14,9,23,21,9,14,9,14,1);break;
    case "mic":rect(c,8.5f,2,15.5f,15,3.5f);c.drawArc(5,5,19,19,0,180,false,p);lines(c,12,19,12,22);break;
    case "tools":lines(c,3,7,6,7);lines(c,12,7,21,7);lines(c,3,17,12,17);lines(c,18,17,21,17);c.drawCircle(9,7,3,p);c.drawCircle(15,17,3,p);break;
    case "stop":p.setStyle(Paint.Style.FILL);rect(c,5.5f,5.5f,18.5f,18.5f,2);break;
    case "send":case "latest":if(name.equals("latest"))c.rotate(180,12,12);p.setStrokeWidth(2.1f);lines(c,5,11,12,4,19,11);lines(c,12,4,12,20);break;
    case "copy":rect(c,8,8,21,21,3);path.moveTo(4,16);path.quadTo(2.5f,15.5f,2.5f,13);path.lineTo(2.5f,6);path.quadTo(2.5f,2.5f,6,2.5f);path.lineTo(13,2.5f);path.quadTo(15.5f,2.5f,16,4.5f);c.drawPath(path,p);break;
    case "select":lines(c,3,8,3,4,21,4,21,8);lines(c,12,4,12,20);lines(c,8,20,16,20);break;
    case "quote":lines(c,9,5,3,11,9,17);path.moveTo(3,11);path.lineTo(13,11);path.quadTo(21,11,21,20);c.drawPath(path,p);break;
    case "volume":lines(c,3,9,7,9,12,5,12,19,7,15,3,15,3,9);c.drawArc(9,7,18,17,-52,104,false,p);c.drawArc(5,3,22,21,-48,96,false,p);break;
    case "branch":c.drawCircle(6,5,2.5f,p);c.drawCircle(6,19,2.5f,p);c.drawCircle(18,5,2.5f,p);lines(c,6,8,6,16);path.moveTo(18,8);path.quadTo(18,14,7,14);c.drawPath(path,p);break;
    case "image":rect(c,3,3,21,21,4);lines(c,4,18,10,12,14,16,17,13,21,17);c.drawCircle(15,8,1.5f,p);break;
    case "file":lines(c,5,3,14,3,20,9,20,21,5,21,5,3);lines(c,14,3,14,9,20,9);lines(c,9,14,16,14);break;
    case "terminal":p.setStrokeWidth(1.6f);rect(c,2,2,22,22,4);lines(c,7,9,10,12,7,15);lines(c,12,15,16,15);break;
    case "code":lines(c,7,7,2,12,7,17);lines(c,17,7,22,12,17,17);lines(c,14,4,10,20);break;
    case "scan":lines(c,3,8,3,3,8,3);lines(c,16,3,21,3,21,8);lines(c,3,16,3,21,8,21);lines(c,16,21,21,21,21,16);lines(c,4,12,20,12);break;
    case "monitor":rect(c,2,3,22,17,3);lines(c,12,17,12,21);lines(c,7,21,17,21);break;
    case "lock":rect(c,5,10,19,21,3);c.drawArc(8,2,16,12,180,180,false,p);lines(c,8,7,8,10);lines(c,16,7,16,10);break;
    case "archive":rect(c,3,4,21,9,1.5f);lines(c,5,9,5,20,19,20,19,9);lines(c,10,13,14,13);break;
    case "trash":lines(c,3,6,21,6);lines(c,6,6,7,21,17,21,18,6);lines(c,9,6,9,3,15,3,15,6);lines(c,10,10,10,17);lines(c,14,10,14,17);break;
    case "queue":for(int i=6;i<20;i+=6){c.drawPoint(4,i,p);lines(c,9,i,21,i);}break;
    case "share":c.drawCircle(18,5,3,p);c.drawCircle(18,19,3,p);c.drawCircle(5,12,3,p);lines(c,8,10.5f,15,6.5f);lines(c,8,13.5f,15,17.5f);break;
    case "camera":lines(c,2,8,7,8,9,5,15,5,17,8,22,8,22,20,2,20,2,8);c.drawCircle(12,14,3.5f,p);break;
    case "bell":path.moveTo(4,17);path.quadTo(6,15,6,10);path.cubicTo(6,1,18,1,18,10);path.quadTo(18,15,20,17);path.close();c.drawPath(path,p);lines(c,10,21,14,21);break;
   }
   c.restoreToCount(save);
  }
 }
}
