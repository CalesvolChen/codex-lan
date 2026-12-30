package lan.codex.mobile;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import java.util.function.Consumer;

// Measure children at their normal height and reveal them without scaling text.
final class ProjectFold extends LinearLayout {
 final String key;
 Consumer<Boolean> sectionChanged;
 final ImageView arrow;
 final View header,badge;
 final String description;
 final Consumer<LinearLayout> populate;
 float fraction;
 boolean open;
 ValueAnimator animator;

 ProjectFold(Main a,String key,ImageView arrow,View header,View badge,String description,
             Consumer<LinearLayout> populate){
  super(a);this.key=key;this.arrow=arrow;this.header=header;this.badge=badge;
  this.description=description;this.populate=populate;
  setOrientation(VERTICAL);
 }
 void toggle(boolean expand){
  if(sectionChanged!=null)sectionChanged.accept(expand);
  showRows(expand,true);
 }
 void showRows(boolean expand,boolean animate){
  if(animator!=null){animator.cancel();animator=null;}
  open=expand;
  header.setContentDescription(description==null?null:(open?"收起":"展开")+description);
  if(open&&getChildCount()==0)populate.accept(this);
  float target=open?1f:0f;
  if(!animate||!isAttachedToWindow()||!ValueAnimator.areAnimatorsEnabled()||fraction==target){
   apply(target);return;
  }
  setVisibility(VISIBLE);
  animator=ValueAnimator.ofFloat(fraction,target);
  animator.setDuration(Math.max(95,Math.round((open?255:215)*Math.abs(target-fraction))));
  animator.setInterpolator(new PathInterpolator(.25f,.1f,.2f,1));
  animator.addUpdateListener(v->apply((float)v.getAnimatedValue()));
  animator.start();
 }
 void apply(float value){
  fraction=value;
  arrow.setRotation(value*(description==null?180f:90f));
  setAlpha(Math.min(1f,value*1.65f));
  if(badge!=null){
   badge.setAlpha(Math.max(0,1-value*2));
   badge.setVisibility(value>=.5f?GONE:VISIBLE);
  }
  if(value==0&&!open){setVisibility(GONE);removeAllViews();}
  else setVisibility(VISIBLE);
  requestLayout();
 }
 @Override protected void onMeasure(int w,int h){
  super.onMeasure(w,MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
  setMeasuredDimension(getMeasuredWidth(),Math.round(getMeasuredHeight()*fraction));
 }
 @Override protected void onDetachedFromWindow(){
  if(animator!=null){animator.cancel();animator=null;apply(open?1f:0f);}
  super.onDetachedFromWindow();
 }
}
