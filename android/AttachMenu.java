package lan.codex.mobile;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.util.function.IntConsumer;
import static lan.codex.mobile.Main.*;

final class AttachMenu {
 static void show(Main a,View anchor,IntConsumer select){
  a.studio.close();
  PopupDialog d=new PopupDialog(a);a.studio.sheet=d;d.requestWindowFeature(Window.FEATURE_NO_TITLE);
  LinearLayout box=a.box(true);box.setBackground(a.bg(a.ui.panel,23));a.pad(box,8,7);
  String[] names={"拍照","上传图片/视频","上传文件"},icons={"camera","image","file"};
  for(int n=0;n<3;n++){
   int i=n;
   a.add(box,a.ui.menuRow(names[i],icons[i],INK,()->{d.dismiss();select.accept(i);}),-1,54);
  }
  d.setContentView(box);d.setCanceledOnTouchOutside(true);
  Window w=d.getWindow();w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));w.setDimAmount(.08f);
  if(!a.ws.get("lock").isEmpty())w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  w.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);w.setWindowAnimations(0);
  PopupAnchor target=new PopupAnchor(a,anchor);
  Runnable place=()->ActionSheet.position(a,w,box,target,.91f,false,205,false);
  place.run();d.reveal(box,target.rect);target.follow(a,box,place);
 }

}
