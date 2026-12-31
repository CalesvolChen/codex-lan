package lan.codex.mobile;

import android.text.TextUtils;
import android.view.*;
import android.widget.*;

final class PreviewBar extends LinearLayout {
 final TextView title;
 final ImageView share,save;

 PreviewBar(Main a,String name,Runnable back,Runnable send,Runnable store){
  super(a);
  setGravity(Gravity.CENTER_VERTICAL);
  a.pad(this,6,8);
  a.add(this,a.ui.action("back","返回",23,Main.INK,back),48,48);
  title=a.txt(name,15,Main.INK,true);
  a.one(title);title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
  a.pad(title,6,0);a.fill(this,title);
  share=a.ui.action("share","分享",20,Main.INK,send);
  save=a.ui.action("save","保存",22,Main.INK,store);
  a.add(this,share,48,48);a.add(this,save,48,48);
 }

 static void safeArea(Window window,View root){
  Drawer.edgeToEdge(window);
  root.setOnApplyWindowInsetsListener((v,i)->{
   DisplayCutout cut=i.getDisplayCutout();
   v.setPadding(Math.max(i.getSystemWindowInsetLeft(),cut==null?0:cut.getSafeInsetLeft()),
                Math.max(i.getSystemWindowInsetTop(),cut==null?0:cut.getSafeInsetTop()),
                Math.max(i.getSystemWindowInsetRight(),cut==null?0:cut.getSafeInsetRight()),
                Math.max(i.getSystemWindowInsetBottom(),cut==null?0:cut.getSafeInsetBottom()));
   return i;
  });
 }
}
