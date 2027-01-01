package lan.codex.mobile;

import android.app.Dialog;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

final class Picture extends View {
 final Main a;
 final Composer c;
 final Dialog d;
 final ArrayList<Composer.Part> images=new ArrayList<>();
 final Map<Composer.Part,byte[]> pending=new HashMap<>();
 final Map<Composer.Part,Bitmap> thumbs=new HashMap<>();
 final PhotoPager<Composer.Part> pager;
 final LinearLayout bar,nav;
 final TextView title,done;
 final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG),filter=new Paint(Paint.FILTER_BITMAP_FLAG);
 final RectF rect=new RectF();
 Composer.Part part;
 Figures.Zoom zoom;
 Bitmap pic;
 int ticket;
 boolean dirty,saving,dragging;
 String mode="";
 float x,y,factor,left,top;

 Picture(Main owner,Composer.Part initial){
  super(owner);a=owner;c=a.composer;part=initial;
  for(Composer.Part p:c.files)if(p.image)images.add(p);
  pen.setStrokeCap(Paint.Cap.ROUND);pen.setColor(0xffed5544);pen.setStyle(Paint.Style.STROKE);
  d=new Dialog(a,android.R.style.Theme_Material_NoActionBar);
  if(!a.ws.get("lock").isEmpty())d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  bar=a.box(false);a.pad(bar,8,8);
  a.add(bar,a.ui.action("clear","取消编辑",21,a.INK,d::dismiss),56,48);
  title=a.txt("",15,a.INK,true);title.setGravity(Gravity.CENTER);a.fill(bar,title);
  done=a.button("完成",0,a.BLUE,()->finish(null));done.setTextSize(15);a.pad(done,0,0);
  a.add(bar,done,56,48);
  nav=a.box(false);a.pad(nav,8,6);
  tool("旋转","rotate");tool("裁剪","crop");tool("标注","edit");tool("重置","reset");
  pager=new PhotoPager<Composer.Part>(a,images){
   Composer.Part selected(){return part;}
   boolean blocked(){return saving||!mode.isEmpty()||zoom!=null&&zoom.busy();}
   void commit(Composer.Part item){Picture.this.finish(item);}
   Bitmap preview(Composer.Part item){
    if(thumbs.containsKey(item))return thumbs.get(item);
    java.lang.ref.WeakReference<ImageView> ref=a.media.draftThumbs.get(item);
    ImageView v=ref==null?null:ref.get();
    return v!=null&&v.getDrawable() instanceof BitmapDrawable?((BitmapDrawable)v.getDrawable()).getBitmap():null;
   }
  };
 }
 void open(){
  a.media.close();a.media.previewDialog=d;
  LinearLayout box=a.box(true);box.setBackgroundColor(a.WHITE);
  box.addView(bar);a.fill(box,pager);
  FrameLayout footer=new FrameLayout(a);
  FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(a.dp(360),-2,Gravity.CENTER);
  footer.addView(nav,lp);box.addView(footer,-1,-2);
  footer.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
   int width=Math.min(r-l,a.dp(360));if(lp.width!=width){lp.width=width;nav.setLayoutParams(lp);}
  });
  d.setContentView(box);PreviewBar.safeArea(d.getWindow(),box);
  d.setOnDismissListener(v->{ticket++;pager.cancel();pending.clear();thumbs.clear();
   if(a.media.previewDialog==d)a.media.previewDialog=null;
  });
  d.show();show(part);
 }
 void tool(String label,String icon){
  TextView button=a.txt(label,12,a.INK,false);button.setTag(icon);
  button.setGravity(Gravity.CENTER);button.setMinHeight(a.dp(60));
  button.setCompoundDrawablePadding(a.dp(4));button.setFocusable(true);
  Ui.click(button,v->edit(label));a.fill(nav,button);
 }
 void refresh(){
  title.setText(images.size()>1?(images.indexOf(part)+1)+" / "+images.size():"图片");
  done.setEnabled(!saving);done.setAlpha(saving?.4f:1);
  for(int i=0;i<nav.getChildCount();i++){
   TextView button=(TextView)nav.getChildAt(i);
   boolean active=mode.contentEquals(button.getText());
   int color=active?a.BLUE:a.INK;
   boolean enabled=pic!=null&&!saving&&(i!=3||dirty||pending.containsKey(part)||!mode.isEmpty());
   button.setEnabled(enabled);button.setAlpha(enabled?1:.35f);button.setSelected(active);
   button.setTextColor(color);button.setBackground(a.ui.touch(active?a.LIGHT:0,16));
   button.setCompoundDrawablesWithIntrinsicBounds(null,a.ui.icon((String)button.getTag(),color,22),null,null);
  }
 }
 void show(Composer.Part p){
  part=p;mode="";dirty=false;pic=null;zoom=null;rect.setEmpty();dragging=false;
  int token=++ticket;
  pager.page.removeAllViews();
  ImageView placeholder=new ImageView(a);placeholder.setImageBitmap(pager.preview(p));
  pager.page.addView(placeholder,-1,-1);refresh();
  byte[] saved=pending.get(p);
  a.media.worker.execute(()->{
   try{
    BitmapFactory.Options o=new BitmapFactory.Options();o.inMutable=true;
    Bitmap b;
    if(saved!=null)b=BitmapFactory.decodeByteArray(saved,0,saved.length,o);
    else{
     o.inJustDecodeBounds=true;
     try(InputStream s=Transfers.open(a,p)){BitmapFactory.decodeStream(s,null,o);}
     o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>2200)o.inSampleSize*=2;
     o.inJustDecodeBounds=false;
     try(InputStream s=Transfers.open(a,p)){b=BitmapFactory.decodeStream(s,null,o);}
    }
    if(b==null)throw new IOException();
    a.h.post(()->{if(token==ticket&&d.isShowing()){pic=b;browse();}});
   }catch(Exception e){a.h.post(()->{
    if(token!=ticket||!d.isShowing())return;
    pager.page.removeAllViews();
    TextView retry=a.button("图片加载失败，轻点重试",0,a.INK,()->show(p));
    pager.page.addView(retry,new FrameLayout.LayoutParams(-1,a.dp(60),Gravity.CENTER));
   });}
  });
 }
 void browse(){
  mode="";dragging=false;rect.setEmpty();
  pager.page.removeAllViews();zoom=new Figures.Zoom(a,pic);
  Figures.Zoom current=zoom;
  zoom.tap=()->{if(current==zoom&&d.isShowing()&&!saving)pager.toggle(bar,(View)nav.getParent());};
  pager.page.addView(zoom,-1,-1);refresh();
 }
 void edit(String name){
  if(pic==null||saving||pager.settle!=null||pager.dragging)return;
  if(name.equals("重置")){pending.remove(part);thumbs.remove(part);show(part);return;}
  if(name.equals("旋转")){
   Matrix m=new Matrix();m.postRotate(90);
   pic=Bitmap.createBitmap(pic,0,0,pic.getWidth(),pic.getHeight(),m,true);
   dirty=true;browse();return;
  }
  if(mode.equals(name)){browse();return;}
  mode=name;zoom=null;rect.setEmpty();dragging=false;
  if(name.equals("标注")&&!pic.isMutable())pic=pic.copy(Bitmap.Config.ARGB_8888,true);
  if(getParent()==null){pager.page.removeAllViews();pager.page.addView(this,-1,-1);}
  refresh();invalidate();a.toast(name.equals("标注")?"滑动标记，再点标注退出":"拖动选取保留区域");
 }
 // Only Done writes to the composer. Page changes stage compressed edits off the UI thread.
 void finish(Composer.Part next){
  if(saving||pager.settle!=null||pager.dragging)return;
  if(!dirty){advance(next);return;}
  saving=true;refresh();Bitmap image=pic;int token=ticket;
  if(next!=null){
   ImageView incoming=new ImageView(a);incoming.setImageBitmap(pager.preview(next));
   pager.page.removeAllViews();pager.page.addView(incoming,-1,-1);
  }
  a.media.worker.execute(()->{
   try{
    ByteArrayOutputStream out=new ByteArrayOutputStream();
    if(!image.compress(Bitmap.CompressFormat.JPEG,93,out))throw new IOException();
    byte[] bytes=out.toByteArray();
    float f=Math.min(1,220f/Math.max(image.getWidth(),image.getHeight()));
    Bitmap small=Bitmap.createScaledBitmap(image,Math.max(1,Math.round(image.getWidth()*f)),Math.max(1,Math.round(image.getHeight()*f)),true);
    a.h.post(()->{
     if(token!=ticket||!d.isShowing())return;
     saving=false;pending.put(part,bytes);thumbs.put(part,small);dirty=false;advance(next);
    });
   }catch(Exception e){a.h.post(()->{if(token==ticket&&d.isShowing()){saving=false;browse();a.toast("保存失败，请重试");}});}
  });
 }
 void advance(Composer.Part next){
  if(next!=null){show(next);return;}
  if(!pending.isEmpty()){
   if(c!=a.composer||a.sending||!c.files.containsAll(pending.keySet())){refresh();a.toast("草稿已变化，无法保存");return;}
   for(Composer.Part p:pending.keySet()){
    p.sendId=UUID.randomUUID().toString();p.bytes=pending.get(p);p.discard();p.uri=null;p.name="edited.jpg";
   }
   c.render();
  }
  d.dismiss();
 }
 protected void onDraw(Canvas canvas){
  if(pic==null)return;
  factor=Math.min((float)getWidth()/pic.getWidth(),(float)getHeight()/pic.getHeight());
  left=(getWidth()-pic.getWidth()*factor)/2;top=(getHeight()-pic.getHeight()*factor)/2;
  canvas.translate(left,top);canvas.scale(factor,factor);canvas.drawBitmap(pic,0,0,filter);
  pen.setStrokeWidth(a.dp(3)/factor);if(!rect.isEmpty())canvas.drawRect(rect,pen);
 }
 public boolean onTouchEvent(MotionEvent e){
  if(pic==null||factor<=0||saving)return true;
  float px=Math.max(0,Math.min(pic.getWidth(),(e.getX()-left)/factor)),py=Math.max(0,Math.min(pic.getHeight(),(e.getY()-top)/factor));
  int action=e.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN){x=px;y=py;dragging=true;return true;}
  if(action==MotionEvent.ACTION_CANCEL||e.getPointerCount()>1){dragging=false;rect.setEmpty();invalidate();return true;}
  if(!dragging)return true;
  if(action==MotionEvent.ACTION_UP)dragging=false;
  if(mode.equals("标注")){
   if(x!=px||y!=py){new Canvas(pic).drawLine(x,y,px,py,pen);x=px;y=py;dirty=true;invalidate();}
  }else{
   rect.set(x,y,px,py);rect.sort();invalidate();
   if(action==MotionEvent.ACTION_UP){
    if(rect.width()>10&&rect.height()>10){
     pic=Bitmap.createBitmap(pic,(int)rect.left,(int)rect.top,(int)rect.width(),(int)rect.height());
     dirty=true;browse();
    }
    rect.setEmpty();
   }
  }
  return true;
 }
}
