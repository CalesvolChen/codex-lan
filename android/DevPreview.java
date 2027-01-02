package lan.codex.mobile;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.*;
import android.text.style.ClickableSpan;
import android.util.Base64;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import org.json.JSONObject;
import static lan.codex.mobile.Workspace.obj;

public final class DevPreview extends Activity {
 static final Pattern LOOP=Pattern.compile("(?i)\\bhttp://(?:localhost|127\\.0\\.0\\.1|\\[::1\\]):\\d{4,5}(?:/[^\\s<>\"()，。]*)?");
 static boolean local(Uri u){
  return "http".equalsIgnoreCase(u.getScheme())&&u.getUserInfo()==null&&u.getPort()>=1024&&u.getPort()<=65535
   &&Arrays.asList("localhost","127.0.0.1","[::1]","::1").contains(String.valueOf(u.getHost()).toLowerCase(Locale.ROOT));
 }
 static void links(Main a,SpannableStringBuilder s,int start){
  Matcher m=LOOP.matcher(s.toString()).region(start,s.length());
  while(m.find()){
   Uri uri=Uri.parse(m.group());if(!local(uri))continue;
   s.setSpan(new ClickableSpan(){
    public void onClick(View v){Ui.tap(v);open(a,a.thread,null,uri);}
   },m.start(),m.end(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
  }
 }
 static void open(Main a,String id,String file,Uri url){
  if(a.ws.locked||a.link==null)return;
  String route=file!=null?"/"+Uri.encode(file.substring(file.lastIndexOf('/')+1)):url.getEncodedPath();
  if(route==null||route.isEmpty())route="/";
  if(url!=null&&url.getEncodedQuery()!=null)route+="?"+url.getEncodedQuery();
  if(url!=null&&url.getEncodedFragment()!=null)route+="#"+url.getEncodedFragment();
  a.startActivity(new Intent(a,DevPreview.class).putExtra("id",id).putExtra("entry",file)
   .putExtra("port",url==null?0:url.getPort()).putExtra("route",route).putExtra("pin",a.link.pin));
 }
 WebView web;
 String id,entry,origin,key;
 int port;
 Link link;
 SharedPreferences prefs;
 TextView status;
 final ArrayDeque<String> console=new ArrayDeque<>();
 volatile boolean closed;
 @Override public void onCreate(Bundle state){
  super.onCreate(state);
  if(state!=null){finish();return;}
  Intent i=getIntent();prefs=Workspace.current(this);
  id=i.getStringExtra("id");entry=i.getStringExtra("entry");port=i.getIntExtra("port",0);
  try{
   link=new Link(prefs.getString("host",""),prefs.getString("pin",""));
   link.token=prefs.getString("key","");
   if(link.token.isEmpty()||!link.pin.equals(i.getStringExtra("pin"))){finish();return;}
  }catch(Exception e){finish();return;}
  String route=i.getStringExtra("route");
  origin="https://"+UUID.randomUUID()+".invalid"+(port==0?"":":"+port);
  key="web:"+id+":"+port+":"+entry;
  LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);
  layout.setBackgroundColor(Color.WHITE);
  layout.setOnApplyWindowInsetsListener((v,in)->{
   v.setPadding(in.getSystemWindowInsetLeft(),in.getSystemWindowInsetTop(),in.getSystemWindowInsetRight(),in.getSystemWindowInsetBottom());return in;
  });
  setContentView(layout);
  LinearLayout bar=new LinearLayout(this);layout.addView(bar,-1,dp(48));
  button(bar,"关闭",this::finish);
  status=new TextView(this);status.setSingleLine();status.setEllipsize(TextUtils.TruncateAt.END);
  status.setTextColor(0xff263544);status.setGravity(Gravity.CENTER_VERTICAL);
  bar.addView(status,new LinearLayout.LayoutParams(0,-1,1));
  button(bar,"刷新",()->web.reload());
  button(bar,"接续",this::resumePage);
  button(bar,"日志",this::logs);
  web=new WebView(this);layout.addView(web,new LinearLayout.LayoutParams(-1,0,1));
  WebSettings s=web.getSettings();s.setAllowFileAccess(false);s.setAllowContentAccess(false);
  s.setAllowFileAccessFromFileURLs(false);s.setAllowUniversalAccessFromFileURLs(false);
  s.setBlockNetworkLoads(true);s.setCacheMode(WebSettings.LOAD_NO_CACHE);
  s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setUseWideViewPort(true);
  s.setSupportZoom(true);s.setBuiltInZoomControls(true);s.setDisplayZoomControls(false);
  web.setWebChromeClient(new WebChromeClient(){
   public boolean onConsoleMessage(ConsoleMessage m){
    if(console.size()>=80)console.removeFirst();
    String line=m.messageLevel()+" · "+m.lineNumber()+"  "+m.message();
    console.addLast(line.substring(0,Math.min(800,line.length())));return true;
   }
  });
  web.setWebViewClient(new WebViewClient(){
   public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return !allowed(r.getUrl());}
   public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest r){return load(r);}
   public void onPageFinished(WebView w,String url){
    if(allowed(Uri.parse(url)))status.setText((port>0?"电脑 :"+port:"项目网页")+"  "+Uri.parse(url).getPath());
   }
   public boolean onRenderProcessGone(WebView w,RenderProcessGoneDetail d){web=null;finish();return true;}
  });
  status.setText("正在加载…");web.loadUrl(origin+route);
 }
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 void button(LinearLayout row,String label,Runnable action){
  TextView b=new TextView(this);b.setText(label);b.setTextSize(15);b.setGravity(Gravity.CENTER);
  b.setTextColor(0xff265cb8);b.setOnClickListener(v->action.run());row.addView(b,dp(53),-1);
 }
 void logs(){
  new AlertDialog.Builder(this).setTitle("网页控制台").setMessage(console.isEmpty()?"暂无日志":TextUtils.join("\n",console))
   .setPositiveButton("关闭",null).setNeutralButton("清空",(d,i)->console.clear()).show();
 }
 void resumePage(){
  if(port>0){
   new AlertDialog.Builder(this).setTitle("浏览器接续").setMessage("与电脑和有开发权限的设备共享当前路径，不传递查询参数、登录信息或页面输入。")
    .setPositiveButton("共享此页",(d,i)->handoff(true)).setNeutralButton("打开共享页",(d,i)->handoff(false))
    .setNegativeButton("取消",null).show();
   return;
  }
  String last=prefs.getString(key,"");
  Uri current=Uri.parse(web.getUrl()==null?"":web.getUrl());
  if(!allowed(current))return;
  String path=current.getEncodedPath();
  AlertDialog.Builder menu=new AlertDialog.Builder(this).setTitle("浏览器接续")
   .setMessage("仅记住当前路径，不保存查询参数或登录信息。"+(last.isEmpty()?"":"\n上次保存  "+last))
   .setPositiveButton("记住此页",(d,i)->prefs.edit().putString(key,path).apply())
   .setNegativeButton("取消",null);
  if(last.startsWith("/"))menu.setNeutralButton("返回保存页",(d,i)->web.loadUrl(origin+last));
  menu.show();
 }
 void handoff(boolean save){
  Uri current=Uri.parse(web.getUrl()==null?"":web.getUrl());
  if(!allowed(current))return;
  new Thread(()->{
   try{
    JSONObject b=obj("id",id,"port",port,"route",current.getEncodedPath(),"action",save?"remember":"resume");
    JSONObject r=link.post("/preview",b);
    runOnUiThread(()->{
     if(closed)return;
     if(save)Toast.makeText(this,"已共享页面路径",Toast.LENGTH_SHORT).show();
     else if(r.optString("route").startsWith("/"))web.loadUrl(origin+r.optString("route"));
    });
   }catch(Exception e){runOnUiThread(()->{if(!closed)Toast.makeText(this,"未能接续，请检查共享页和项目开发权限",Toast.LENGTH_SHORT).show();});}
  },"PreviewPage").start();
 }
 boolean allowed(Uri uri){return "https".equals(uri.getScheme())&&origin.equals("https://"+uri.getEncodedAuthority());}
 WebResourceResponse reply(int code,String type,byte[] data){
  Map<String,String> headers=new HashMap<>();
  headers.put("Cache-Control","no-store");
  headers.put("Content-Security-Policy","default-src 'self' data: blob:; script-src 'self' 'unsafe-inline' 'unsafe-eval' blob:; style-src 'self' 'unsafe-inline'; connect-src 'self'; frame-src 'none'; worker-src 'none'; object-src 'none'; form-action 'self'; base-uri 'self'");
  return new WebResourceResponse(type,"UTF-8",code,code==200?"OK":"Unavailable",headers,new ByteArrayInputStream(data));
 }
 WebResourceResponse load(WebResourceRequest request){
  Uri u=request.getUrl();
  try{
   if(closed||!allowed(u)||!"GET".equals(request.getMethod()))throw new SecurityException();
   JSONObject b=obj("id",id,"entry",entry,"port",port);
   for(Map.Entry<String,String> header:request.getRequestHeaders().entrySet())
    if("Accept".equalsIgnoreCase(header.getKey())&&header.getValue().contains("text/css"))b.put("stylesheet",true);
   boolean socket=port>0&&"/__codex_socket".equals(u.getPath());
   if(socket){
    JSONObject cmd=new JSONObject(Uri.decode(u.getEncodedQuery()));
    for(String k:new String[]{"channel","action","route","protocols","message"})if(cmd.has(k))b.put(k,cmd.get(k));
   }else b.put("route",u.getEncodedPath()+(u.getEncodedQuery()==null?"":"?"+u.getEncodedQuery()));
   JSONObject result=link.post("/preview",b);
   if(socket)return reply(200,"application/json",result.toString().getBytes(StandardCharsets.UTF_8));
   return reply(200,result.getString("type"),Base64.decode(result.getString("data"),Base64.DEFAULT));
  }catch(Exception e){
   String error=port==0?"项目资源不可用，请检查文件位置和项目权限。":"未能加载电脑开发服务。请确认端口已在项目中共享，服务仍在运行，然后点刷新。";
   return reply(404,"text/plain",error.getBytes(StandardCharsets.UTF_8));
  }
 }
 @Override public void onBackPressed(){if(web!=null&&web.canGoBack())web.goBack();else finish();}
 @Override public void onStop(){super.onStop();if(prefs!=null&&!prefs.getString("lock","").isEmpty())finish();}
 @Override public void onDestroy(){closed=true;if(web!=null){web.stopLoading();web.destroy();}super.onDestroy();}
}
