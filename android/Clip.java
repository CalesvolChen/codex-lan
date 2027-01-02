package lan.codex.mobile;

import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.concurrent.*;
import java.util.*;
import org.json.*;
import org.commonmark.node.Node;
import org.commonmark.node.Image;
import org.commonmark.node.Text;

final class Clip {
 static boolean video(String name){return name.toLowerCase(Locale.ROOT).matches(".*[.](mp4|mov|webm|m4v|mkv|avi|3gp)");}
 static boolean inline(Media media,LinearLayout row,JSONObject msg,Node node,Set<Integer> placed){
  boolean cover=node instanceof Image;
  String dest=cover?((Image)node).getDestination():node instanceof org.commonmark.node.Link?((org.commonmark.node.Link)node).getDestination():"";
  JSONArray files=msg.optJSONArray("files");
  if(files==null||dest.isEmpty())return false;
  for(int i=0;i<files.length();i++){
   JSONObject f=files.optJSONObject(i);String name=f.optString("name"),source=f.optString("source","");
   if(!video(name)||placed.contains(i)||!(source.equals(dest)||source.equals("<"+dest+">")))continue;
   String label=node.getFirstChild() instanceof Text?((Text)node.getFirstChild()).getLiteral():name;
   JSONObject item=Workspace.obj("id",media.a.thread,"pos",msg.optLong("pos"),"index",i,"name",name,"size",f.optLong("size"));
   add(media,row,item,label,cover,f);placed.add(i);return true;
  }
  return false;
 }
 static final class Poster {
  final Bitmap bitmap;final long seconds;
  Poster(Bitmap frame,long duration){bitmap=frame;seconds=duration;}
 }
 // Keep decoded frames across conversation switches, scoped to the paired computer.
 final static class Posters {
  final ExecutorService pool=Executors.newFixedThreadPool(2);
  final android.util.LruCache<String,Poster> cache=new android.util.LruCache<String,Poster>(12*1024*1024){
   protected int sizeOf(String key,Poster poster){return poster.bitmap.getAllocationByteCount();}
  };
  volatile int epoch;
  void clear(){epoch++;cache.evictAll();}
  final Map<String,List<java.util.function.Consumer<Poster>>> waiting=new HashMap<>();
  void prime(Media media,JSONObject page,long anchor){
   JSONArray rows=page.optJSONArray("messages");
   int budget=2,focus=rows.length()-1;
   if(anchor>=0){
    while(focus>=0&&rows.optJSONObject(focus).optLong("pos")!=anchor)focus--;
    if(focus<0)return;
   }
   for(int i=Math.max(focus-1,0);i<=focus+1&&i<rows.length()&&budget>0;i++){
    JSONObject row=rows.optJSONObject(i);JSONArray files=row.optJSONArray("files");
    if(!row.optString("text").contains("!["))continue;
    for(int j=0;files!=null&&j<files.length()&&budget>0;j++){
     JSONObject f=files.optJSONObject(j);String version=f.optString("posterKey");
     if(version.isEmpty())continue;
     JSONObject item=Workspace.obj("id",media.a.thread,"pos",row.optLong("pos"),"index",j,
       "name",f.optString("name"),"size",f.optLong("size"));
     load(media,item,version,p->{});budget--;
    }
   }
  }
  void load(Media media,JSONObject item,String version,java.util.function.Consumer<Poster> show){
   Main a=media.a;Link link=a.link;
   if(link==null)return;
   int rev=a.version,token=epoch;
   String key=link.pin+":"+version;
   String id=rev+":"+token+":"+key;
   if(!version.isEmpty()){
    Poster hit=cache.get(key);
    if(hit!=null){show.accept(hit);return;}
    List<java.util.function.Consumer<Poster>> pending=waiting.get(id);
    if(pending!=null){pending.add(show);return;}
    pending=new ArrayList<>();pending.add(show);waiting.put(id,pending);
   }
   java.util.function.BooleanSupplier valid=()->a.version==rev&&a.link==link&&epoch==token;
   java.util.function.Consumer<Poster> deliver=poster->{
    if(poster!=null)poster.bitmap.prepareToDraw();
    a.h.post(()->{
     List<java.util.function.Consumer<Poster>> pending=waiting.remove(id);
     if(!valid.getAsBoolean()||poster==null)return;
     if(!version.isEmpty())cache.put(key,poster);
     if(pending==null)show.accept(poster);
     else for(java.util.function.Consumer<Poster> listener:pending)listener.accept(poster);
    });
   };
   pool.execute(()->{
    if(!valid.getAsBoolean()){deliver.accept(null);return;}
    if(!version.isEmpty()){
     try{
      JSONObject request=new JSONObject(item.toString()).put("posterKey",version);
      JSONObject response=link.post("/media",request);
      byte[] bytes=android.util.Base64.decode(response.getString("data"),0);
      Bitmap bmp=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
      if(bmp!=null){deliver.accept(new Poster(bmp,response.optLong("seconds")));return;}
     }catch(Exception ignored){}
    }
    // Older desktops or missing decoder. Serialize full-file reads with playback.
    if(item.optLong("size")>16777216||!valid.getAsBoolean()){deliver.accept(null);return;}
    a.h.post(()->{
     if(!valid.getAsBoolean()||a.isDestroyed()){deliver.accept(null);return;}
     media.worker.execute(()->{
      if(!valid.getAsBoolean()){deliver.accept(null);return;}
      MediaMetadataRetriever r=new MediaMetadataRetriever();
      try{
       r.setDataSource(Transfers.download(a,link,item,valid).getAbsolutePath());
       long seconds=(Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))+500)/1000;
       Bitmap frame=r.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,640,640);
       if(frame==null)frame=r.getScaledFrameAtTime(-1,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,640,640);
       deliver.accept(frame==null?null:new Poster(frame,seconds));
      }catch(Exception ignored){deliver.accept(null);}finally{try{r.release();}catch(Exception ignored){}}
     });
    });
   });
  }
 }
 static void loadWhenNear(View tile,Runnable load){
  class Visible implements View.OnAttachStateChangeListener,ViewTreeObserver.OnPreDrawListener {
   final int[] location=new int[2];
   public void onViewAttachedToWindow(View v){v.getViewTreeObserver().addOnPreDrawListener(this);}
   public void onViewDetachedFromWindow(View v){
    ViewTreeObserver tree=v.getViewTreeObserver();if(tree.isAlive())tree.removeOnPreDrawListener(this);
   }
   public boolean onPreDraw(){
    tile.getLocationInWindow(location);
    int screen=tile.getRootView().getHeight();
    if(screen>0&&location[1]+tile.getHeight()>-2*screen&&location[1]<3*screen){
     onViewDetachedFromWindow(tile);tile.removeOnAttachStateChangeListener(this);load.run();
    }
    return true;
   }
  }
  Visible listener=new Visible();tile.addOnAttachStateChangeListener(listener);
  if(tile.isAttachedToWindow())listener.onViewAttachedToWindow(tile);
 }
 static void add(Media media,LinearLayout row,JSONObject item,String label,boolean cover,JSONObject info){
  Main a=media.a;String name=item.optString("name");
  Runnable open=()->media.fetch("/media",item,name,true);
  View tile;
  if(!cover){
   TextView button=a.button(label,0,a.BLUE,open);button.setTextSize(15);a.one(button);
   a.ui.lead(button,"play",a.BLUE,15,7);a.pad(button,4,0);a.add(row,button,-2,44);tile=button;
  }else{
   if(row.getChildCount()>0&&row.getChildAt(row.getChildCount()-1) instanceof FrameLayout)a.gap(row,12);
   int width=info.optInt("width"),height=info.optInt("height");
   String version=info.optString("posterKey");
   FrameLayout stage=new FrameLayout(a){
    @Override protected void onMeasure(int w,int h){
     int available=MeasureSpec.getSize(w);
     if(available>0&&width>0&&height>0){
      float scale=Math.min(available/(float)width,a.dp(320)/(float)height);
      w=MeasureSpec.makeMeasureSpec(Math.max(1,Math.round(width*scale)),MeasureSpec.EXACTLY);
      h=MeasureSpec.makeMeasureSpec(Math.max(1,Math.round(height*scale)),MeasureSpec.EXACTLY);
     }
     super.onMeasure(w,h);
    }
   };
   android.graphics.drawable.GradientDrawable surface=new android.graphics.drawable.GradientDrawable(
    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{0xff484e5b,0xff252931});
   surface.setCornerRadius(a.dp(16));stage.setBackground(surface);stage.setClipToOutline(true);
   class Cover extends View {
    final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
    final RectF dest=new RectF();
    Bitmap frame;
    Cover(){super(a);}
    @Override protected void onDraw(Canvas canvas){
     if(frame==null)return;
     float scale=Math.min(getWidth()/(float)frame.getWidth(),getHeight()/(float)frame.getHeight());
     float dx=(getWidth()-frame.getWidth()*scale)/2,dy=(getHeight()-frame.getHeight()*scale)/2;
     dest.set(dx,dy,getWidth()-dx,getHeight()-dy);
     canvas.drawBitmap(frame,null,dest,paint);
    }
   }
   Cover picture=new Cover();stage.addView(picture,-1,-1);
   ImageView play=a.ui.glyph("play",Color.WHITE,23);play.setBackground(a.bg(0xa6000000,25));
   stage.addView(play,new FrameLayout.LayoutParams(a.dp(48),a.dp(48),Gravity.CENTER));
   TextView time=a.txt("视频",12,Color.WHITE,true);time.setBackground(a.bg(0x99000000,7));a.pad(time,7,3);
   time.setGravity(Gravity.CENTER);time.setSingleLine(true);
   FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams((int)time.getPaint().measureText("000:00")+a.dp(15),a.dp(23),Gravity.BOTTOM|Gravity.END);
   lp.setMargins(0,0,a.dp(9),a.dp(9));stage.addView(time,lp);
   stage.setContentDescription("播放视频 "+label);Ui.click(stage,v->open.run());
   a.add(row,stage,-1,185);tile=stage;
   java.util.function.Consumer<Poster> present=p->{
    picture.frame=p.bitmap;picture.invalidate();
    stage.setContentDescription("播放视频 "+label+"，封面已加载");
    if(p.seconds>0)time.setText(String.format(Locale.ROOT,"%02d:%02d",p.seconds/60,p.seconds%60));
   };
   Poster hit=version.isEmpty()||a.link==null?null:media.posters.cache.get(a.link.pin+":"+version);
   if(hit!=null)present.accept(hit);
   else loadWhenNear(stage,()->media.posters.load(media,item,version,p->{
    present.accept(p);
    if(stage.isShown()&&android.animation.ValueAnimator.areAnimatorsEnabled()){
     picture.setAlpha(0f);picture.animate().alpha(1f).setDuration(125).start();
    }
   }));
  }
  tile.setOnLongClickListener(v->{media.fetch("/media",item,name,false);return true;});
 }
}
