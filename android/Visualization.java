package lan.codex.mobile;

import android.app.Dialog;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;

final class Visualization extends LinearLayout {
 final Main a;
 final Link link;
 final JSONObject request;
 final TextView status,expand;
 WebView web;
 Dialog dialog;
 int generation;

 static void add(Main a,LinearLayout row,JSONObject msg,String marker){
  row.addView(new Visualization(a,msg,marker),-1,-2);
 }
 Visualization(Main a,JSONObject msg,String marker){
  super(a);this.a=a;link=a.link;
  request=Workspace.obj("id",a.thread,"pos",msg.optLong("pos",-1),"visualization",marker);
  setOrientation(VERTICAL);
  LinearLayout bar=a.box(false);addView(bar,-1,a.dp(46));
  status=a.txt("正在加载交互原型…",14,a.GREY,true);a.fill(bar,status);
  expand=a.txt("全屏",15,a.GREEN,true);expand.setGravity(Gravity.CENTER);
  expand.setVisibility(GONE);a.add(bar,expand,64,46);
  expand.setOnClickListener(v->fullscreen());
 }
 protected void onAttachedToWindow(){
  super.onAttachedToWindow();
  if(web==null)load();
 }
 protected void onDetachedFromWindow(){
  generation++;
  if(dialog!=null)dialog.dismiss();
  release();
  super.onDetachedFromWindow();
 }
 void release(){
  expand.setVisibility(GONE);
  if(web!=null){
   if(web.getParent() instanceof ViewGroup)((ViewGroup)web.getParent()).removeView(web);
   web.destroy();web=null;
  }
 }
 void failed(){
  release();status.setText("原型暂不可用 · 点此重试");
  status.setOnClickListener(v->load());
 }
 void load(){
  int token=++generation;
  status.setOnClickListener(null);status.setText("正在加载交互原型…");
  a.reads.execute(()->{
   try{
    String html=link.post("/media",request).getString("html");
    a.h.post(()->{if(generation==token&&link==a.link)showPage(html);});
   }catch(Exception e){a.h.post(()->{if(generation==token)failed();});}
  });
 }
 void showPage(String html){
  try{
   web=new WebView(a);
   WebSettings s=web.getSettings();
   s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setBlockNetworkLoads(true);
   s.setCacheMode(WebSettings.LOAD_NO_CACHE);s.setJavaScriptEnabled(true);
   String policy="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; font-src data:; base-uri 'none'; form-action 'none'; frame-src 'self' about:";
   String doc="<!doctype html><meta name=viewport content='width=device-width, initial-scale=1'><meta http-equiv=\"Content-Security-Policy\" content=\""+policy+"\"><style>html,body,iframe{border:0;margin:0;width:100%;height:100%;display:block}body{overflow:hidden}</style>"
    +"<iframe sandbox='allow-scripts' srcdoc=\"<!doctype html><meta charset=utf-8><style>body{margin:0;overflow-wrap:anywhere}</style>"+android.text.TextUtils.htmlEncode(html)+"\"></iframe>";
   String url="https://prototype.invalid/index.html";
   web.setWebViewClient(new WebViewClient(){
    public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return true;}
    public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest r){
     if(r.isForMainFrame()&&url.equals(r.getUrl().toString()))
      return new WebResourceResponse("text/html","utf-8",new ByteArrayInputStream(doc.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
     return new WebResourceResponse("text/plain","utf-8",new ByteArrayInputStream(new byte[0]));
    }
    public boolean onRenderProcessGone(WebView w,RenderProcessGoneDetail d){
     if(w==web){if(dialog!=null)dialog.dismiss();failed();}return true;
    }
   });
   web.setOnTouchListener((v,e)->{
    if(e.getActionMasked()==MotionEvent.ACTION_DOWN)v.getParent().requestDisallowInterceptTouchEvent(true);
    return false;
   });
   attachInline();
   web.loadUrl(url);
   status.setText("交互原型");expand.setVisibility(VISIBLE);
  }catch(RuntimeException e){failed();}
 }
 void attachInline(){
  int height=Math.max(a.dp(265),Math.min(a.dp(620),a.getResources().getDisplayMetrics().heightPixels*2/3));
  addView(web,-1,height);
 }
 void fullscreen(){
  if(web==null||dialog!=null)return;
  Dialog d=new Dialog(a,android.R.style.Theme_Material_Light_NoActionBar);
  LinearLayout box=a.box(true);box.setBackgroundColor(Main.WHITE);
  box.setOnApplyWindowInsetsListener((v,i)->{
   v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
  });
  TextView close=a.txt("收起全屏",16,a.GREEN,true);close.setGravity(Gravity.CENTER);
  close.setOnClickListener(v->d.dismiss());a.add(box,close,-1,48);
  removeView(web);a.fill(box,web);dialog=d;d.setContentView(box);
  d.setOnDismissListener(x->{
   dialog=null;
   if(web!=null&&web.getParent()==box){box.removeView(web);attachInline();}
  });
  d.show();
 }
}
