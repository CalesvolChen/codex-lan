package lan.codex.mobile;

import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.util.function.IntConsumer;
import static lan.codex.mobile.Main.*;

final class SettingsPanel extends PopupDialog {
 static final int HOME=-1,LOOK=0,INPUT=1,SYNC=2,NOTICES=3,PRIVACY=4,STORAGE=5,KEYS=6;
 static final String[] titles={"外观","交互","消息与同步","通知","隐私与安全","存储","键盘快捷键"};
 static final String[] icons={"image","keyboard","chat","bell","lock","file"};
 final Main a;
 final Workspace w;
 final boolean wide;
 final LinearLayout box;
 int page;
 TextView status;

 static void open(Main a,int start){
  if(a.ws.locked||a.isFinishing()||a.isDestroyed())return;
  a.studio.close();a.hide();
  SettingsPanel p=new SettingsPanel(a);
  a.studio.sheet=p;
  p.render(start);
  p.reveal(p.box,null);
 }
 SettingsPanel(Main a){
  super(a);this.a=a;w=a.ws;
  int width=a.getResources().getConfiguration().screenWidthDp;
  wide=a.tablet.tablet&&width>=700;
  requestWindowFeature(Window.FEATURE_NO_TITLE);
  box=a.box(false);box.setBackground(a.bg(WHITE,18));box.setClipToOutline(true);
  setContentView(box);
  Window win=getWindow();
  win.setBackgroundDrawable(new ColorDrawable(0));
  win.setGravity(Gravity.CENTER);win.setDimAmount(.22f);win.setWindowAnimations(0);
  win.setLayout(a.dp(Math.min(wide?780:440,width-28)),
    a.dp(Math.min(wide?510:480,a.getResources().getConfiguration().screenHeightDp-56)));
  if(!w.get("lock").isEmpty())win.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  setCanceledOnTouchOutside(true);
  setOnDismissListener(d->{releaseStatus();if(a.studio.sheet==this)a.studio.sheet=null;});
 }
 void releaseStatus(){
  if(status!=null&&a.tablet.connection==status)a.tablet.connection=null;
  status=null;
 }
 @Override public void onBackPressed(){
  if(page==KEYS)render(INPUT);
  else if(!wide&&page!=HOME)render(HOME);
  else cancel();
 }
 @Override public boolean onKeyDown(int key,KeyEvent e){
  if(key==KeyEvent.KEYCODE_ESCAPE){if(e.getRepeatCount()==0)onBackPressed();return true;}
  if(a.tablet.tablet&&key==KeyEvent.KEYCODE_SLASH&&e.hasModifiers(KeyEvent.META_CTRL_ON)){
   if(e.getRepeatCount()==0)render(page==KEYS?INPUT:KEYS);
   return true;
  }
  return super.onKeyDown(key,e);
 }
 LinearLayout pane(String title,boolean nav){
  LinearLayout col=a.box(true);
  if(wide&&nav)col.setBackgroundColor(a.ui.soft);
  a.pad(col,wide&&!nav?22:14,14);
  box.addView(col,new LinearLayout.LayoutParams(wide&&nav?a.dp(202):0,-1,wide&&nav?0:1));
  LinearLayout bar=a.box(false);
  if(!nav&&(page==KEYS||!wide))a.add(bar,a.ui.action("back","返回",19,INK,this::onBackPressed),44,44);
  else a.space(bar,10);
  a.fill(bar,a.ui.heading(title,19));
  if(!nav||!wide)a.add(bar,a.ui.action("clear","关闭",20,INK,this::cancel),44,44);
  a.add(col,bar,-1,48);a.gap(col,10);
  ScrollView sc=new ScrollView(a);a.fill(col,sc);
  LinearLayout rows=a.box(true);sc.addView(rows);
  if(nav){
   TextView version=a.txt("Codex LAN   v"+w.buildName(),12,GREY,false);
   a.pad(version,10,6);col.addView(version);
  }
  return rows;
 }
 void render(int next){
  releaseStatus();box.removeAllViews();
  page=wide&&next==HOME?LOOK:next;
  if(wide||page==HOME){
   LinearLayout nav=pane("设置",true);
   for(int i=0;i<icons.length;i++){
    if(i==INPUT&&!a.tablet.tablet)continue;
    int id=i;
    boolean selected=page==i||page==KEYS&&i==INPUT;
    TextView t=a.txt(titles[i],15,INK,selected);
    a.ui.lead(t,icons[i],selected?INK:GREY,18,11);
    if(!wide)t.setCompoundDrawablesRelativeWithIntrinsicBounds(t.getCompoundDrawablesRelative()[0],null,a.ui.icon("right",GREY,15),null);
    if(i==NOTICES&&Watch.warning(a))t.setText("通知 · 需要检查");
    t.setSelected(selected);t.setFocusable(true);t.setGravity(Gravity.CENTER_VERTICAL);a.pad(t,11,8);
    t.setBackground(a.ui.touch(selected?a.ui.mix(WHITE,INK,.09f):0,10));
    t.setOnClickListener(v->render(id));t.setMinHeight(a.dp(wide?46:54));a.add(nav,t,-1,-2);
   }
   if(page==HOME)return;
  }
  LinearLayout rows=pane(titles[page],false);
  switch(page){
   case LOOK:appearance(rows);break;
   case INPUT:
    choice(rows,"交互模式",new String[]{"自动切换","键盘模式","触控模式"},a.tablet.preference(),i->{
     a.tablet.settings.edit().putInt("mode",i).apply();a.tablet.refresh();
    });
    status=a.tablet.connection=a.txt("",14,GREY,false);a.pad(status,10,12);rows.addView(status);a.tablet.paint();
    a.line(rows);row(rows,"键盘快捷键","Ctrl + /","right",()->render(KEYS));break;
   case KEYS:a.pad(rows,10,0);a.tablet.shortcuts(rows);break;
   case SYNC:
    choice(rows,"执行中发送消息",new String[]{"追加指令","排队","每次询问"},w.followUp().ordinal(),w::setFollowUp);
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
  line.addView(label);line.setOnClickListener(v->pick.run());a.add(rows,line,-1,-2);
  return line;
 }
 void choice(LinearLayout rows,String title,String[] names,int current,IntConsumer apply){
  LinearLayout line=row(rows,title,names[current],"down",()->{});
  line.setOnClickListener(v->{
   PopupMenu menu=new PopupMenu(a,v,Gravity.END);
   for(int i=0;i<names.length;i++)menu.getMenu().add(0,i,0,names[i]);
   menu.getMenu().setGroupCheckable(0,true,true);
   menu.getMenu().getItem(current).setChecked(true);
   menu.setOnMenuItemClickListener(item->{
    int id=item.getItemId();
    if(id!=current){apply.accept(id);if(page!=LOOK)render(page);}
    return true;
   });
   menu.show();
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
