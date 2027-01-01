package lan.codex.mobile;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.style.ReplacementSpan;

// Keep both shortcuts on the same line. The underlying hint still reads out
// the key names and remains identical to the prediction dispatch guard.
final class PredictionKeys extends ReplacementSpan {
 private final Main a;
 private final boolean send;
 PredictionKeys(Main a,boolean send){this.a=a;this.send=send;}

 private Paint label(Paint source){
  Paint ink=new Paint(source);
  ink.setTextSize(source.getTextSize()*.72f);
  ink.setColor(a.GREY);
  return ink;
 }
 private float keyWidth(Paint ink){return ink.getTextSize()*1.87f;}
 private float pairWidth(Paint ink,String action){
  return keyWidth(ink)+a.dp(4)+ink.measureText(action);
 }
 @Override public int getSize(Paint p,CharSequence text,int start,int end,Paint.FontMetricsInt fm){
  Paint ink=label(p);
  return (int)Math.ceil(pairWidth(ink,"编辑")+(send?a.dp(10)+pairWidth(ink,"发送"):0));
 }
 @Override public void draw(Canvas c,CharSequence text,int start,int end,float x,int top,int y,int bottom,Paint p){
  Paint ink=label(p);
  float center=y+(p.ascent()+p.descent())*.5f;
  pair(c,ink,x,center,"编辑",false);
  if(send)pair(c,ink,x+pairWidth(ink,"编辑")+a.dp(10),center,"发送",true);
 }
 private void pair(Canvas c,Paint ink,float x,float mid,String action,boolean enter){
  float w=keyWidth(ink),u=ink.getTextSize()/12f;
  Paint key=new Paint(Paint.ANTI_ALIAS_FLAG);
  key.setColor(a.LIGHT);
  c.drawRoundRect(x,mid-8*u,x+w,mid+8*u,4*u,4*u,key);
  key.setColor(a.GREY);
  key.setStrokeCap(Paint.Cap.ROUND);
  key.setStrokeWidth(1.3f*u);
  float cx=x+w/2;
  if(enter){
   c.drawLine(cx+4*u,mid-4*u,cx+4*u,mid+u,key);
   c.drawLine(cx+4*u,mid+u,cx-4*u,mid+u,key);
   c.drawLine(cx-4*u,mid+u,cx-u,mid-2*u,key);
   c.drawLine(cx-4*u,mid+u,cx-u,mid+4*u,key);
  }else if(!a.tablet.tablet){
   c.drawLine(cx-6*u,mid-2*u,cx-6*u,mid+2*u,key);
   c.drawLine(cx-6*u,mid+2*u,cx+6*u,mid+2*u,key);
   c.drawLine(cx+6*u,mid+2*u,cx+6*u,mid-2*u,key);
  }else{
   key.setTextSize(10*u);key.setTextAlign(Paint.Align.CENTER);
   c.drawText("Tab",cx,mid-(key.ascent()+key.descent())*.5f,key);
  }
  c.drawText(action,x+w+a.dp(4),mid-(ink.ascent()+ink.descent())*.5f,ink);
 }
}
