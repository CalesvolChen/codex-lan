package lan.codex.mobile;

import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;

import static lan.codex.mobile.Main.*;

abstract class CenterPanel extends PopupDialog {
 final Main a;
 final Workspace w;
 final boolean wide;
 final LinearLayout box;
 int page;

 abstract void navigate(int next,boolean back);
 void render(int next){navigate(next,false);}
 void transition(boolean back){
  if(!isShowing()||box.getChildCount()==0)return;
  a.ui.intro(box.getChildAt(box.getChildCount()-1),wide?0:back?-10:10,0);
 }
 CenterPanel(Main a){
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
 void releaseStatus(){}
 @Override public boolean onKeyDown(int key,KeyEvent e){
  if(key==KeyEvent.KEYCODE_ESCAPE){if(e.getRepeatCount()==0)onBackPressed();return true;}
  return super.onKeyDown(key,e);
 }
 LinearLayout pane(String title,boolean nav,boolean back){
  LinearLayout col=a.box(true);
  if(wide&&nav)col.setBackgroundColor(a.ui.soft);
  a.pad(col,wide&&!nav?22:14,14);
  box.addView(col,new LinearLayout.LayoutParams(wide&&nav?a.dp(202):0,-1,wide&&nav?0:1));
  LinearLayout bar=a.box(false);
  if(back)a.add(bar,a.ui.action("back","返回",19,INK,this::onBackPressed),44,44);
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
 void category(LinearLayout nav,int id,String title,String icon,boolean selected){
  TextView t=a.txt(title,15,INK,selected);
  a.ui.lead(t,icon,selected?INK:GREY,18,11);
  if(!wide)t.setCompoundDrawablesRelativeWithIntrinsicBounds(t.getCompoundDrawablesRelative()[0],null,a.ui.icon("right",GREY,15),null);
  t.setSelected(selected);t.setFocusable(true);t.setGravity(Gravity.CENTER_VERTICAL);a.pad(t,11,8);
  t.setBackground(a.ui.touch(selected?a.ui.mix(WHITE,INK,.09f):0,10));
  Ui.click(t,v->navigate(id,false));t.setMinHeight(a.dp(wide?46:54));a.add(nav,t,-1,-2);
 }
}
