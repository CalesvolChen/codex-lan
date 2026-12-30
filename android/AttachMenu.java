package lan.codex.mobile;
import android.app.Dialog;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.util.function.IntConsumer;
import static lan.codex.mobile.Main.*;

final class AttachMenu {
 static void show(Main a,View anchor,IntConsumer select){
  a.studio.close();
  Dialog d=a.studio.sheet=new Dialog(a);d.requestWindowFeature(Window.FEATURE_NO_TITLE);
  LinearLayout box=a.box(true);box.setBackground(a.bg(a.ui.panel,23));a.pad(box,8,7);
  String[] names={"拍照","上传照片","上传文件"},icons={"camera","image","file"};
  for(int n=0;n<3;n++){
   int i=n;TextView v=a.txt(names[i],17,INK,false);a.pad(v,15,10);v.setGravity(Gravity.CENTER_VERTICAL);
   v.setBackground(a.ui.touch(0,16));a.ui.lead(v,icons[i],INK,23,17);
   v.setOnClickListener(x->{d.dismiss();select.accept(i);});a.add(box,v,-1,54);
  }
  d.setContentView(box);d.setCanceledOnTouchOutside(true);
  Window w=d.getWindow();w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));w.setDimAmount(.08f);
  if(!a.ws.get("lock").isEmpty())w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  w.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);w.setWindowAnimations(0);
  int[] pos=new int[2];anchor.getLocationOnScreen(pos);
  Rect frame=new Rect();anchor.getWindowVisibleDisplayFrame(frame);
  w.setGravity(Gravity.TOP|Gravity.LEFT);WindowManager.LayoutParams lp=w.getAttributes();
  lp.x=Math.max(0,pos[0]-frame.left);lp.y=Math.max(0,pos[1]-frame.top-a.dp(191));w.setAttributes(lp);
  d.show();w.setLayout(Math.min(a.dp(205),frame.width()-a.dp(24)), -2);a.ui.intro(box,0,9);
 }

}
