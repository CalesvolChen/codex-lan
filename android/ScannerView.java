package lan.codex.mobile;
import android.app.*;
import android.view.*;
import android.hardware.Camera;
import android.graphics.*;
import android.widget.*;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

class ScannerView {
 static void open(Main a){
  Dialog d=new Dialog(a,android.R.style.Theme_Material_NoActionBar);
  SurfaceView s=new SurfaceView(a);FrameLayout frame=new FrameLayout(a);
  frame.addView(s);TextView hint=a.txt("对准电脑上的配对码  ·  轻触退出",16,Main.WHITE,true);
  hint.setBackgroundColor(0x99101010);hint.setGravity(17);
  frame.addView(hint,new FrameLayout.LayoutParams(-1,a.dp(80),Gravity.BOTTOM));d.setContentView(frame);
  frame.setOnClickListener(v->{Ui.tap(v);d.dismiss();});
  s.getHolder().addCallback(new SurfaceHolder.Callback(){
   Camera c;boolean done;
   public void surfaceCreated(SurfaceHolder h){
    try{
     c=Camera.open();c.setDisplayOrientation(90);c.setPreviewDisplay(h);
     Camera.Parameters p=c.getParameters();
     if(p.getSupportedFocusModes().contains("continuous-picture"))p.setFocusMode("continuous-picture");
     for(Camera.Size z:p.getSupportedPreviewSizes())if(z.width==1280&&z.height==720)p.setPreviewSize(z.width,z.height);
     c.setParameters(p);Camera.Size z=c.getParameters().getPreviewSize();
     c.setPreviewCallback((data,cam)->{
      if(done)return;
      try{
       PlanarYUVLuminanceSource image=new PlanarYUVLuminanceSource(data,z.width,z.height,0,0,z.width,z.height,false);
       String value=new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(image))).getText();
       if(value.matches("10[.]0[.]0[.][0-9]{1,3}-18773-[a-f0-9]{64}-[a-f0-9]{64}")){
        done=true;d.dismiss();a.connect(value);
       }
      }catch(Exception ignored){}
     });c.startPreview();
    }catch(Exception e){d.dismiss();a.toast("相机不可用，请粘贴配对串");}
   }
   public void surfaceChanged(SurfaceHolder h,int f,int w,int x){}
   public void surfaceDestroyed(SurfaceHolder h){done=true;if(c!=null){c.setPreviewCallback(null);c.release();}}
  });d.show();
 }
}
