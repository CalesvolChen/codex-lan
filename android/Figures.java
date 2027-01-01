package lan.codex.mobile;

import android.graphics.*;
import android.webkit.*;
import android.util.*;import android.util.Base64;
import android.view.*;
import android.widget.*;
import android.app.*;
import android.text.*;
import android.text.style.*;
import java.util.*;
import java.io.*;
import org.json.*;

final class Figures {
 static final String BASE="https://codexlan.invalid/";
 final Main a;
 WebView web;
 boolean ready,dead,busy;
 int attempts;
 interface Callback{void show(Result r);}
 static final class Result{
  Bitmap bitmap; double w,h,depth;
  Result(JSONObject obj)throws Exception{
   byte[] data=Base64.decode(obj.getString("data"),Base64.DEFAULT);
   bitmap=BitmapFactory.decodeByteArray(data,0,data.length);
   w=obj.getDouble("w");h=obj.getDouble("h");depth=obj.getDouble("depth");
   if(bitmap==null||w<=0||h<=0)throw new IOException();
  }
 }
 static class Job{
  String key,kind,text;
  ArrayList<Callback> callbacks=new ArrayList<>();
 }
 final LruCache<String,Result> cache=new LruCache<String,Result>(18*1024*1024){
  protected int sizeOf(String k,Result r){return r.bitmap.getByteCount();}
 };
 final ArrayDeque<Job> jobs=new ArrayDeque<>();
 Figures(Main a){this.a=a;}
 void init(){
  web=new WebView(a);
  WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setAllowFileAccess(false);
  s.setAllowContentAccess(false);s.setBlockNetworkLoads(true);s.setDomStorageEnabled(false);
  s.setJavaScriptCanOpenWindowsAutomatically(false);s.setCacheMode(WebSettings.LOAD_NO_CACHE);
  web.setWebViewClient(new WebViewClient(){
   public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return true;}
   public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest r){
    String u=r.getUrl().toString();
    if(u.startsWith(BASE)){
     String file=u.substring(BASE.length());
     if(Arrays.asList("index.html","render.js","mathjax.js","mermaid.js").contains(file)){
      try{return new WebResourceResponse(file.endsWith(".js")?"application/javascript":"text/html","utf-8",a.getAssets().open(file));}catch(Exception ignored){}
     }
    }
    return new WebResourceResponse("text/plain","utf-8",new ByteArrayInputStream(new byte[0]));
   }
   public void onPageFinished(WebView w,String url){if(w==web&&BASE.concat("index.html").equals(url)){ready=true;next();}}
   public boolean onRenderProcessGone(WebView w,RenderProcessGoneDetail d){if(w==web)shutdown();return true;}
  });
  web.loadUrl(BASE+"index.html");
 }
 void shutdown(){
  dead=true;ready=false;
  if(web!=null){web.destroy();web=null;}
  while(!jobs.isEmpty())for(Callback cb:jobs.remove().callbacks)cb.show(null);
  cache.evictAll();
 }
 void request(String kind,String text,Callback cb){
  String key=kind+":"+text;
  if(dead||text.length()>(kind.equals("diagram")?16000:6000)||text.trim().isEmpty()){cb.show(null);return;}
  Result old=cache.get(key);if(old!=null){cb.show(old);return;}
  for(Job j:jobs)if(j.key.equals(key)){j.callbacks.add(cb);return;}
  if(jobs.size()>=80){cb.show(null);return;}
  Job j=new Job();j.kind=kind;j.key=key;j.text=text;j.callbacks.add(cb);jobs.add(j);
  try{if(web==null)init();next();}catch(RuntimeException e){shutdown();}
 }
 void next(){
  if(!ready||busy||jobs.isEmpty()||dead)return;
  busy=true;attempts=0;Job j=jobs.peek();
  String payload=Base64.encodeToString(j.text.getBytes(java.nio.charset.StandardCharsets.UTF_8),Base64.NO_WRAP);
  web.evaluateJavascript("void render('"+j.kind+"',new TextDecoder().decode(Uint8Array.from(atob('"+payload+"'),c=>c.charCodeAt(0))))",null);
  a.h.postDelayed(this::poll,45);
 }
 void poll(){
  if(dead||!busy)return;
  web.evaluateJavascript("take()",value->{
   if(dead)return;
   if("null".equals(value)&&++attempts<150){a.h.postDelayed(this::poll,55);return;}
   Result r=null;Job j=jobs.remove();
   try{r=new Result(new JSONObject(value));cache.put(j.key,r);}catch(Exception ignored){}
   busy=false;for(Callback cb:j.callbacks)cb.show(r);next();
  });
 }
 void block(LinearLayout l,String text,boolean diagram){
  LinearLayout card=a.box(true);card.setBackground(a.bg(diagram?0xfff6f7f8:0xfff9faf9,16));a.pad(card,10,6);
  LinearLayout tools=a.box(false);TextView title=a.txt(diagram?"Mermaid":"公式",13,a.GREY,true);a.pad(title,5,0);a.fill(tools,title);
  TextView toggle=a.button("源码",0,a.GREY,()->{}),copy=a.button("复制",0,a.GREY,()->a.copyText(text)),zoom=a.button("放大",0,a.GREEN,()->{});
  for(TextView v:new TextView[]{toggle,copy,zoom}){v.setTextSize(13);a.add(tools,v,54,40);}
  a.add(card,tools,-1,40);
  TextView raw=a.txt(text,14,a.INK,false);raw.setTypeface(Typeface.MONOSPACE);raw.setTextIsSelectable(true);a.pad(raw,6,9);raw.setVisibility(View.GONE);
  TextView loading=a.txt("正在排版…",14,a.GREY,false);a.pad(loading,6,10);card.addView(loading);
  HorizontalScrollView viewport=new HorizontalScrollView(a);viewport.setFillViewport(true);
  ImageView art=new ImageView(a);art.setAdjustViewBounds(true);art.setScaleType(ImageView.ScaleType.FIT_CENTER);art.setContentDescription(diagram?"Mermaid 图表":"数学公式 "+text);
  LinearLayout inner=a.box(true);inner.setGravity(Gravity.CENTER);inner.addView(art);viewport.addView(inner);a.add(card,viewport,-1,-2);a.add(card,raw,-1,-2);a.gap(card,8);
  a.add(l,card,-1,-2);
  toggle.setEnabled(false);zoom.setEnabled(false);
  request(diagram?"diagram":"block",text,r->{
   loading.setVisibility(View.GONE);
   if(r==null){raw.setVisibility(View.VISIBLE);title.setText("无法渲染");toggle.setVisibility(View.GONE);zoom.setVisibility(View.GONE);return;}
   art.setBackgroundColor(Color.WHITE);art.setImageBitmap(r.bitmap);
   Runnable size=()->{
    int available=viewport.getWidth();if(available<=0)return;
    double factor=a.getResources().getDisplayMetrics().scaledDensity*(diagram?0.98:1.04);
    if(diagram)factor=Math.min(factor,Math.min(available/r.w,a.dp(355)/r.h));
    int width=Math.max(1,(int)Math.ceil(r.w*factor)),height=Math.max(1,(int)Math.ceil(r.h*factor));
    art.setMaxWidth(width);art.setMaxHeight(height);ViewGroup.LayoutParams lp=art.getLayoutParams();
    if(lp.width!=width||lp.height!=height){lp.width=width;lp.height=height;art.setLayoutParams(lp);}
   };
   viewport.addOnLayoutChangeListener((v,x,y,z,b,ox,oy,oz,ob)->{if(z-x!=oz-ox)size.run();});viewport.post(size);
   zoom.setEnabled(true);toggle.setEnabled(true);Ui.click(zoom,v->expand(r,text,diagram));Ui.click(art,v->expand(r,text,diagram));
   Ui.click(toggle,v->{boolean source=raw.getVisibility()!=View.VISIBLE;raw.setVisibility(source?View.VISIBLE:View.GONE);viewport.setVisibility(source?View.GONE:View.VISIBLE);toggle.setText(source?"预览":"源码");});
  });
 }
 void expand(Result r,String text,boolean diagram){
  Dialog d=new Dialog(a,a.dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  LinearLayout box=a.box(true);box.setBackgroundColor(a.WHITE);a.pad(box,12,16);
  LinearLayout header=a.box(false);a.fill(header,a.txt(diagram?"Mermaid 图表":"数学公式",17,a.INK,true));
  a.add(header,a.ui.action("copy","复制",20,a.INK,()->a.copyText(text)),44,44);a.space(header,8);
  a.add(header,a.button("完成",a.INK,a.WHITE,d::dismiss),66,42);a.add(box,header,-1,48);
  Zoom view=new Zoom(a,r.bitmap);view.setBackgroundColor(Color.WHITE);a.fill(box,view);
  TextView tip=a.txt("双指缩放 · 拖动查看 · 双击切换大小",13,a.GREY,false);tip.setGravity(Gravity.CENTER);a.add(box,tip,-1,38);
  d.setContentView(box);d.show();
 }
 static final class Zoom extends View{
  java.util.function.IntConsumer flip;
  Runnable dismiss,tap;
  java.util.function.Consumer<Float> fade;
  android.animation.ValueAnimator motion;
  boolean eligible,pulling,closing,multi,horizontal;
  float startX,startY,pull;
  final int slop;
  final Bitmap bitmap;float scale=1,base,x,y;
  final ScaleGestureDetector pinch;final GestureDetector drag;
  final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
  Zoom(Main a,Bitmap b){
   super(a);bitmap=b;slop=ViewConfiguration.get(a).getScaledTouchSlop();
   pinch=new ScaleGestureDetector(a,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
    float fx,fy;
    public boolean onScaleBegin(ScaleGestureDetector d){fx=d.getFocusX();fy=d.getFocusY();return true;}
    public boolean onScale(ScaleGestureDetector d){
     float px=d.getFocusX(),py=d.getFocusY();
     x+=px-fx;y+=py-fy;fx=px;fy=py;
     change(scale*d.getScaleFactor(),px,py);return true;
    }
   });
   pinch.setQuickScaleEnabled(false);
   drag=new GestureDetector(a,new GestureDetector.SimpleOnGestureListener(){
    public boolean onDown(MotionEvent e){return true;}
    public boolean onFling(MotionEvent e,MotionEvent f,float vx,float vy){if(!horizontal||pulling||multi||flip==null||scale>1f||e==null||Math.abs(vx)<600||Math.abs(vx)<Math.abs(vy)*2||Math.abs(e.getX()-f.getX())<a.dp(55))return false;flip.accept(vx<0?1:-1);return true;}
    public boolean onSingleTapConfirmed(MotionEvent e){if(tap==null)return false;Ui.tap(Zoom.this);tap.run();return true;}
    public boolean onDoubleTap(MotionEvent e){eligible=false;animateZoom(e.getX(),e.getY());return true;}
    public boolean onScroll(MotionEvent a,MotionEvent b,float dx,float dy){if(!pulling&&!multi&&!pinch.isInProgress()&&motion==null){x-=dx;y-=dy;bound();}return true;}
   });
  }
  void stopMotion(){
   if(motion!=null){motion.removeAllListeners();motion.cancel();motion=null;}
  }
  void tween(float start,float end,int ms,java.util.function.Consumer<Float> update,Runnable finish){
   stopMotion();
   motion=android.animation.ValueAnimator.ofFloat(start,end);motion.setDuration(ms);
   motion.setInterpolator(new android.view.animation.PathInterpolator(.22f,.75f,.2f,1f));
   motion.addUpdateListener(v->update.accept((float)v.getAnimatedValue()));
   motion.addListener(new android.animation.AnimatorListenerAdapter(){
    public void onAnimationEnd(android.animation.Animator anim){motion=null;if(finish!=null)finish.run();}
   });
   motion.start();
  }
  boolean busy(){return scale!=1||pull!=0||motion!=null||multi&&pinch.isInProgress();}
  void animateZoom(float px,float py){
   float from=scale,to=scale>1?1:2.6f;
   float anchorX=(px-x)/from,anchorY=(py-y)/from;
   tween(0,1,285,t->{
    scale=(float)(from*Math.pow(to/from,t));
    x=px-anchorX*scale;y=py-anchorY*scale;bound();
   },null);
  }
  void offset(float distance){
   pull=distance;
   float f=Math.min(1,distance/Math.max(1,getHeight()*.45f));
   setTranslationY(distance);setScaleX(1-.23f*f);setScaleY(1-.23f*f);
   if(fade!=null)fade.accept(1-f);
  }
  void change(float value,float px,float py){
   float next=Math.min(10,Math.max(1,value));x=px-(px-x)*next/scale;y=py-(py-y)*next/scale;scale=next;bound();
  }
  void bound(){
   float dx=getWidth()-bitmap.getWidth()*base*scale,dy=getHeight()-bitmap.getHeight()*base*scale;
   x=dx>0?dx/2:Math.min(0,Math.max(x,dx));y=dy>0?dy/2:Math.min(0,Math.max(y,dy));invalidate();
  }
  final int[] windowPosition=new int[2];
  protected void onSizeChanged(int w,int h,int ow,int oh){
   int previousTop=windowPosition[1];
   getLocationInWindow(windowPosition);
   float old=base;
   base=Math.min((float)w/bitmap.getWidth(),(float)h/bitmap.getHeight());
   if(ow==w&&scale>1&&base>0){
    // Keep the detail under the user's finger at the same screen position.
    scale=Math.max(1,scale*old/base);y+=previousTop-windowPosition[1];
   }else scale=1;
   bound();
  }
  protected void onDetachedFromWindow(){stopMotion();super.onDetachedFromWindow();}
  public boolean onTouchEvent(MotionEvent e){
   if(closing||!isEnabled())return true;
   int action=e.getActionMasked();
   if(action==MotionEvent.ACTION_DOWN){
    stopMotion();multi=horizontal=pulling=false;eligible=scale==1;
    startX=e.getX();startY=e.getRawY()-pull;
   }else if(action==MotionEvent.ACTION_POINTER_DOWN){
    stopMotion();multi=true;eligible=pulling=false;if(pull>0)offset(0);
   }
   if(action==MotionEvent.ACTION_MOVE&&eligible&&(dismiss!=null||flip!=null)&&!multi){
    float dy=e.getRawY()-startY,dx=Math.abs(e.getX()-startX);
    if(!pulling&&Math.max(dx,Math.abs(dy))>slop){
     pulling=dismiss!=null&&dy>dx*1.25f;horizontal=dx>Math.abs(dy);if(!pulling)eligible=false;
    }
    if(pulling)offset(Math.max(0,dy-slop));
   }
   pinch.onTouchEvent(e);drag.onTouchEvent(e);
   if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
    if(pull>0){
     closing=action==MotionEvent.ACTION_UP&&pulling&&scale==1&&!multi&&pull>Math.min(getHeight()*.16f,110*getResources().getDisplayMetrics().density);
     if(closing)dismiss.run();else tween(pull,0,190,this::offset,null);
    }
    pulling=false;
   }
   return true;
  }
  protected void onDraw(Canvas c){c.save();c.translate(x,y);c.scale(scale*base,scale*base);c.drawBitmap(bitmap,0,0,paint);c.restore();}
 }
}

