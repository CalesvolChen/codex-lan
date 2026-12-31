package lan.codex.mobile;

import android.content.*;
import android.graphics.Rect;
import android.view.*;
import android.widget.*;
import java.util.*;

// Presentation only. Identity, credentials and route selection stay in the paired profile.
final class ComputerPicker {
 final Main a;
 ScrollView inline;
 TextView trigger;
 TextView heading;
 ComputerPicker(Main a){this.a=a;}
 static SharedPreferences labels(Context c){return c.getSharedPreferences("computer-labels",0);}
 static String name(Context c,String pin,String host){
  return labels(c).getString("name:"+pin,host);
 }
 String current(){return name(a,a.link.pin,a.link.base);}
 void rememberRole(boolean admin){
  if(a.link!=null)labels(a).edit().putString("role:"+a.link.pin,admin?"我的电脑":"共享给我的电脑").apply();
 }
 SharedPreferences profile(String pin){
  SharedPreferences first=a.getSharedPreferences("private",0);
  return pin.equals(first.getString("pin",""))?first:a.getSharedPreferences("peer-"+pin,0);
 }
 boolean usable(String pin){
  if(!ComputerPolicy.validId(pin)||!a.ws.profiles().contains(pin))return false;
  SharedPreferences p=profile(pin);
  return ComputerPolicy.usable(pin,p.getString("pin",""),!p.getString("key","").isEmpty(),p.getString("host",""));
 }
 boolean ready(){
  if(a.ws.locked||!a.resumed||a.isFinishing()||a.isDestroyed())return false;
  if(a.sending||a.composer!=null&&a.composer.queueing){a.toast("请等待发送结束再切换");return false;}
  if(!a.extras.isEmpty()||a.composer!=null&&(!a.composer.files.isEmpty()||!a.studio.reference.isEmpty())){
   a.toast("请先处理草稿中的附件或引用");return false;
  }
  return true;
 }
 void select(String pin){
  if(!ready())return;
  if(!usable(pin)){a.toast("电脑记录已失效，请检查配对");return;}
  rememberCurrent();a.handoff.persist(true);
  a.ws.switchTo(pin);
 }
 void rememberCurrent(){
  if(a.link!=null&&!a.link.token.isEmpty()&&!a.ws.profiles().contains(a.link.pin))a.ws.remember(a.link);
 }
 boolean close(){
  if(inline==null)return false;
  if(inline.getParent() instanceof ViewGroup)((ViewGroup)inline.getParent()).removeView(inline);
  inline=null;return true;
 }
 void attach(SideList side){
  if(trigger!=null&&trigger.getParent()==side)return;
  close();
  trigger=a.txt(current(),14,a.INK,true);a.one(trigger);a.pad(trigger,14,0);
  trigger.setGravity(Gravity.CENTER_VERTICAL);trigger.setContentDescription("切换电脑");
  trigger.setBackground(a.ui.touch(a.ui.panel,16));
  trigger.setCompoundDrawablesRelativeWithIntrinsicBounds(a.ui.icon("monitor",a.GREY,18),null,a.ui.icon("down",a.GREY,14),null);
  trigger.setCompoundDrawablePadding(a.dp(9));
  Ui.click(trigger,v->toggle());
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,a.dp(44));lp.bottomMargin=a.dp(6);
  // Keep the existing More / quota footer last, and the scrolling deck weighted.
  side.addView(trigger,side.getChildCount()-1,lp);
 }
 void outside(MotionEvent e){
  if(inline==null||e.getActionMasked()!=MotionEvent.ACTION_DOWN)return;
  Rect r=new Rect();int x=(int)e.getRawX(),y=(int)e.getRawY();
  if(inline.getGlobalVisibleRect(r)&&r.contains(x,y)||trigger!=null&&trigger.getGlobalVisibleRect(r)&&r.contains(x,y))return;
  close();
 }
 void toggle(){
  if(close()||a.link==null||a.ws.locked)return;
  if(a.sidebar!=null&&a.tablet.split()){
   SideList side=a.sidebar;
   attach(side);
   inline=new ScrollView(a){
    protected void onMeasure(int w,int h){
     int cap=Math.max(a.dp(76),Math.min(a.dp(316),side.getHeight()-a.dp(390)));
     super.onMeasure(w,MeasureSpec.makeMeasureSpec(Math.min(cap,MeasureSpec.getSize(h)),MeasureSpec.AT_MOST));
    }
   };
   inline.setBackground(a.bg(a.ui.panel,18));inline.addView(rows(this::close));
   side.addView(inline,side.indexOfChild(trigger),new LinearLayout.LayoutParams(-1,-2));
  }else{
   Panel sheet=new Panel(a,"切换电脑");sheet.showBody(rows(sheet::dismiss),true);
  }
 }
 LinearLayout rows(Runnable dismiss){
  LinearLayout body=a.box(true);a.pad(body,6,5);
  SharedPreferences meta=labels(a);
  ArrayList<String> pins=new ArrayList<>(a.ws.profiles().getAll().keySet());
  pins.removeIf(pin->!usable(pin));
  if(!pins.contains(a.link.pin))pins.add(a.link.pin);
  pins.sort(ComputerPolicy.order(a.link.pin,p->meta.getBoolean("star:"+p,false),
    p->name(a,p,profile(p).getString("host",""))));
  for(String group:new String[]{"我的电脑","共享给我的电脑","已配对电脑"}){
   boolean first=true;
   for(String pin:pins){
    if(!group.equals(meta.getString("role:"+pin,"已配对电脑")))continue;
    if(first){TextView section=a.txt(group,12,a.GREY,true);a.pad(section,10,6);body.addView(section);first=false;}
    boolean active=pin.equals(a.link.pin),star=meta.getBoolean("star:"+pin,false);
    String host=profile(pin).getString("host",""),title=name(a,pin,host);
    LinearLayout line=a.box(false);line.setBackground(a.ui.touch(active?a.ui.soft:0,14));a.pad(line,8,0);
    a.add(line,a.ui.glyph(active?"check":"monitor",active?a.BLUE:a.GREY,17),20,22);a.space(line,8);
    LinearLayout detail=a.box(true);a.fill(line,detail);
    TextView label=a.txt((star?"★ ":"")+title,15,a.INK,true);a.one(label);detail.addView(label);
    String info=active?"当前 · "+(a.liveKnown?a.link.route:"状态待确认"):host;
    TextView sub=a.txt(info,12,a.GREY,false);a.one(sub);detail.addView(sub);
    Ui.click(line,v->{dismiss.run();if(!active)select(pin);});
    a.add(line,a.ui.action("more","管理电脑 "+title,18,a.GREY,()->{
     dismiss.run();
     a.ws.menu(title,new String[]{"修改本机备注",star?"取消置顶":"置顶电脑","恢复默认名称"},i->{
      if(i==0)a.ws.input("电脑备注",title,s->rename(pin,s));
      else if(i==1){meta.edit().putBoolean("star:"+pin,!star).apply();toggle();}
      else rename(pin,null);
     });
    }),42,44);
    a.add(body,line,-1,56);
   }
  }
  a.line(body);
  action(body,"plus","扫码添加电脑",()->{dismiss.run();if(ready()){rememberCurrent();a.save();a.pair();}});
  action(body,"tools","电脑与连接",()->{dismiss.run();a.ws.connection();});
  return body;
 }
 void action(LinearLayout body,String icon,String title,Runnable run){
  TextView t=a.txt(title,14,a.INK,true);a.pad(t,10,0);t.setGravity(Gravity.CENTER_VERTICAL);
  a.ui.lead(t,icon,a.GREY,17,10);t.setBackground(a.ui.touch(0,12));Ui.click(t,v->run.run());a.add(body,t,-1,44);
 }
 void rename(String pin,String value){
  if(value!=null&&(value.length()>32||value.contains("\n"))){a.toast("请输入不超过 32 个字符的单行备注");return;}
  labels(a).edit().putString("name:"+pin,value).apply();
  if(heading!=null)heading.setText(current());
  if(trigger!=null)trigger.setText(current());
  if(a.screen.equals("chat"))a.showProject();
 }
}
