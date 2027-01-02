package lan.codex.mobile;

import android.app.Dialog;
import android.graphics.*;
import android.os.Build;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.Locale;
import static lan.codex.mobile.Main.*;

final class ClipPlayer extends Dialog {
 final Main a;
 final Media media;
 final File file;
 final Uri draft;
 final VideoView video;
 final SurfaceView surface;
 RangeVideo ranges;
 android.media.MediaPlayer remote;
 android.media.MediaPlayer player;
 final FrameLayout root,stage,overlay;
 final LinearLayout bar,deck;
 final ImageView toggle,full;
 final TextView elapsed,total,preview;
 final SeekBar seek;
 boolean shown=true,ready,dragging,finished,immersive,playing;
 final Runnable fade=()->showControls(false);
 final Runnable tick=new Runnable(){
  public void run(){
   if(!isShowing()||!shown||!ready||dragging)return;
   if(!finished)position(player.getCurrentPosition());
   if(playing)a.h.postDelayed(this,100);
  }
 };
 final org.json.JSONObject source;
 final java.util.List<org.json.JSONObject> album;
 ClipPlayer(Media media,Composer.Part part){this(media,null,part.name,null,null,part.uri);}
 ClipPlayer(Media media,File file,String name,org.json.JSONObject source,java.util.List<org.json.JSONObject> items){
  this(media,file,name,source,items,null);
 }
 private ClipPlayer(Media media,File file,String name,org.json.JSONObject source,java.util.List<org.json.JSONObject> items,Uri draft){
  super(media.a,dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  this.draft=draft;this.source=source;album=source!=null&&source.optBoolean("album")?items:null;
  this.media=media;this.file=file;a=media.a;
  if(!a.ws.get("lock").isEmpty())getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  root=new FrameLayout(a);root.setBackgroundColor(dark?0xff191a1e:0xfff8f9fb);
  stage=new FrameLayout(a);root.addView(stage,-1,-1);
  video=new VideoView(a);stage.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
  surface=file==null&&draft==null?new SurfaceView(a):null;
  if(surface!=null){
   video.setVisibility(View.GONE);
   stage.addView(surface,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
   stage.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->fitStream());
  }
  overlay=new FrameLayout(a);root.addView(overlay,-1,-1);
  preview=clock(Color.WHITE);preview.setTextSize(17);a.pad(preview,18,11);
  preview.setBackground(a.bg(0xd91c1c20,24));preview.setVisibility(View.GONE);
  overlay.addView(preview,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
  overlay.setContentDescription("单击显示或隐藏控件，双击播放或暂停，左右滑动调整进度");
  Ui.click(overlay,v->showControls(!shown));
  overlay.setOnTouchListener(new Scrub());
  overlay.setOnApplyWindowInsetsListener((v,i)->{
   v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
  });
  bar=a.box(false);a.pad(bar,4,0);bar.setBackground(a.bg(dark?0xf02a2b30:0xf7ffffff,26));
  bar.setElevation(a.dp(3));overlay.addView(bar,place(Gravity.TOP,52));
  bar.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->fitVideo());
  a.add(bar,a.ui.action("back","返回",21,INK,this::dismiss),44,46);
  TextView title=a.txt(name,15,INK,true);a.one(title);title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);a.fill(bar,title);
  if(album!=null){
   title.setText((album.indexOf(source)+1)+" / "+album.size());
   overlay.setContentDescription("单击显示或隐藏控件，双击播放或暂停，左右滑动切换媒体，拖动进度条快进快退");
   a.add(bar,a.ui.action("chat","定位原消息",20,INK,()->Album.locate(a,source)),44,46);
  }
  if(file!=null&&file.length()<=16777216)a.add(bar,a.ui.action("share","分享",19,INK,()->{
   pause();media.worker.execute(()->{
    try{byte[] bytes=Transfers.read(file);a.h.post(()->{if(isShowing()&&a.resumed)media.share(name,bytes);});}
    catch(Exception failure){a.h.post(()->a.toast("请重新打开视频后分享"));}
   });
  }),44,46);
  if(draft==null)a.add(bar,a.ui.action("save","保存",21,INK,()->{pause();if(file==null){media.fetch("/media",source,name,false);return;}media.pendingFile=file;media.save(name,null);}),44,46);

  bar.setClickable(true);
  deck=a.box(false);deck.setClickable(true);deck.setPadding(a.dp(9),0,a.dp(4),0);
  deck.setBackground(a.bg(0xeb24252a,31));deck.setElevation(a.dp(5));overlay.addView(deck,place(Gravity.BOTTOM,60));
  toggle=a.ui.action("play","播放",20,0xff1a1b1f,this::toggle);toggle.setBackground(a.ui.touch(Color.WHITE,24));
  a.add(deck,toggle,42,42);a.space(deck,11);
  elapsed=clock(Color.WHITE);total=clock(0xffc7c8ce);deck.addView(elapsed);
  seek=new SeekBar(a){
   final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
   @Override protected void onDraw(Canvas c){
    float left=getPaddingLeft(),right=getWidth()-getPaddingRight(),y=getHeight()/2f;
    float x=left+(right-left)*getProgress()/Math.max(1,getMax());
    p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(a.dp(dragging?6:4));
    p.setColor(0x55ffffff);c.drawLine(left,y,right,y,p);p.setColor(Color.WHITE);
    c.drawLine(left,y,x,y,p);c.drawCircle(x,y,a.dp(dragging?9:6),p);
   }
  };
  seek.setContentDescription("播放进度");seek.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
  seek.setThumb(null);seek.setBackground(null);a.pad(seek,13,0);seek.setEnabled(false);
  deck.addView(seek,new LinearLayout.LayoutParams(0,a.dp(48),1));deck.addView(total);
  full=a.ui.action("fullscreen","全屏",20,Color.WHITE,()->fullscreen(!immersive));a.add(deck,full,44,48);
  seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onStartTrackingTouch(SeekBar s){dragging=true;a.h.removeCallbacks(fade);s.invalidate();}
   public void onProgressChanged(SeekBar s,int ms,boolean user){
    if(user){elapsed.setText(time(ms));if(!dragging)jump(ms);}
   }
   public void onStopTrackingTouch(SeekBar s){dragging=false;jump(s.getProgress());s.invalidate();}
  });
  android.media.MediaPlayer.OnPreparedListener prepared=p->{
   player=p;ready=true;fitStream();(surface==null?video:surface).setContentDescription("视频已就绪");
   seek.setMax(Math.max(1,p.getDuration()));seek.setEnabled(true);total.setText(time(p.getDuration()));
   if(a.resumed&&isShowing())start();else state(false);
  };
  android.media.MediaPlayer.OnCompletionListener done=p->{finished=true;position(seek.getMax());state(false);};
  android.media.MediaPlayer.OnErrorListener failed=(p,what,extra)->{
   ready=false;seek.setEnabled(false);state(false);a.toast(draft!=null?"无法预览此视频":"无法播放，请保存后打开");return true;
  };
  if(surface==null){
   video.setOnPreparedListener(prepared);video.setOnCompletionListener(done);video.setOnErrorListener(failed);
  }else{
   ranges=new RangeVideo(a.link,source);
   remote=new android.media.MediaPlayer();
   remote.setOnPreparedListener(prepared);remote.setOnCompletionListener(done);remote.setOnErrorListener(failed);
   surface.getHolder().addCallback(new SurfaceHolder.Callback(){
    boolean started;
    public void surfaceCreated(SurfaceHolder h){
     if(remote==null)return;
     remote.setDisplay(h);
     if(!started)try{started=true;remote.setDataSource(ranges);remote.prepareAsync();}
     catch(Exception e){failed.onError(remote,0,0);}
    }
    public void surfaceChanged(SurfaceHolder h,int format,int w,int height){}
    public void surfaceDestroyed(SurfaceHolder h){if(remote!=null){pause();remote.setDisplay(null);}}
   });
  }
  setOnDismissListener(d->{
   ready=false;
   if(remote!=null){
    ranges.close();
    android.media.MediaPlayer old=remote;remote=null;
    old.setOnPreparedListener(null);old.setOnCompletionListener(null);old.setOnErrorListener(null);
    new Thread(old::release,"video-release").start();
   }
   a.h.removeCallbacks(fade);a.h.removeCallbacks(tick);video.stopPlayback();
   if(media.previewDialog==this)media.previewDialog=null;
  });
  setContentView(root);Drawer.edgeToEdge(getWindow());
 }
 FrameLayout.LayoutParams place(int edge,int height){
  int w=Math.min(a.dp(530),a.frame.getWidth()-a.dp(28)-a.frame.getPaddingLeft()-a.frame.getPaddingRight());
  FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(w,a.dp(height),Gravity.CENTER_HORIZONTAL|edge);
  lp.topMargin=a.dp(10);lp.bottomMargin=a.dp(18);return lp;
 }
 TextView clock(int tint){
  TextView v=a.txt("00:00",12,tint,true);v.setFontFeatureSettings("tnum");v.setSingleLine(true);return v;
 }
 static String time(int ms){
  int s=Math.max(0,ms/1000);return String.format(Locale.ROOT,"%02d:%02d",s/60,s%60);
 }
 void open(){
  media.close();media.previewDialog=this;show();getWindow().setLayout(-1,-1);
  if(draft!=null)video.setVideoURI(draft);
  else if(file!=null)video.setVideoPath(file.getAbsolutePath());
 }
 void fitStream(){
  if(remote==null||!ready)return;
  int w=remote.getVideoWidth(),h=remote.getVideoHeight(),height=stage.getHeight()-stage.getPaddingTop()-stage.getPaddingBottom();
  if(w<=0||h<=0||height<=0||stage.getWidth()<=0)return;
  double scale=Math.min((double)stage.getWidth()/w,(double)height/h);
  int width=(int)(scale*w);height=(int)(scale*h);
  if(surface.getLayoutParams().width!=width||surface.getLayoutParams().height!=height)
   surface.setLayoutParams(new FrameLayout.LayoutParams(width,height,Gravity.CENTER));
 }
 void position(int ms){
  seek.setProgress(ms);
  String label=time(ms);if(!label.contentEquals(elapsed.getText()))elapsed.setText(label);
 }
 final class Scrub implements View.OnTouchListener {
  final int slop=ViewConfiguration.get(a).getScaledTouchSlop();
  final GestureDetector taps=new GestureDetector(a,new GestureDetector.SimpleOnGestureListener(){
   public boolean onDown(MotionEvent e){
    // Keep auto-hide from reversing a pending single tap during double-tap detection.
    if(shown&&playing)showControls(true);
    return true;
   }
   public boolean onSingleTapConfirmed(MotionEvent e){
    return isShowing()&&a.resumed&&!dragging&&overlay.performClick();
   }
   public boolean onDoubleTapEvent(MotionEvent e){
    if(e.getActionMasked()==MotionEvent.ACTION_UP&&!ignore&&!horizontal
       &&Math.hypot(e.getX()-x,e.getY()-y)<slop&&isShowing()&&a.resumed)toggle();
    return true;
   }
  });
  float x,y;
  int origin,target;
  boolean horizontal,ignore,resume;
  public boolean onTouch(View view,MotionEvent event){
   int action=event.getActionMasked();
   if(action==MotionEvent.ACTION_DOWN){x=event.getX();y=event.getY();horizontal=false;ignore=!ready||dragging;}
   taps.onTouchEvent(event);
   if(action==MotionEvent.ACTION_DOWN)return true;
   if(album!=null){
    if(event.getPointerCount()>1)ignore=true;
    if(action==MotionEvent.ACTION_UP&&!ignore){
     float dx=event.getX()-x,dy=event.getY()-y;
     if(Math.abs(dx)>a.dp(48)&&Math.abs(dx)>Math.abs(dy)){
      int next=album.indexOf(source)+(dx<0?1:-1);
      if(next>=0&&next<album.size()){
       org.json.JSONObject item=album.get(next);
       dismiss();media.fetch("/media",item,item.optString("name"),true,album);
      }
     }
    }
    return true;
   }
   if(event.getPointerCount()>1||!ready)ignore=true;
   if(action==MotionEvent.ACTION_MOVE&&!ignore){
    float dx=event.getX()-x,dy=event.getY()-y;
    if(!horizontal){
     if(Math.max(Math.abs(dx),Math.abs(dy))<=slop)return true;
     if(Math.abs(dx)<=Math.abs(dy)){ignore=true;return true;}
     horizontal=dragging=true;resume=playing;
     origin=finished?seek.getMax():player.getCurrentPosition();
     pause();preview.setVisibility(View.VISIBLE);
    }
    int range=Math.min(120000,seek.getMax());
    target=(int)Math.max(0,Math.min(seek.getMax(),origin+dx/view.getWidth()*range));
    position(target);
    String label=(target>=origin?"快进  ":"快退  ")+time(target)+" / "+total.getText();
    if(!label.contentEquals(preview.getText()))preview.setText(label);
   }
   if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
    boolean commit=!ignore&&action==MotionEvent.ACTION_UP;
    if(horizontal){
     horizontal=dragging=false;preview.setVisibility(View.GONE);
     if(commit)jump(target);else position(origin);
     if(resume&&ready&&a.resumed&&isShowing())start();
    }
   }
   return true;
  }
 }
 void jump(int ms){
  if(!ready)return;
  finished=false;player.seekTo(ms,android.media.MediaPlayer.SEEK_CLOSEST);position(ms);state(playing);
 }
 void start(){
  if(finished){player.seekTo(0);finished=false;}
  if(remote!=null)remote.start();else video.start();state(true);
 }
 void toggle(){if(ready){if(playing)pause();else start();}}
 void pause(){if(ready&&playing){if(remote!=null)remote.pause();else video.pause();state(false);}}
 void state(boolean run){
  playing=run;
  toggle.setContentDescription(finished?"重新播放":run?"暂停":"播放");
  toggle.setImageDrawable(a.ui.icon(finished?"refresh":run?"pause":"play",0xff1a1b1f,20));
  showControls(shown);
 }
 // Equal vertical insets keep the video centered even when the title needs space.
 void fitVideo(){
  int inset=immersive&&bar.getVisibility()==View.INVISIBLE?0:bar.getBottom()+a.dp(4);
  stage.setPadding(0,inset,0,inset);fitStream();
 }
 void showControls(boolean visible){
  a.h.removeCallbacks(fade);a.h.removeCallbacks(tick);
  if(shown!=visible){
   shown=visible;
   if(visible&&ready&&!playing&&!finished&&!dragging)position(player.getCurrentPosition());
   for(View v:new View[]{bar,deck}){
    v.animate().cancel();v.setVisibility(View.VISIBLE);
    v.animate().alpha(visible?1:0).translationY(visible?0:(v==deck?1:-1)*a.dp(9)).setDuration(180)
     .withEndAction(()->{if(!shown){v.setVisibility(View.INVISIBLE);if(v==bar)fitVideo();}});
   }
  }
  fitVideo();
  if(visible&&playing&&!dragging){
   a.h.post(tick);
   if(!a.getSystemService(android.view.accessibility.AccessibilityManager.class).isTouchExplorationEnabled())a.h.postDelayed(fade,3000);
  }
 }
 @SuppressWarnings("deprecation") void fullscreen(boolean on){
  immersive=on;Window w=getWindow();
  if(Build.VERSION.SDK_INT>=30){
   WindowInsetsController c=w.getInsetsController();
   c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
   if(on)c.hide(WindowInsets.Type.systemBars());else c.show(WindowInsets.Type.systemBars());
  }else{
   int mask=View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
   View decor=w.getDecorView();int flags=decor.getSystemUiVisibility();decor.setSystemUiVisibility(on?flags|mask:flags&~mask);
  }
  full.setImageDrawable(a.ui.icon(on?"restore":"fullscreen",Color.WHITE,20));
  full.setContentDescription(on?"退出全屏":"全屏");showControls(!on);
 }
 @Override public void onBackPressed(){if(immersive)fullscreen(false);else dismiss();}
}
