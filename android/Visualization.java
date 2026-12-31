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
 int inlineHeight;

 // Let the timeline intercept vertical drags even when Chromium asks to own them.
 @Override public void requestDisallowInterceptTouchEvent(boolean disallow){
  super.requestDisallowInterceptTouchEvent(false);
 }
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
  Ui.click(expand,v->fullscreen());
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
  Ui.click(status,v->load());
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
 static void sandbox(WebView web,String html,boolean inline,Runnable failed){
   WebSettings s=web.getSettings();
   s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setBlockNetworkLoads(true);
   s.setCacheMode(WebSettings.LOAD_NO_CACHE);s.setJavaScriptEnabled(true);
   String policy="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; font-src data:; base-uri 'none'; form-action 'none'; frame-src 'self' about:";
   // Only a bounded numeric height crosses the sandbox. No native JS interface.
   String frame="<!doctype html><meta charset=utf-8><style>body{margin:0;display:flow-root;overflow-wrap:anywhere}"
    +"html.inline{overflow-y:clip!important}html.inline ::-webkit-scrollbar{width:0}</style>"
    +"<script>document.documentElement.classList.add('inline');"
    +"addEventListener('message',e=>{if(e.source===parent)document.documentElement.classList.toggle('inline',e.data==='inline')});"
    +"addEventListener('DOMContentLoaded',()=>{const b=document.body;"
    +"const report=()=>parent.postMessage(Math.ceil(Math.max(b.scrollHeight,b.getBoundingClientRect().height)),'*');"
    +"new ResizeObserver(report).observe(b);addEventListener('load',report);report()});</script>"+html;
   if(!inline)frame=html;
   String measure="<script>addEventListener('message',e=>{if(e.source===frames[0]&&Number.isFinite(e.data)&&e.data>0)"
    +"document.title='height-'+Math.min(65536,Math.ceil(e.data*devicePixelRatio))});</script>";
   String doc="<!doctype html><meta name=viewport content='width=device-width, initial-scale=1'><meta http-equiv=\"Content-Security-Policy\" content=\""+policy+"\"><style>html,body,iframe{border:0;margin:0;width:100%;height:100%;display:block}body{overflow:hidden}</style>"
    +(inline?measure:"")+"<iframe sandbox='allow-scripts' srcdoc=\""+android.text.TextUtils.htmlEncode(frame)+"\"></iframe>";
   String url="https://prototype.invalid/index.html";
   web.setWebViewClient(new WebViewClient(){
    public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return true;}
    public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest r){
     if(r.isForMainFrame()&&url.equals(r.getUrl().toString()))
      return new WebResourceResponse("text/html","utf-8",new ByteArrayInputStream(doc.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
     return new WebResourceResponse("text/plain","utf-8",new ByteArrayInputStream(new byte[0]));
    }
    public boolean onRenderProcessGone(WebView w,RenderProcessGoneDetail d){
     failed.run();return true;
    }
   });
   web.loadUrl(url);
 }
 void showPage(String html){
  try{
   web=new WebView(a);
   web.setWebChromeClient(new WebChromeClient(){
    public void onReceivedTitle(WebView w,String title){
     if(w!=web||title==null||!title.matches("height-[0-9]{1,5}"))return;
     int height=Math.max(a.dp(24),Math.min(65536,Integer.parseInt(title.substring(7))));
     inlineHeight=height;
     if(dialog==null&&w.getLayoutParams().height!=height){
      ViewGroup.LayoutParams lp=w.getLayoutParams();
      lp.height=height;w.setLayoutParams(lp);
     }
    }
   });
   web.setVerticalScrollBarEnabled(false);
   web.setOverScrollMode(OVER_SCROLL_NEVER);
   attachInline();
   WebView current=web;
   sandbox(web,html,true,()->{if(web==current){if(dialog!=null)dialog.dismiss();failed();}});
   status.setText("交互原型");expand.setVisibility(VISIBLE);
  }catch(RuntimeException e){failed();}
 }
 void attachInline(){
  addView(web,-1,inlineHeight>0?inlineHeight:a.dp(265));
 }
 void mode(String mode){
  web.evaluateJavascript("frames[0]?.postMessage('"+mode+"','*')",null);
 }
 void fullscreen(){
  if(web==null||dialog!=null)return;
  Dialog d=new Dialog(a,android.R.style.Theme_Material_Light_NoActionBar);
  LinearLayout box=a.box(true);box.setBackgroundColor(Main.WHITE);
  box.setOnApplyWindowInsetsListener((v,i)->{
   v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
  });
  TextView close=a.txt("收起全屏",16,a.GREEN,true);close.setGravity(Gravity.CENTER);
  Ui.click(close,v->d.dismiss());a.add(box,close,-1,48);
  removeView(web);a.fill(box,web);dialog=d;d.setContentView(box);
  d.setOnDismissListener(x->{
   dialog=null;
   if(web!=null&&web.getParent()==box){box.removeView(web);attachInline();mode("inline");}
  });
  d.show();mode("fullscreen");
 }
}
