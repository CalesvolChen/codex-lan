package lan.codex.mobile;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

final class Picture extends View {
 final Main a;final Composer c;Composer.Part part;Bitmap pic;
 boolean draw,crop,dirty;float x,y,start;RectF rect=new RectF();float factor,left,top;
 final Paint pen=new Paint(3);Dialog d;
 Picture(Main owner,Composer.Part initial){super(owner);a=owner;c=a.composer;pen.setStrokeCap(Paint.Cap.ROUND);pen.setColor(0xffed5544);pen.setStyle(Paint.Style.STROKE);show(initial);}
 void show(Composer.Part p){
  part=p;draw=false;crop=false;dirty=false;pic=null;invalidate();
  a.media.worker.execute(()->{
   try{
    BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
    try(InputStream s=Transfers.open(a,p)){BitmapFactory.decodeStream(s,null,o);}
    o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>2200)o.inSampleSize*=2;
    o.inJustDecodeBounds=false;o.inMutable=true;
    Bitmap b;try(InputStream s=Transfers.open(a,p)){b=BitmapFactory.decodeStream(s,null,o);}
    a.h.post(()->{if(part==p){pic=b;invalidate();if(b==null)a.toast("无法读取图片");}});
   }catch(Exception e){a.h.post(()->a.toast("图片不可用"));}
  });
 }
 void open(){
  d=new Dialog(a,android.R.style.Theme_Material_NoActionBar);LinearLayout box=a.box(true);box.setBackgroundColor(a.WHITE);a.pad(box,12,30);
  LinearLayout bar=a.box(false);a.add(bar,a.ui.action("clear","取消编辑",21,a.INK,d::dismiss),44,44);
  TextView info=a.txt("左右滑动切换 · 编辑后保存",12,a.GREY,false);info.setGravity(17);a.fill(bar,info);
  a.add(bar,a.button("完成",a.INK,a.WHITE,()->{
   if(pic!=null&&dirty&&c==a.composer&&!a.sending){
    ByteArrayOutputStream out=new ByteArrayOutputStream();pic.compress(Bitmap.CompressFormat.JPEG,93,out);
    part.sendId=java.util.UUID.randomUUID().toString();part.bytes=out.toByteArray();part.discard();part.uri=null;part.name="edited.jpg";c.render();
   }d.dismiss();
  }),60,44);box.addView(bar);a.fill(box,this);
  LinearLayout nav=a.box(false);
  for(String name:new String[]{"旋转","裁剪","标注","重置"}){
   TextView btn=a.button(name,a.LIGHT,a.INK,()->{
    if(pic==null)return;
    draw=name.equals("标注");crop=name.equals("裁剪");
    if(draw||crop){a.toast(draw?"滑动标记":"拖动选取保留区域");return;}
    if(name.equals("重置"))show(part);
    else{Matrix m=new Matrix();m.postRotate(90);pic=Bitmap.createBitmap(pic,0,0,pic.getWidth(),pic.getHeight(),m,true).copy(Bitmap.Config.ARGB_8888,true);dirty=true;invalidate();}
   });btn.setMinHeight(a.dp(46));a.fill(nav,btn);
  }
  box.addView(nav);d.setContentView(box);d.show();
 }
 protected void onDraw(Canvas canvas){
  if(pic==null)return;
  factor=Math.min((float)getWidth()/pic.getWidth(),(float)getHeight()/pic.getHeight());left=(getWidth()-pic.getWidth()*factor)/2;top=(getHeight()-pic.getHeight()*factor)/2;
  canvas.translate(left,top);canvas.scale(factor,factor);canvas.drawBitmap(pic,0,0,null);pen.setStrokeWidth(a.dp(3)/factor);if(crop)canvas.drawRect(rect,pen);
 }
 public boolean onTouchEvent(MotionEvent e){
  if(pic==null||factor<=0)return true;
  float px=Math.max(0,Math.min(pic.getWidth(),(e.getX()-left)/factor)),py=Math.max(0,Math.min(pic.getHeight(),(e.getY()-top)/factor));
  if(e.getAction()==0){x=px;y=py;start=e.getX();return true;}
  if(draw&&e.getAction()==2){new Canvas(pic).drawLine(x,y,px,py,pen);x=px;y=py;dirty=true;invalidate();}
  if(crop){rect.set(x,y,px,py);rect.sort();invalidate();
   if(e.getAction()==1&&rect.width()>10&&rect.height()>10){
    pic=Bitmap.createBitmap(pic,(int)rect.left,(int)rect.top,(int)rect.width(),(int)rect.height()).copy(Bitmap.Config.ARGB_8888,true);rect.setEmpty();crop=false;dirty=true;
   }
  }else if(!dirty&&!draw&&e.getAction()==1&&Math.abs(start-e.getX())>a.dp(60)){
   int step=start>e.getX()?1:-1;for(int n=c.files.indexOf(part)+step;n>=0&&n<c.files.size();n+=step)if(c.files.get(n).image){show(c.files.get(n));break;}
  }
  return true;
 }
}
