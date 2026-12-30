package lan.codex.mobile;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.widget.*;
import static lan.codex.mobile.Main.*;

// The thumb moves independently of the two stable, accessible tap targets.
final class DictationMode extends LinearLayout {
 final Main a;
 final Dictation session;
 final Choice draft,send;
 final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
 final int inset,slop;
 float position,downX,downY,origin;
 boolean tracking,dragging,direct;
 ValueAnimator motion;

 final class Choice extends LinearLayout {
  final TextView label;
  final ImageView icon;
  final View gap;
  final Ui.Icon glyph;
  Choice(String text,String symbol,boolean immediate){
   super(DictationMode.this.a);
   setGravity(Gravity.CENTER);setMinimumHeight(a.dp(46));
   setContentDescription(text);setFocusable(true);
   glyph=a.ui.icon(symbol,GREY,17);icon=new ImageView(a);icon.setImageDrawable(glyph);
   a.add(this,icon,18,18);gap=new Space(a);a.add(this,gap,7,1);
   label=a.txt(text,14,INK,true);label.setGravity(Gravity.CENTER);a.pad(label,0,6);
   addView(label,-2,-2);
   setOnClickListener(v->choose(immediate));
  }
  void tint(float weight){
   int color=a.ui.mix(GREY,INK,weight);
   label.setTextColor(color);glyph.p.setColor(color);icon.invalidate();
  }
 }
 DictationMode(Dictation d){
  super(d.a);a=d.a;session=d;
  slop=ViewConfiguration.get(a).getScaledTouchSlop();inset=a.dp(4);
  setBackground(a.bg(LIGHT,30));setPadding(inset,0,inset,0);
  setBaselineAligned(false);
  draft=new Choice("填入输入框","edit",false);send=new Choice("直接发送","send",true);
  addView(draft,new LayoutParams(0,-1,1));addView(send,new LayoutParams(0,-1,1));
 }
 @Override protected void onMeasure(int width,int height){
  int w=Math.min(a.dp(308),MeasureSpec.getSize(width));
  boolean compact=w<a.dp(274)||getResources().getConfiguration().fontScale>1.2f;
  for(Choice item:new Choice[]{draft,send}){
   item.icon.setVisibility(compact?GONE:VISIBLE);item.gap.setVisibility(compact?GONE:VISIBLE);
  }
  super.onMeasure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),height);
 }
 @Override protected void dispatchDraw(Canvas c){
  float x=draft.getLeft()+(send.getLeft()-draft.getLeft())*position;
  float stretch=a.dp(5)*4*position*(1-position);
  float l=x-stretch,r=x+draft.getWidth()+stretch,b=getHeight()-inset,h=(b-inset)/2f;
  paint.setColor(dark?0x24000000:0x10000000);
  c.drawRoundRect(l-1,inset,r+1,b+a.dp(1),h,h,paint);
  paint.setColor(dark?0xff43464d:WHITE);
  c.drawRoundRect(l,inset,r,b,h,h,paint);
  super.dispatchDraw(c);
 }
 void move(float value){
  position=Math.max(0,Math.min(1,value));
  draft.tint(1-position);send.tint(position);invalidate();
 }
 void sync(boolean selected,boolean idle,boolean allowed){
  direct=selected;
  draft.setSelected(!direct);send.setSelected(direct);
  draft.setEnabled(idle);send.setEnabled(idle&&allowed);
  send.setAlpha(idle&&!allowed?.46f:1f);
  if(!idle||!allowed)tracking=dragging=false;
  settle();
 }
 void choose(boolean value){
  if((value?send:draft).isEnabled()&&value!=session.direct)session.select(value);
  else settle();
 }
 void settle(){
  if(motion!=null)motion.cancel();
  float target=direct?1:0;
  if(!isLaidOut()||!ValueAnimator.areAnimatorsEnabled()||position==target){move(target);return;}
  motion=ValueAnimator.ofFloat(position,target);
  motion.setDuration(125+Math.round(115*Math.abs(target-position)));
  motion.setInterpolator(new PathInterpolator(.22f,.72f,.24f,1f));
  motion.addUpdateListener(v->move((float)v.getAnimatedValue()));motion.start();
 }
 @Override public boolean onInterceptTouchEvent(MotionEvent event){
  switch(event.getActionMasked()){
   case MotionEvent.ACTION_DOWN:
    tracking=send.isEnabled()&&draft.isEnabled();dragging=false;
    downX=event.getX();downY=event.getY();break;
   case MotionEvent.ACTION_POINTER_DOWN:tracking=false;break;
   case MotionEvent.ACTION_MOVE:
    if(!tracking)break;
    float dx=Math.abs(event.getX()-downX),dy=Math.abs(event.getY()-downY);
    if(dy>slop&&dy>=dx){tracking=false;break;}
    if(dx>slop&&dx>dy*1.35f){
     getParent().requestDisallowInterceptTouchEvent(true);
     if(motion!=null)motion.cancel();
     origin=position;dragging=true;return true;
    }
  }
  return false;
 }
 @Override public boolean onTouchEvent(MotionEvent e){
  if(!dragging)return super.onTouchEvent(e);
  int action=e.getActionMasked();
  if(action==MotionEvent.ACTION_CANCEL||e.getPointerCount()>1){
   dragging=tracking=false;settle();return true;
  }
  float span=send.getLeft()-draft.getLeft();
  if(span!=0)move(origin+(e.getX()-downX)/span);
  if(action==MotionEvent.ACTION_UP){
   dragging=tracking=false;
   if(e.getY() < -slop||e.getY()>getHeight()+slop)settle();
   else choose(position>.5f);
  }
  return true;
 }
 @Override protected void onDetachedFromWindow(){
  if(motion!=null)motion.cancel();
  super.onDetachedFromWindow();
 }
}
