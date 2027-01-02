package lan.codex.mobile;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.media.MediaMetadataRetriever;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.Locale;
import java.util.concurrent.*;
import java.util.function.Consumer;

final class Media {
 final Main a;
 final Clip.Posters posters=new Clip.Posters();
 byte[] pending;File pendingFile;Uri cameraUri;
 Dialog previewDialog;
 String cameraThread;
 void reset(){thumbnails.evictAll();photos.evictAll();close();}
 void close(){if(previewDialog!=null){previewDialog.dismiss();previewDialog=null;}}
 final ExecutorService worker=Executors.newSingleThreadExecutor();
 Media(Main a){this.a=a;}
 EditText editor(){
  EditText e=new EditText(a){
   private boolean attachText(CharSequence text){
    Composer c=a.composer;
    if(this!=a.editor||c==null||!hasFocus()||!isEnabled()||a.mobile.readonly||
       a.mobile.readonly||c.answering()||!PasteText.asFile(text))return false;
    if(a.sending||c.queueing){a.toast("请在发送完成后重新粘贴");return true;}
    if(c.files.size()>=128){a.toast("最多添加 128 项，请移除附件后重新粘贴");return true;}
    Composer.Part part=new Composer.Part(null,"粘贴文本-"+java.util.UUID.randomUUID().toString().substring(0,8)+".txt",false);
    part.bytes=text.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    c.files.add(part);
    a.tablet.enter.invalidate();
    c.render();
    return true;
   }
   private boolean sendPrediction(){
    return this==a.editor&&hasFocus()&&a.composer!=null&&a.composer.sendPrediction();
   }
   @Override public InputConnection onCreateInputConnection(EditorInfo info){
    InputConnection base=super.onCreateInputConnection(info);
    if(base==null)return null;
    return new InputConnectionWrapper(base,false){
     private boolean enter(CharSequence text){
      return !a.tablet.tablet&&("\n".contentEquals(text)||"\r\n".contentEquals(text)||"\r".contentEquals(text))&&sendPrediction();
     }
     @Override public boolean commitText(CharSequence text,int cursor){
      return attachText(text)||enter(text)||super.commitText(text,cursor);
     }
     @Override public boolean commitText(CharSequence text,int cursor,TextAttribute attributes){
      return attachText(text)||enter(text)||super.commitText(text,cursor,attributes);
     }
     @Override public boolean performEditorAction(int action){
      if(!a.tablet.tablet&&(action==EditorInfo.IME_ACTION_SEND||action==EditorInfo.IME_ACTION_DONE||
          action==EditorInfo.IME_ACTION_UNSPECIFIED)&&sendPrediction())return true;
      return super.performEditorAction(action);
     }
    };
   }
   @Override public boolean onKeyDown(int key,KeyEvent e){
    if(key==KeyEvent.KEYCODE_ENTER&&e.hasNoModifiers()&&!e.isCanceled()&&e.getRepeatCount()==0
       &&(e.getDeviceId()==KeyCharacterMap.VIRTUAL_KEYBOARD||(e.getFlags()&KeyEvent.FLAG_SOFT_KEYBOARD)!=0)
       &&sendPrediction())return true;
    return super.onKeyDown(key,e);
   }
   @Override protected void onSelectionChanged(int start,int end){
    super.onSelectionChanged(start,end);
    if(a.editor==this&&a.composer!=null)a.composer.picker.changed();
   }
   @Override public boolean onTouchEvent(MotionEvent event){
    return a.editor==this&&a.composer!=null&&a.composer.picker.touch(event)||super.onTouchEvent(event);
   }
   // The IME owns the first pass, even when it keeps pinyin in a separate window.
   @Override public boolean onKeyPreIme(int key,KeyEvent e){
    if(a.editor==this&&a.tablet.tablet&&a.tablet.spaceHold.beforeIme(e))return true;
    if(key==KeyEvent.KEYCODE_TAB&&a.editor==this&&a.composer!=null&&a.composer.picker.key(e))return true;
    if(key==KeyEvent.KEYCODE_TAB&&a.editor==this&&a.tablet.predictionKey(e))return true;
    if((key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER)&&a.editor==this
      &&a.tablet.active&&a.tablet.connected&&e.getDeviceId()!=KeyCharacterMap.VIRTUAL_KEYBOARD&&(e.getFlags()&KeyEvent.FLAG_SOFT_KEYBOARD)==0){
     if(!e.hasNoModifiers()){a.tablet.enter.invalidate();return a.tablet.dispatch(e)||super.onKeyPreIme(key,e);}
     if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0)
      a.tablet.enter.observe(e.getDownTime(),e.getDeviceId(),android.view.inputmethod.BaseInputConnection.getComposingSpanStart(getText())>=0);
    }
    return super.onKeyPreIme(key,e);
   }
   public boolean onTextContextMenuItem(int id){
    if(id==android.R.id.paste||id==android.R.id.pasteAsPlainText){
     ClipData d=a.getSystemService(ClipboardManager.class).getPrimaryClip();
     if(d!=null&&d.getItemCount()>0){
      if(id==android.R.id.paste&&d.getItemAt(0).getUri()!=null){clip(d);return true;}
      if(d.getItemCount()==1&&attachText(d.getItemAt(0).getText()))return true;
     }
    }
    return super.onTextContextMenuItem(id);
   }
  };
  e.setTextColor(a.INK);e.setHintTextColor(a.GREY);e.setTextSize(16);e.setHint("给 Codex 发消息");e.setBackground(null);
  e.setOnDragListener((v,d)->{
   if(d.getAction()==DragEvent.ACTION_DRAG_STARTED)return d.getClipDescription()!=null&&!d.getClipDescription().hasMimeType("text/plain");
   if(d.getAction()==DragEvent.ACTION_DROP){a.requestDragAndDropPermissions(d);clip(d.getClipData());}
   return true;
  });return e;
 }
 void clip(ClipData d){
  if(d==null||a.composer==null||a.sending)return;
  Intent it=new Intent();it.setClipData(d);a.composer.result(d.getDescription().hasMimeType("image/*")?41:42,it);
 }
 void clearCamera(){
  if(cameraUri!=null){LocalFiles.file(a,cameraUri).delete();cameraUri=null;}
 }
 void camera(){
  if(a.checkSelfPermission("android.permission.CAMERA")!=0){a.permission(new String[]{"android.permission.CAMERA"},88);return;}
  cameraThread=a.thread;try{
   cameraUri=LocalFiles.make(a,".jpg");
   Intent take=new Intent("android.media.action.IMAGE_CAPTURE").putExtra(android.provider.MediaStore.EXTRA_OUTPUT,cameraUri).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION);
   take.setClipData(ClipData.newRawUri("capture",cameraUri));a.startActivityForResult(take,88);}catch(Exception ex){clearCamera();a.toast("相机不可用");}
 }
 void result(int code,int r,Intent it){
  byte[] bytes=pending;pending=null;
  File download=pendingFile;pendingFile=null;
  if(r!=Activity.RESULT_OK){if(code==88&&cameraUri!=null){LocalFiles.file(a,cameraUri).delete();cameraUri=null;}return;}
  if(code==88){
   if(!a.thread.equals(cameraThread)){clearCamera();a.toast("会话已切换，请重新拍摄");return;}if(a.composer==null||a.composer.files.size()>=128){clearCamera();return;}
   if(cameraUri!=null&&LocalFiles.file(a,cameraUri).length()>0){
    Composer.Part shot=new Composer.Part(cameraUri,"camera.jpg",true);shot.cameraFile=LocalFiles.file(a,cameraUri);a.composer.files.add(shot);cameraUri=null;a.composer.render();return;
   }
   clearCamera();Bitmap b=it==null?null:it.getParcelableExtra("data");if(b==null){a.toast("相机未返回照片");return;}
   ByteArrayOutputStream out=new ByteArrayOutputStream();b.compress(Bitmap.CompressFormat.JPEG,95,out);
   Composer.Part part=new Composer.Part(null,"camera.jpg",true);part.bytes=out.toByteArray();a.composer.files.add(part);a.composer.render();return;
  }
  if(it==null)return;
  if(download!=null){worker.execute(()->{try(InputStream src=new FileInputStream(download);OutputStream dst=a.getContentResolver().openOutputStream(it.getData(),"wt")){Transfers.copy(src,dst);a.h.post(()->a.toast("已保存"));}catch(Exception e){a.h.post(()->a.toast("保存失败"));}});return;}
  if(bytes!=null)worker.execute(()->{try(OutputStream s=a.getContentResolver().openOutputStream(it.getData(),"wt")){s.write(bytes);a.h.post(()->a.toast("已保存"));}catch(Exception e){a.h.post(()->a.toast("保存失败"));}});
 }
 final java.util.WeakHashMap<Composer.Part,java.lang.ref.WeakReference<ImageView>> draftThumbs=new java.util.WeakHashMap<>();
 void thumbnail(FrameLayout row,Composer.Part p){
  ImageView v=new ImageView(a);v.setBackground(a.ui.touch(a.LIGHT,15));v.setClipToOutline(true);
  row.addView(v,new FrameLayout.LayoutParams(a.dp(74),a.dp(74),Gravity.START|Gravity.BOTTOM));
  if(p.video){
   v.setContentDescription("预览视频");
   Ui.click(v,x->{if(!a.sending)new ClipPlayer(this,p).open();});
   ImageView play=a.ui.glyph("play",Color.WHITE,15);play.setBackground(a.bg(0x99000000,16));
   FrameLayout.LayoutParams badge=new FrameLayout.LayoutParams(a.dp(30),a.dp(30),Gravity.START|Gravity.BOTTOM);
   badge.setMarginStart(a.dp(22));badge.bottomMargin=a.dp(22);row.addView(play,badge);
   videoCover(v,p);return;
  }
  v.setContentDescription("编辑图片");Ui.click(v,x->{if(!a.sending)new Picture(a,p).open();});
  draftThumbs.put(p,new java.lang.ref.WeakReference<>(v));
  v.setImageDrawable(a.ui.icon("image",a.GREY,24));v.setScaleType(ImageView.ScaleType.CENTER);
  worker.execute(()->{try{
   BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;
   try(InputStream s=Transfers.open(a,p)){BitmapFactory.decodeStream(s,null,opt);}
   opt.inSampleSize=1;while(Math.max(opt.outWidth,opt.outHeight)/opt.inSampleSize>220)opt.inSampleSize*=2;
   opt.inJustDecodeBounds=false;
   Bitmap b;try(InputStream s=Transfers.open(a,p)){b=BitmapFactory.decodeStream(s,null,opt);}
   if(b!=null)a.h.post(()->{v.setScaleType(ImageView.ScaleType.CENTER_CROP);v.setImageBitmap(b);});
  }catch(Exception ignored){}});
 }
 void videoCover(ImageView v,Composer.Part p){
  String key="draft:"+p.sendId;
  v.setScaleType(ImageView.ScaleType.CENTER_CROP);
  Bitmap cached=thumbnails.get(key);
  if(cached!=null){v.setImageBitmap(cached);return;}
  int rev=a.version;
  worker.execute(()->{
   if(a.version!=rev)return;
   MediaMetadataRetriever r=new MediaMetadataRetriever();
   try{
    r.setDataSource(a,p.uri);
    Bitmap frame=r.getScaledFrameAtTime(-1,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,320,320);
    if(frame==null)frame=r.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,320,320);
    Bitmap cover=frame;
    if(cover!=null)a.h.post(()->{
     if(a.version==rev){thumbnails.put(key,cover);v.setImageBitmap(cover);}
    });
   }catch(Exception ignored){} // Keep playback available when the decoder cannot extract a cover.
   finally{try{r.release();}catch(Exception ignored){}}
  });
 }
 Bitmap decode(byte[] b,int max){
  BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(b,0,b.length,o);
  o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>max)o.inSampleSize*=2;
  o.inJustDecodeBounds=false;return BitmapFactory.decodeByteArray(b,0,b.length,o);
 }
 final java.util.WeakHashMap<JSONObject,java.lang.ref.WeakReference<ImageView>> origins=new java.util.WeakHashMap<>();
 void attach(LinearLayout row,JSONObject m,boolean photosFirst,java.util.Set<Integer> placed){
  attach(row,m,photosFirst,placed,new java.util.ArrayList<>(),-1);
 }
 void attach(LinearLayout row,JSONObject m,boolean photosFirst,java.util.Set<Integer> placed,
             java.util.List<JSONObject> images,int only){
  attach(row,m,photosFirst,placed,images,only,a.thread);
 }
 void attach(LinearLayout row,JSONObject m,boolean photosFirst,java.util.Set<Integer> placed,
             java.util.List<JSONObject> images,int only,String owner){
  JSONArray files=m.optJSONArray("files");if(files==null)return;
  for(int i=0;i<files.length();i++){
   if(only>=0&&i!=only)continue;
   JSONObject f=files.optJSONObject(i);String name=f.optString("name");
   String fileName=f.optString("fileName","");
   boolean image=fileName.isEmpty()&&name.toLowerCase(Locale.ROOT).matches(".*[.](png|jpe?g|gif|webp|bmp|tiff?|avif|heic)");
   if(placed!=null&&placed.contains(i)||m.optBoolean("user")&&photosFirst!=image)continue;
   String label=!fileName.isEmpty()?fileName:image&&m.optBoolean("user")?"图片":name;
   JSONObject b=Workspace.obj("id",owner,"pos",m.optLong("pos"),"index",i,"name",name,"size",f.optLong("size"),"displayName",label,"webPath",f.optString("webPath"));
   if(Clip.video(name)&&fileName.isEmpty()){Clip.add(this,row,b,name,true,f);continue;}
   boolean photo=image;
   if(photo){
    boolean compact=m.optBoolean("user")&&photosFirst;
    images.add(b);ImageView thumb=new ImageView(a);
    origins.put(b,new java.lang.ref.WeakReference<>(thumb));
    thumb.setContentDescription("预览图片 "+(images.size()));thumb.setBackground(a.bg(a.LIGHT,compact?8:only<0?16:9));thumb.setClipToOutline(true);
    thumb.setImageDrawable(a.ui.icon("image",a.GREY,24));thumb.setScaleType(ImageView.ScaleType.CENTER);
    if(only<0&&row.getChildCount()>0)a.gap(row,6);a.add(row,thumb,compact?80:148,compact?80:142);
    thumb.setOnLongClickListener(v->{fetch("/media",b,name,false);return true;});
    loadPhoto(thumb,b,images,compact,only>=0,a.link,a.version,0);
    continue;
   }
   TextView chip=a.button(label+"  ·  "+(f.optLong("size")+1023)/1024+" KB",a.LIGHT,a.INK,()->fetch("/media",b,name,true,null));
   chip.setOnLongClickListener(x->{fetch("/media",b,name,false);return true;});
   a.one(chip);chip.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);a.ui.lead(chip,"file",a.BLUE,20,10);chip.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
   chip.setBackground(a.ui.touch(a.LIGHT,15));a.pad(chip,14,8);chip.setTextSize(14);a.gap(row,6);a.add(row,chip,-1,52);
  }
 }
 final android.util.LruCache<String,Bitmap> thumbnails=new android.util.LruCache<String,Bitmap>(8*1024*1024){
  protected int sizeOf(String key,Bitmap image){return image.getAllocationByteCount();}
 };
 void loadPhoto(ImageView thumb,JSONObject item,java.util.List<JSONObject> images,boolean compact,boolean inline,Link link,int rev,int attempt){
  if(a.version!=rev||a.link!=link||worker.isShutdown())return;
  String name=item.optString("name");
  Ui.click(thumb,v->fetch("/media",item,name,true,images));
  worker.execute(()->{
   if(a.version!=rev||a.link!=link)return;
   try{
    String key=rev+":"+compact+":"+item.toString();
    Bitmap cached=thumbnails.get(key);
    Bitmap pic=cached==null?decode(image(link,item,rev,()->a.version==rev&&a.link==link),compact?400:840):cached;
    if(pic==null)throw new IOException("decode");
    if(cached==null&&a.version==rev)thumbnails.put(key,pic);
    a.h.post(()->{
     if(a.version!=rev||a.link!=link)return;
     if(compact){
      thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);thumb.setImageBitmap(pic);return;
     }
     int maxWidth=Math.min(a.dp(inline?256:265),Math.max(a.dp(110),a.frame.getWidth()-a.dp(112)));
     float fit=Math.min(maxWidth/(float)pic.getWidth(),a.dp(245)/(float)pic.getHeight());
     ViewGroup.LayoutParams lp=thumb.getLayoutParams();
     lp.width=Math.max(1,Math.round(pic.getWidth()*fit));lp.height=Math.max(1,Math.round(pic.getHeight()*fit));
     thumb.setLayoutParams(lp);thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);thumb.setImageBitmap(pic);
     if(a.timeline!=null&&a.timeline.stick)a.bottom();
    });
   }catch(Exception failed){
    a.h.postDelayed(()->{
     if(a.version!=rev||a.link!=link||!thumb.isAttachedToWindow())return;
     if(attempt<2&&a.resumed&&!a.ws.locked&&thumb.isShown()){
      loadPhoto(thumb,item,images,compact,inline,link,rev,attempt+1);return;
     }
     thumb.setImageDrawable(a.ui.icon("refresh",a.GREY,24));
     CharSequence label=thumb.getContentDescription();
     thumb.setContentDescription("重新加载图片");thumb.setTooltipText("重新加载图片");
     Ui.click(thumb,v->{
      thumb.setContentDescription(label);thumb.setTooltipText(null);
      thumb.setImageDrawable(a.ui.icon("image",a.GREY,24));
      loadPhoto(thumb,item,images,compact,inline,link,rev,0);
     });
    },attempt==0?850:attempt==1?2500:0);
   }
  });
 }
 byte[] bytes(Link l,String route,JSONObject b)throws Exception{return android.util.Base64.decode(l.post(route,b).getString("data"),0);}
 void clearChunks(){

   a.ws.confirm("清除已下载的临时分块？不会移除另存到手机的文件。",()->worker.execute(()->{
    photos.evictAll();posters.clear();
    File[] chunks=a.getCacheDir().listFiles((dir,n)->n.matches("lan-[a-f0-9]{64}\\.part"));
    if(chunks!=null)for(File f:chunks)if(!f.equals(pendingFile))f.delete();
    a.h.post(()->a.toast("清理完成"));
   }));
 }
 void share(String name,byte[] bytes){
   try{
    String ext=name.substring(name.lastIndexOf('.'));Uri u=LocalFiles.make(a,ext);
    try(FileOutputStream s=new FileOutputStream(LocalFiles.file(a,u))){s.write(bytes);}
    a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType(a.getContentResolver().getType(u)).putExtra(Intent.EXTRA_STREAM,u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),"分享文件"));
   }catch(Exception e){a.toast("无法分享该文件");}
 }
 // Serialized by worker. Each visible conversation has an independent byte cache.
 private final android.util.LruCache<String,byte[]> photos=new android.util.LruCache<String,byte[]>(16*1024*1024){
  protected int sizeOf(String key,byte[] bytes){return bytes.length;}
 };
 static boolean proxy(JSONObject b){return b!=null&&(b.optLong("size")>16777216||b.optString("name").toLowerCase(Locale.ROOT).matches(".*[.](bmp|tiff?|avif|heic)"));}
 byte[] image(Link link,JSONObject b,int revision,java.util.function.BooleanSupplier valid)throws Exception{
  String key=revision+":"+link.pin+":"+b.optString("id")+":"+b.optLong("pos")+":"+b.optInt("index")+":"+b.optString("name")+":"+b.optLong("size")+":"+b.optString("projectPath","");
  byte[] data=photos.get(key);
  if(data==null){
   Link l=new Link(link.base,link.pin);l.token=link.token;
   if(!valid.getAsBoolean())throw new InterruptedIOException();
   data=proxy(b)&&!b.has("tool")?bytes(l,"/media",new JSONObject(b.toString()).put("screen",true)):b.optLong("size")>0&&b.optLong("size")<2097152?bytes(l,"/media",b):Transfers.read(Transfers.download(a,l,b,valid));
   if(valid.getAsBoolean())photos.put(key,data);
  }
  return data;
 }
 void fetch(String route,JSONObject b,String name,boolean preview){fetch(route,b,name,preview,null);}
 void fetch(String route,JSONObject b,String name,boolean preview,java.util.List<JSONObject> images){
  String lower=name.toLowerCase(Locale.ROOT);
  if(preview&&!b.optString("webPath").isEmpty()){
   DevPreview.open(a,b.optString("id"),b.optString("webPath"),null);return;
  }
  if(preview&&route.equals("/media")&&(lower.endsWith(".html")&&b.optLong("size")>16777216)){
   if(lower.endsWith(".html"))a.toast("HTML 超过 16 MB，请保存后打开");
   fetch(route,b,name,false,images);return;
  }
  if(preview&&route.equals("/media")){a.root.requestFocus();a.hide();}
  if(preview&&route.equals("/media")&&name.toLowerCase(Locale.ROOT).matches(".*[.](png|jpe?g|gif|webp|bmp|tiff?|avif|heic)")){
   new PhotoViewer(this,images).open(b);return;
  }
  if(preview&&route.equals("/media")&&Clip.video(name)&&b.optLong("size")>2097152){
   new ClipPlayer(this,null,name,b,images).open();return;
  }
  int rev=a.version;Link connection=a.link;
  TextView detail=a.txt(name,15,a.GREY,false);
  boolean chunked=route.equals("/media");
  boolean head=chunked&&preview&&!lower.endsWith(".html")&&TextHead.supported(name)&&b.optLong("size")>TextHead.LIMIT;
  if(head)detail.setText(name+" · 分页读取");
  Prompt prompt=new Prompt(a).setTitle(head?"正在读取预览":preview?"正在加载文件":"正在下载").setView(detail).setNegativeButton(head?"取消":"取消下载",null);
  if(chunked&&!head)prompt.setNeutralButton("暂停并稍后续传",null);
  // Dismissing this dialog interrupts the transfer. Require an explicit action.
  Panel progress=prompt.show(false);
  if(progress==null)return;
  worker.execute(()->{try{Link l=new Link(connection.base,connection.pin);l.token=connection.token;
   if(head){
    long offset=b.optLong("textOffset");
    JSONObject first=l.post("/media",new JSONObject(b.toString()).put("offset",offset));
    byte[] data=android.util.Base64.decode(first.getString("data"),0);
    if(data.length!=Math.min(first.getLong("size")-offset,524288L)||!Transfers.hash(data).equals(first.getString("check")))throw new IOException("chunk");
    if(b.has("textVersion")&&!first.getString("version").equals(b.optString("textVersion")))throw new IOException("changed");
    String text=TextHead.decode(data);
    long next=offset+text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
    JSONObject more=next<first.getLong("size")?new JSONObject(b.toString()).put("textOffset",next).put("textVersion",first.getString("version")):null;
    a.h.post(()->{
     if(!progress.isShowing())return;
     progress.dismiss();if(rev!=a.version||!a.resumed||a.ws.locked)return;
     close();Dialog d=previewDialog=new Dialog(a,a.dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
     LinearLayout box=a.box(true);box.setBackgroundColor(a.WHITE);a.pad(box,12,32);
     LinearLayout bar=a.box(false);a.add(bar,a.ui.action("back","返回",23,a.INK,d::dismiss),44,44);
     TextView title=a.txt(name,15,a.INK,true);a.one(title);a.fill(bar,title);
     a.add(bar,a.button("保存全文",a.INK,a.WHITE,()->{d.dismiss();fetch(route,b,name,false);}),-2,46);
     if(more!=null)a.add(bar,a.button("下一页",a.LIGHT,a.BLUE,()->{d.dismiss();fetch(route,more,name,true);}),-2,46);
     box.addView(bar);box.addView(a.txt("从第 "+(offset+1)+" 字节开始 · "+(more==null?"末页":"可继续阅读"),13,a.GREY,false));
     new TextPreview(a,box,text,false);
     if(!a.ws.get("lock").isEmpty())d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
     d.setContentView(box);d.show();
    });
    return;
   }
   long start=System.currentTimeMillis();int[] first={-1};
   l.progress=p->{if(first[0]<0)first[0]=p;long ms=Math.max(1,System.currentTimeMillis()-start);long speed=b.optLong("size")*10L*(p-first[0])/ms;
    String extra=speed>0?"\n约 "+android.text.format.Formatter.formatShortFileSize(a,speed)+"/s  ·  剩余 "+(100-p)*ms/1000/Math.max(1,p-first[0])+" 秒":"";
    a.h.post(()->{if(progress.isShowing())detail.setText(name+"  "+p+"%"+extra);});};
   if(route.equals("/media")){
    File file=Transfers.download(a,l,b,()->progress.isShowing()&&a.version==rev);
    boolean play=preview&&Clip.video(name);
    byte[] small=file.length()<=16777216&&preview&&!play?Transfers.read(file):null;
    a.h.post(()->{
     if(!progress.isShowing())return;progress.dismiss();if(rev!=a.version||!a.resumed||a.ws.locked)return;

     if(preview&&ArchivePreview.handles(lower)){ArchivePreview.open(this,file,name,rev);return;}
     if(play)new ClipPlayer(this,file,name,b,images).open();else if(small!=null)preview(small,name,0);else{pendingFile=file;save(name,null);}
    });return;
   }
   byte[] data=bytes(l,route,b);
   a.h.post(()->{if(!progress.isShowing())return;progress.dismiss();if(rev==a.version&&a.resumed&&!a.ws.locked){if(preview)preview(data,name,0);else save(name,data);}});
  }catch(Exception e){a.h.post(()->{if(!progress.isShowing())return;progress.dismiss();if(rev==a.version&&a.resumed)new Prompt(a).setTitle(preview?"预览加载失败":"下载失败").setMessage("请检查电脑连接和文件是否仍然可用。").setPositiveButton("重试",(d,i)->fetch(route,b,name,preview,images)).setNegativeButton("取消",null).show();});}});
 }
 void save(String name,byte[] bytes){
  pending=bytes;
  try{a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(name.endsWith(".apk")?"application/vnd.android.package-archive":name.toLowerCase(Locale.ROOT).endsWith(".zip")?"application/zip":"application/octet-stream").putExtra(Intent.EXTRA_TITLE,name),89);}
  catch(Exception e){pending=null;pendingFile=null;a.toast("文件选择器不可用");}
 }
 void continuous(File file,int first,Dialog owner){
  try{
   PdfRenderer pdf=new PdfRenderer(ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY));
   Dialog full=new Dialog(a,android.R.style.Theme_Material_NoActionBar);ListView list=new ListView(a);list.setDividerHeight(a.dp(8));
   list.setAdapter(new BaseAdapter(){
    public int getCount(){return pdf.getPageCount();}
    public Object getItem(int i){return i;}
    public long getItemId(int i){return i;}
    public View getView(int i,View recycled,ViewGroup parent){
     ImageView v=recycled instanceof ImageView?(ImageView)recycled:new ImageView(a);
     v.setAdjustViewBounds(true);v.setContentDescription("第 "+(i+1)+" 页");v.setScaleType(ImageView.ScaleType.FIT_CENTER);
     try(PdfRenderer.Page page=pdf.openPage(i)){
      int width=Math.min(1280,a.getResources().getDisplayMetrics().widthPixels);
      Bitmap bmp=Bitmap.createBitmap(width,Math.max(1,Math.min(2600,(int)((double)width*page.getHeight()/page.getWidth()))),Bitmap.Config.ARGB_8888);
      bmp.eraseColor(Color.WHITE);page.render(bmp,null,null,1);v.setImageBitmap(bmp);
     }catch(Exception e){v.setImageDrawable(null);}
     return v;
    }
   });
   list.setOnItemClickListener((p,v,i,id)->{Ui.tap(v);full.dismiss();});full.setContentView(list);full.setOnDismissListener(x->{list.setAdapter(null);pdf.close();});
   full.show();list.setSelection(first);owner.setOnDismissListener(x->{full.dismiss();file.delete();});
  }catch(Exception e){a.toast("无法连续阅读");}
 }
 void external(byte[] bytes,String name){
  try{
   Uri u=LocalFiles.make(a,name.substring(name.lastIndexOf('.')));
   try(FileOutputStream s=new FileOutputStream(LocalFiles.file(a,u))){s.write(bytes);}
   a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_VIEW).setDataAndType(u,a.getContentResolver().getType(u)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),"选择查看应用"));
  }catch(Exception e){a.toast("无法打开，请另存");}
 }
 void preview(byte[] bytes,String name,int index){
  String n=name.toLowerCase(Locale.ROOT);
  close();Dialog d=previewDialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar);
  LinearLayout box=a.box(true);box.setBackgroundColor(a.WHITE);
  PreviewBar bar=new PreviewBar(a,name,d::dismiss,()->share(name,bytes),()->save(name,bytes));
  box.addView(bar);
  try{
   if(n.endsWith(".pdf")||n.endsWith(".mp4")||n.endsWith(".webm")||n.endsWith(".mp3")||n.endsWith(".wav")||n.endsWith(".m4a")){
    File tmp=File.createTempFile("preview",n.substring(n.lastIndexOf('.')),a.getCacheDir());
    d.setOnDismissListener(x->tmp.delete());try(FileOutputStream s=new FileOutputStream(tmp)){s.write(bytes);}
    if(n.endsWith(".pdf")){
     try(PdfRenderer pdf=new PdfRenderer(ParcelFileDescriptor.open(tmp,ParcelFileDescriptor.MODE_READ_ONLY));PdfRenderer.Page page=pdf.openPage(index)){
      Bitmap bmp=Bitmap.createBitmap(1400,Math.max(1,Math.min(3000,(int)(1400.0*page.getHeight()/page.getWidth()))),Bitmap.Config.ARGB_8888);
      bmp.eraseColor(Color.WHITE);page.render(bmp,null,null,1);Figures.Zoom zoom=new Figures.Zoom(a,bmp);a.fill(box,zoom);int count=pdf.getPageCount();
      TextView continuous=a.button("连续阅读 · 轻点页面返回",a.LIGHT,a.INK,()->continuous(tmp,index,d));
      continuous.setMinHeight(a.dp(48));box.addView(continuous,a.ui.inset(-2,12,8));
      LinearLayout nav=a.box(false);
      for(int step:new int[]{-1,1}){
       if(step>0){TextView counter=a.txt((index+1)+" / "+count,14,a.GREY,true);counter.setGravity(Gravity.CENTER);a.add(nav,counter,86,48);}
       TextView button=a.button(step<0?"上一页":"下一页",a.LIGHT,a.INK,()->{d.dismiss();preview(bytes,name,index+step);});
       button.setEnabled(index+step>=0&&index+step<count);button.setAlpha(button.isEnabled()?1f:.38f);button.setMinHeight(a.dp(48));a.fill(nav,button);
      }
      LinearLayout.LayoutParams navigation=a.ui.inset(-2,12,0);navigation.bottomMargin=a.dp(8);
      box.addView(nav,navigation);
      zoom.tap=()->{
       int visibility=bar.isShown()?View.GONE:View.VISIBLE;
       bar.setVisibility(visibility);nav.setVisibility(visibility);continuous.setVisibility(visibility);
      };
      zoom.flip=step->{int next=index+step;if(next>=0&&next<count&&d.isShowing()){d.dismiss();preview(bytes,name,next);}};
     }
    }else{
     FrameLayout stage=new FrameLayout(a);a.fill(box,stage);
     VideoView v=new VideoView(a);stage.addView(v,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
     d.setOnDismissListener(x->{v.stopPlayback();tmp.delete();});
     v.setOnErrorListener((player,what,extra)->{a.toast("媒体无法播放，请保存后打开");return true;});MediaController c=new MediaController(a);v.setMediaController(c);c.setAnchorView(v);v.setVideoPath(tmp.getPath());v.start();
     a.add(box,a.button("切换全屏",a.LIGHT,a.INK,()->bar.setVisibility(bar.isShown()?View.GONE:View.VISIBLE)),-1,42);
    }
   }else if(n.endsWith(".html")){
    android.webkit.WebView page=new android.webkit.WebView(a);
    d.setOnDismissListener(x->{box.removeView(page);page.destroy();});
    Visualization.sandbox(page,new String(bytes,java.nio.charset.StandardCharsets.UTF_8),false,()->{
     d.dismiss();a.toast("网页加载失败，请保存后打开");
    });
    a.fill(box,page);
   }else if(n.endsWith(".md")&&bytes.length<150000){
    new TextPreview(a,box,new String(bytes,java.nio.charset.StandardCharsets.UTF_8),true);
   }else if(TextHead.supported(name)){
    String text=TextHead.decode(bytes);
    new TextPreview(a,box,text+(bytes.length>150000?"\n…保存查看全文":""),false);
   }else if(n.endsWith(".docx")||n.endsWith(".xlsx")||n.endsWith(".pptx")){
    a.add(box,a.button("用其他应用打开",a.LIGHT,a.INK,()->external(bytes,name)),-1,54);
   }else throw new IOException();
  }catch(Exception e){box.addView(a.txt("此文件无法直接预览",15,a.GREY,false));a.add(box,a.button("保存到本机",a.LIGHT,a.INK,()->save(name,bytes)),-1,48);}
  if(!a.ws.get("lock").isEmpty())d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  d.setContentView(box);PreviewBar.safeArea(d.getWindow(),box);d.show();
 }
}
