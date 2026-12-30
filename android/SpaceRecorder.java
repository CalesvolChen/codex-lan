package lan.codex.mobile;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.util.Locale;

// Inline recorder for the hardware shortcut. The editor keeps focus and selection.
final class SpaceRecorder extends LinearLayout {
 final Main a;
 final TextView label,action;
 final Wave wave;
 final float[] levels=new float[64];
 int head,second=-1;
 float envelope;
 Dictation session;
 SpaceRecorder(Main a){
  super(a);this.a=a;
  setGravity(Gravity.CENTER_VERTICAL);setVisibility(GONE);
  setBackground(a.bg(a.ui.shade(a.GREEN),15));
  a.pad(this,4,0);
  wave=new Wave();a.fill(this,wave);
  LinearLayout copy=a.box(true);
  label=a.txt("",14,a.INK,true);action=a.txt("",12,a.GREY,false);
  label.setMinWidth((int)Math.ceil(label.getPaint().measureText("录音中  00:00"))+a.dp(8));a.one(label);a.one(action);copy.addView(label);copy.addView(action);
  addView(copy,0,new LayoutParams(-2,-2));
  ((LayoutParams)copy.getLayoutParams()).leftMargin=a.dp(52);
  TextView cancel=a.button("Esc 取消",0,a.GREY,a.tablet::cancelVoice);
  cancel.setTextSize(12);a.pad(cancel,8,0);a.add(this,cancel,-2,44);
  setWillNotDraw(false);
  setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
 }
 void update(Dictation d){
  if(d==null){session=null;setVisibility(GONE);return;}
  if(session!=d){
   session=d;head=0;envelope=0;second=-1;java.util.Arrays.fill(levels,0);
  }
  setVisibility(VISIBLE);
  boolean live=d.phase==Dictation.Phase.LIVE;
  second=d.size/(Dictation.RATE*2);
  label.setText(live?String.format(Locale.ROOT,"录音中  %02d:%02d",second/60,second%60):
   d.uploading?"正在识别":d.stop?"结束录音":"开启麦克风…");
  action.setText(d.sendOnRelease?"识别后发送":"识别后回填");
  invalidate();wave.invalidate();
 }
 void sample(Dictation d,int peak){
  if(d!=session||d.stop)return;
  float volume=(float)Math.min(1,Math.sqrt(Math.max(0,peak-60)/9500f));
  envelope=Math.max(volume,envelope*.75f);
  levels[head]=envelope;head=(head+1)%levels.length;
  if(second!=d.size/(Dictation.RATE*2))update(d);
  wave.invalidate();
 }
 final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
 Drawable mic;
 @Override protected void onDraw(Canvas c){
  super.onDraw(c);
  if(session==null)return;
  if(mic==null)mic=a.ui.icon("mic",a.WHITE,18);
  boolean animate=ValueAnimator.areAnimatorsEnabled();
  float t=animate?(SystemClock.uptimeMillis()%1250)/1250f:0;
  int x=a.dp(28),y=getHeight()/2,r=a.dp(16);
  ink.setColor(a.GREEN);ink.setAlpha((int)(76*(1-t)));
  c.drawCircle(x,y,r+a.dp(10)*t,ink);
  ink.setColor(a.GREEN);c.drawCircle(x,y,r,ink);
  int s=a.dp(9);mic.setBounds(x-s,y-s,x+s,y+s);mic.draw(c);
  if(animate&&isShown())postInvalidateOnAnimation();
 }
 final class Wave extends View {
  Wave(){super(SpaceRecorder.this.getContext());}
  @Override protected void onMeasure(int width,int height){setMeasuredDimension(MeasureSpec.getSize(width),a.dp(42));}
  @Override protected void onDraw(Canvas c){
   if(session==null)return;
   int count=Math.min(levels.length,(getWidth()-a.dp(14))/a.dp(6));
   if(count<2)return;
   float mid=getHeight()/2f,step=Math.min(a.dp(8),(getWidth()-a.dp(12))/(float)count);
   float start=(getWidth()-(count-1)*step)/2f,r=a.dp(3)/2f;
   boolean anim=ValueAnimator.areAnimatorsEnabled();
   float time=anim?(SystemClock.uptimeMillis()%1600)*.003927f:0;
   ink.setColor(a.GREEN);
   for(int i=0;i<count;i++){
    float level=levels[(head+levels.length-count+i)%levels.length];
    float pulse=(float)(.5+.5*Math.cos(time-i*.26));
    float height=session.stop?.12f+pulse*.45f:Math.min(1,level+.05f+pulse*.10f);
    ink.setAlpha((int)(100+height*155));
    float h=r+(mid-r)*height,x=start+i*step;
    c.drawRoundRect(x-r,mid-h,x+r,mid+h,r,r,ink);
   }
   if(anim&&isShown())postInvalidateOnAnimation();
  }
 }
}
