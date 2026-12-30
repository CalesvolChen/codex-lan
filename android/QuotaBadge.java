package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import org.json.*;

final class QuotaBadge extends LinearLayout {
 final Main a;
 final TextView quotaValue;
 final boolean compact;
 final Ring meter;
 final class Ring extends View {
  final android.graphics.Paint ink=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
  float fraction;
  int color;
  Ring(){super(a);ink.setStyle(android.graphics.Paint.Style.STROKE);ink.setStrokeWidth(a.dp(3));ink.setStrokeCap(android.graphics.Paint.Cap.ROUND);}
  @Override protected void onDraw(android.graphics.Canvas c){
   float d=ink.getStrokeWidth()/2+1;
   ink.setColor(a.ui.mix(a.ui.panel,a.INK,.13f));c.drawArc(d,d,getWidth()-d,getHeight()-d,0,360,false,ink);
   ink.setColor(color);if(fraction>0)c.drawArc(d,d,getWidth()-d,getHeight()-d,-90,360*fraction,false,ink);
  }
 }
 final Runnable pollQuota=this::refreshQuota;

 QuotaBadge(Main owner){this(owner,false);}
 QuotaBadge(Main owner,boolean header){
  super(owner);a=owner;setOrientation(HORIZONTAL);setGravity(Gravity.CENTER);
  android.content.res.Configuration config=getResources().getConfiguration();
  compact=header&&(config.screenWidthDp<360||config.fontScale>1.15f);
  setBackground(header?new android.graphics.drawable.InsetDrawable(a.ui.touch(a.LIGHT,18),0,a.dp(7),0,a.dp(7)):a.ui.touch(0,18));
  a.pad(this,header?11:14,0);setMinimumWidth(a.dp(header?(compact?72:100):116));
  setTooltipText("账号额度");
  setOnClickListener(v->a.ui.from(v,()->new QuotaPanel(a).open()));
  int size=header?16:19;meter=new Ring();a.add(this,meter,size,size);a.space(this,header?6:8);
  quotaValue=a.txt("",header?13:14,a.GREEN,true);a.one(quotaValue);addView(quotaValue);
  renderQuota(a.quota.current(),null);
 }
 @Override protected void onAttachedToWindow(){
  super.onAttachedToWindow();post(pollQuota);
 }
 @Override public void onWindowFocusChanged(boolean focused){
  super.onWindowFocusChanged(focused);
  removeCallbacks(pollQuota);
  if(focused)refreshQuota();
 }
 @Override protected void onDetachedFromWindow(){
  removeCallbacks(pollQuota);super.onDetachedFromWindow();
 }
 void refreshQuota(){
  removeCallbacks(pollQuota);
  if(!hasWindowFocus()||!isAttachedToWindow())return;
  if(a.resumed&&!a.ws.locked&&a.link!=null){
   a.quota.read(false,(data,error)->{
    if(isAttachedToWindow()&&!a.ws.locked)renderQuota(data,error);
   });
  }
  postDelayed(pollQuota,60000);
 }
 void renderQuota(JSONObject data,String error){
  JSONArray windows=data==null?null:data.optJSONArray("windows");
  JSONObject w=null;
  for(int i=0;windows!=null&&i<windows.length();i++){
   JSONObject entry=windows.optJSONObject(i);
   if(entry!=null&&entry.optDouble("remaining",-1)>=0&&
      (w==null||entry.optDouble("remaining")<w.optDouble("remaining")))w=entry;
  }
  double left=w==null?0:Math.min(100,w.optDouble("remaining"));
  String label=w==null?"账号额度":QuotaPanel.period(w.optInt("minutes"));
  String value=w!=null?"剩余 "+QuotaPanel.percent(left):error!=null?"暂不可用":data==null?"查询中…":
   data.optDouble("credits",0)>0?"积分 "+data.optString("credits"):"暂无数据";
  int tint=w==null?a.GREY:left<=10?a.AMBER:a.GREEN;
  quotaValue.setText(w==null?"额度":compact?QuotaPanel.percent(left):value);quotaValue.setTextColor(tint);
  meter.color=tint;meter.fraction=(float)left/100;meter.invalidate();
  setContentDescription("查看账号额度，"+label+"，"+value);
 }
}
