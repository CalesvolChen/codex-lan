package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import java.util.function.IntConsumer;
import static lan.codex.mobile.Main.*;

final class SettingsPanel extends CenterPanel {
 static final int HOME=-1,LOOK=0,INPUT=1,SYNC=2,NOTICES=3,PRIVACY=4,STORAGE=5,KEYS=6;
 static final String[] titles={"外观","交互","消息与同步","通知","隐私与安全","存储","键盘快捷键"};
 static final String[] icons={"image","keyboard","chat","bell","lock","file"};
 TextView status;
 int returnPage=Integer.MIN_VALUE;
 boolean direct;
 Panel child;
 PopupWindow choices;
 void closeChoices(){if(choices!=null)choices.dismiss();}
 @Override public void dismiss(){closeChoices();if(child!=null)child.dismiss();super.dismiss();}

 static void open(Main a,int start){
  if(a.ws.locked||a.isFinishing()||a.isDestroyed())return;
  a.studio.close();a.hide();
  SettingsPanel p=new SettingsPanel(a);
  a.studio.sheet=p;
  p.direct=start==KEYS;
  p.render(start);
  p.reveal(p.box,null);
 }
 SettingsPanel(Main a){super(a);}
 void releaseStatus(){
  if(status!=null&&a.tablet.connection==status)a.tablet.connection=null;
  status=null;
 }
 @Override public void onBackPressed(){
  if(page==KEYS&&returnPage!=Integer.MIN_VALUE)navigate(returnPage,true);
  else if(!wide&&page!=HOME)navigate(HOME,true);
  else cancel();
 }
 @Override public boolean onKeyDown(int key,KeyEvent e){
  if(a.tablet.tablet&&key==KeyEvent.KEYCODE_SLASH&&e.hasModifiers(KeyEvent.META_CTRL_ON)){
   if(e.getRepeatCount()==0){if(page==KEYS)onBackPressed();else navigate(KEYS,false);}
   return true;
  }
  return super.onKeyDown(key,e);
 }
 void navigate(int next,boolean back){
  closeChoices();
  int previous=page;
  draw(next);
  if(previous!=page)transition(back);
 }
 void draw(int next){
  if(next==KEYS&&!direct)returnPage=page;
  direct=false;
  releaseStatus();box.removeAllViews();
  page=wide&&next==HOME?LOOK:next;
  if(wide||page==HOME){
   LinearLayout nav=pane("设置",true,false);
   for(int i=0;i<icons.length;i++){
    if(i==INPUT&&!a.tablet.tablet)continue;
    category(nav,i,i==NOTICES&&Watch.warning(a)?"通知 · 需要检查":titles[i],icons[i],page==i||page==KEYS&&i==INPUT);
   }
   if(page==HOME)return;
  }
  LinearLayout rows=pane(titles[page],false,page==KEYS||!wide);
  switch(page){
   case LOOK:appearance(rows);break;
   case INPUT:
    choice(rows,"交互模式",new String[]{"自动切换","键盘模式","触控模式"},a.tablet.preference(),i->{
     a.tablet.settings.edit().putInt("mode",i).apply();a.tablet.refresh();
    });
    status=a.tablet.connection=a.txt("",14,GREY,false);a.pad(status,10,12);rows.addView(status);a.tablet.paint();
    a.line(rows);row(rows,"键盘快捷键","Ctrl + /","right",()->navigate(KEYS,false));break;
   case KEYS:a.pad(rows,10,0);a.tablet.shortcuts(rows);break;
   case SYNC:
    choice(rows,"执行中发送消息",new String[]{"追加到当前轮次","排队","每次询问"},w.followUp().ordinal(),w::setFollowUp);
    a.line(rows);w.syncControls(rows);break;
   case NOTICES:Watch.controls(a,rows);break;
   case PRIVACY:
    row(rows,"应用锁",w.get("lock").isEmpty()?"关":"开","right",()->{dismiss();w.lockSetting();});
    a.line(rows);row(rows,"当前设备与解除配对","","right",a::options);break;
   case STORAGE:
    row(rows,"清除文件缓存","","trash",a.media::clearChunks);
    a.line(rows);row(rows,"清除离线记录","","trash",w::clearOffline);break;
  }
 }
 LinearLayout row(LinearLayout rows,String title,String value,String icon,Runnable pick){
  LinearLayout line=a.box(false);a.pad(line,10,10);line.setMinimumHeight(a.dp(54));
  line.setBackground(a.ui.touch(0,9));line.setFocusable(true);
  boolean danger=icon.equals("trash");
  a.fill(line,a.txt(title,15,danger?a.ui.danger:INK,false));
  TextView label=a.txt(value,14,GREY,false);a.ui.trail(label,icon,danger?a.ui.danger:GREY,16);
  line.addView(label);Ui.click(line,v->pick.run());a.add(rows,line,-1,-2);
  return line;
 }
 void choice(LinearLayout rows,String title,String[] names,int current,IntConsumer apply){
  LinearLayout line=row(rows,title,names[current],"down",()->{});
  Ui.click(line,v->{
   closeChoices();
   LinearLayout options=a.box(true);a.pad(options,6,6);
   ScrollView scroll=new ScrollView(a);scroll.addView(options);scroll.setVerticalScrollBarEnabled(false);
   PopupWindow menu=new PopupWindow(scroll,Math.min(v.getWidth(),a.dp(232)),-2,true);
   choices=menu;menu.setOnDismissListener(()->{if(choices==menu)choices=null;});
   menu.setBackgroundDrawable(a.ui.border(a.ui.panel,a.ui.line,16));
   menu.setElevation(a.dp(8));menu.setOutsideTouchable(true);menu.setAnimationStyle(0);
   for(int i=0;i<names.length;i++){
    int id=i;boolean on=id==current;
    TextView option=a.txt(names[id],15,on?a.BLUE:INK,on);
    option.setSelected(on);option.setFocusable(true);option.setGravity(Gravity.CENTER_VERTICAL);
    option.setMinHeight(a.dp(48));a.pad(option,12,8);
    option.setBackground(a.ui.touch(on?a.ui.shade(a.BLUE):0,11));
    if(on)a.ui.trail(option,"check",a.BLUE,18);
    Ui.click(option,item->{
     menu.dismiss();
     if(!on&&isShowing()&&!closing()){apply.accept(id);if(page!=LOOK)render(page);}
    });
    a.add(options,option,-1,-2);
   }
   menu.showAsDropDown(v,0,a.dp(3),Gravity.END);
   a.ui.intro(scroll,0,4);
  });
 }
 void appearance(LinearLayout rows){
  int theme="1".equals(w.get("theme"))?1:"2".equals(w.get("theme"))?2:0;
  int[] scales={0,1,3,-1},leading={0,3,4,-1};
  int style=Math.max(0,java.util.Arrays.asList(0,1,3,-1).indexOf(a.studio.scale));
  choice(rows,"主题",new String[]{"跟随系统","浅色","深色"},theme,i->{a.save();w.put("theme",""+i);a.recreate();});
  a.line(rows);
  choice(rows,"阅读样式",new String[]{"标准","舒展","大字","紧凑"},style,i->{
   a.save();a.prefs.edit().putInt("scale",scales[i]).putInt("leading",leading[i]).apply();a.recreate();
  });
  a.gap(rows,24);
  TextView title=a.txt("阅读预览",13,GREY,false);a.pad(title,10,6);rows.addView(title);
  TextView sample=a.txt("已整理好这次会话的要点。\n下次打开时，可以从上次读到的位置继续。",ReplyRow.font(a)+a.studio.scale,INK,true);
  ReplyRow.leading(a,sample);sample.setBackground(a.bg(a.ui.soft,12));a.pad(sample,16,16);
  a.add(rows,sample,-1,-2);
 }
}
