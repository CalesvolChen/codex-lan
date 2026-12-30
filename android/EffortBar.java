package lan.codex.mobile;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.widget.SeekBar;

// Keep native touch, keyboard and accessibility handling aligned with the drawn stops.
final class EffortBar extends SeekBar {
 final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
 final float unit;
 final int track,dot;
 final Path outline=new Path();
 LinearGradient violet;
 boolean high;
 float position,tint,lift;
 long last;
 boolean strength(String effort){
  high="ultra".equals(effort)||"persistent".equals(effort);
  invalidate();return high;
 }
 @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
  super.onSizeChanged(w,h,oldW,oldH);
  if(w<=0)return;
  violet=new LinearGradient(0,0,w,0,new int[]{0xff3f226a,0xff3f226a,0xff532d8d,0xff3f226a,0xff3f226a,0xff532d8d},
    new float[]{0,.2f,.43f,.65f,.84f,1},Shader.TileMode.CLAMP);
  float r=17*unit,y=h*.5f;
  outline.rewind();
  outline.addRoundRect(getPaddingLeft()-r,y-r,w-getPaddingRight()+r,y+r,r,r,Path.Direction.CW);
 }
 static float approach(float start,float end,float dt,float decay){
  float v=end+(start-end)*(float)Math.exp(-dt/decay);
  return Math.abs(v-end)<.0006f?end:v;
 }
 EffortBar(Main a){
  super(a);unit=getResources().getDisplayMetrics().density;
  track=a.ui.mix(Main.WHITE,Main.INK,.09f);dot=a.ui.mix(Main.WHITE,Main.INK,.32f);
  setBackground(null);setThumb(null);setProgressDrawable(null);
  setPadding(a.dp(19),0,a.dp(19),0);setLayoutDirection(LAYOUT_DIRECTION_LTR);
  setContentDescription("推理强度");
 }
 @Override protected void onDraw(Canvas c){
  float y=getHeight()/2f,r=17*unit,left=getPaddingLeft(),span=getWidth()-left-getPaddingRight();
  if(span<=0)return;
  boolean animate=ValueAnimator.areAnimatorsEnabled()&&isShown()&&hasWindowFocus()&&isEnabled();
  long now=getDrawingTime();
  float dt=animate&&last!=0?Math.min(40,Math.max(1,now-last)):1000;
  last=now;
  float target=getProgress()/(float)Math.max(1,getMax());
  position=approach(position,target,dt,37);
  tint=approach(tint,high?1:0,dt,58);
  lift=approach(lift,isPressed()?1:0,dt,52);
  float x=left+span*position;
  // Both caps are concentric with the end stops, even at fractional density.
  ink.setColor(track);c.drawRoundRect(left-r,y-r,left+span+r,y+r,r,r,ink);
  ink.setColor(dot);
  for(int i=1;i<=getMax();i++){
   float dx=left+span*i/getMax()-x;
   if(dx>r)c.drawCircle(x+dx,y,unit*Math.min(1.8f,(dx-r)*.18f),ink);
  }
  c.save();c.clipPath(outline);
  ink.setColor(0xff0285ff);c.drawRect(left-r,y-r,x,y+r,ink);
  if(tint>0){
   ink.setShader(violet);ink.setAlpha(Math.round(255*tint));
   c.drawRect(left-r,y-r,x,y+r,ink);ink.setShader(null);
  }
  float t=animate?(now%12000)/12000f:0;
  ink.setColor(Color.WHITE);
  for(int i=0;i<48;i++){
   float px=left-r+(span+r)*((i*.618034f+t*(1+i%3))%1);
   if(px>x)continue;
   float wave=(float)Math.sin(i+t*12.566+px/span*6.28);
   float py=y+unit*((i*17%21)-10+(1.6f+tint*3)*wave);
   float size=unit*(.65f+.22f*(i%3));
   if(tint>0&&i%4==0){
    ink.setAlpha((int)(tint*(26+16*wave)));
    c.drawCircle(px,py,size*3,ink);
   }
   ink.setAlpha(Math.min(255,85+i*47%140+(int)(lift*40+tint*30*wave)));
   c.drawCircle(px,py,size,ink);
  }
  c.restore();
  float radius=(18+lift)*unit;
  for(int i=3;i>0;i--){
   ink.setColor(0x0d001234);
   c.drawCircle(x,y+unit*(.6f+lift),radius+i*unit*(.4f+lift*.28f),ink);
  }
  ink.setColor(0x38001024);c.drawCircle(x,y,radius,ink);
  ink.setColor(Color.WHITE);c.drawCircle(x,y,radius-.5f*unit,ink);
  if(animate&&(position>0||position!=target||lift!=(isPressed()?1:0)||tint!=(high?1:0)))postInvalidateOnAnimation();
 }
 @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);invalidate();}
}
