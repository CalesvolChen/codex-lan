package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;
import static lan.codex.mobile.Main.*;

final class QuotaPanel {
 final Main a;
 android.graphics.Rect origin;
 final Panel panel;
 final LinearLayout body;
 final ImageView refresh;

 QuotaPanel(Main main){
  a=main;panel=new Panel(a,"账号额度");body=a.box(true);a.pad(body,8,4);
  refresh=a.ui.action("refresh","刷新账号额度",19,GREY,this::load);
  panel.header.addView(refresh,panel.header.indexOfChild(panel.close),new LinearLayout.LayoutParams(a.dp(44),a.dp(44)));
 }
 void open(){
  origin=a.ui.origin;
  a.studio.close();a.studio.sheet=panel;
  body.setMinimumHeight(a.dp(152));message("正在查询 Codex 额度…");
  panel.showBody(body,true);load(false);
 }
 void message(String text){
  body.removeAllViews();
  TextView info=a.txt(text,14,GREY,false);info.setGravity(Gravity.CENTER);a.pad(info,14,16);
  info.setBackground(a.bg(a.ui.soft,20));a.add(body,info,-1,136);
 }
 void load(){load(true);}
 void load(boolean force){
  if(!panel.isShowing()||!refresh.isEnabled()||a.ws.locked)return;
  refresh.setEnabled(false);refresh.setAlpha(.45f);
  refresh.setRotation(0);refresh.animate().rotation(360).setDuration(520).start();
  Link link=a.link;
  a.quota.read(force,(data,error)->render(link,data,error));
 }
 void render(Link link,JSONObject data,String error){
  if(!panel.isShowing())return;
  if(!a.resumed||a.ws.locked||a.link!=link){panel.dismiss();return;}
  refresh.setEnabled(true);refresh.setAlpha(1f);
  if(error!=null){message(error);return;}
  body.removeAllViews();
  JSONArray windows=data.optJSONArray("windows");
  for(int i=0;windows!=null&&i<windows.length();i++){
   JSONObject w=windows.optJSONObject(i);
   if(w!=null&&w.optDouble("remaining",-1)>=0)window(w);
  }
  if(data.optDouble("credits",0)>0){
   TextView credits=a.txt("额外积分余额  "+data.optString("credits"),14,INK,true);
   a.pad(credits,6,9);body.addView(credits);
  }
  if(body.getChildCount()==0){message("当前账号暂未返回额度信息");return;}
  TextView footer=a.txt("Codex  ·  "+format(data.optLong("checkedAt"),"HH:mm:ss")+" 更新",12,GREY,false);
  a.pad(footer,6,5);body.addView(footer);
  int width=panel.getWindow().getAttributes().width;
  int max=(int)(a.frame.getHeight()*.82f);
  panel.box.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
    View.MeasureSpec.makeMeasureSpec(max,View.MeasureSpec.AT_MOST));
  if(origin!=null)ActionSheet.position(a,panel.getWindow(),panel.box,origin,.91f,false,520);
  else panel.getWindow().setLayout(width,panel.box.getMeasuredHeight());
  a.ui.intro(body,0,3);
 }
 String format(long ms,String pattern){
  return new java.text.SimpleDateFormat(pattern,Locale.CHINA).format(new Date(ms));
 }
 static String period(int minutes){
  if(minutes<=0)return "使用额度";
  if(minutes==10080)return "每周额度";
  if(minutes==1440)return "每日额度";
  if(minutes%1440==0)return minutes/1440+" 天额度";
  if(minutes%60==0)return minutes/60+" 小时额度";
  return minutes+" 分钟额度";
 }
 static String percent(double remaining){
  return new java.text.DecimalFormat("0.#",java.text.DecimalFormatSymbols.getInstance(Locale.US)).format(remaining)+"%";
 }
 void window(JSONObject w){
  double remaining=Math.min(100,w.optDouble("remaining"));
  int tint=remaining<=10?a.AMBER:GREEN;
  LinearLayout card=a.box(true);card.setBackground(a.bg(a.ui.soft,20));a.pad(card,16,16);
  LinearLayout title=a.box(false);title.setGravity(Gravity.CENTER_VERTICAL);
  a.fill(title,a.txt(period(w.optInt("minutes")),16,INK,true));
  title.addView(a.txt("剩余 ",13,GREY,false));
  String percent=percent(remaining);
  title.addView(a.txt(percent,24,tint,true));card.addView(title);
  a.gap(card,13);
  FrameLayout track=new FrameLayout(a);track.setBackground(a.bg(a.ui.mix(WHITE,INK,.11f),5));
  View fill=new View(a);fill.setBackground(a.bg(tint,5));track.addView(fill,-1,-1);
  fill.setPivotX(0);fill.setScaleX((float)remaining/100);
  a.add(card,track,-1,7);
  long reset=w.optLong("reset");
  if(reset>0){
   a.gap(card,12);
   TextView when=a.txt(format(reset*1000,"M 月 d 日  HH:mm")+" 重置",13,GREY,false);
   a.ui.lead(when,"clock",GREY,14,6);card.addView(when);
  }
  a.add(body,card,-1,-2);a.gap(body,8);
 }
}
