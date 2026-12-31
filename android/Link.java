package lan.codex.mobile;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import javax.net.ssl.*;
import org.json.*;

final class Link {
 private static final class Product {
  static final String name=read();
  static String read(){
   // Read the vendor's public marketing name once, off the UI thread.
   try{
    Process proc=new ProcessBuilder("/system/bin/getprop","ro.product.marketname").start();
    try(BufferedReader in=new BufferedReader(new InputStreamReader(proc.getInputStream(),StandardCharsets.UTF_8))){
     String value=in.readLine();
     if(value!=null&&!value.trim().isEmpty())return value.trim();
    }finally{proc.destroy();}
   }catch(IOException|SecurityException ignored){}
   return android.os.Build.MODEL;
  }
 }
 volatile String base;final String pin;
 private static final java.util.Map<String,Long> checked=new java.util.HashMap<>();
 static synchronized boolean reserve(String pin,long now){
  Long previous=checked.get(pin);if(previous!=null&&now-previous<30000)return false;
  checked.entrySet().removeIf(x->now-x.getValue()>=30000);checked.put(pin,now);return true;
 }
 static void discover(android.content.SharedPreferences prefs,Link l){
  if(LanRoutes.vpn()||l==null||l.token.isEmpty()||!l.pin.equals(prefs.getString("pin","")))return;
  l.base=prefs.getString("host",l.base);
  if(!reserve(l.pin,android.os.SystemClock.elapsedRealtime()))return;
  try(DatagramSocket socket=new DatagramSocket()){
   socket.setBroadcast(true);socket.setSoTimeout(1200);
   byte[] msg="CodexLAN-discover-1".getBytes(StandardCharsets.US_ASCII);
   int port=Integer.parseInt(l.base.split(":")[1]);
   java.util.Enumeration<NetworkInterface> nets=NetworkInterface.getNetworkInterfaces();
   while(nets.hasMoreElements()){
    NetworkInterface net=nets.nextElement();if(!net.isUp()||net.isLoopback())continue;
    for(InterfaceAddress ip:net.getInterfaceAddresses())if(ip.getBroadcast()!=null&&ip.getAddress().isSiteLocalAddress())
     try{socket.send(new DatagramPacket(msg,msg.length,ip.getBroadcast(),port));}catch(Exception ignored){}
   }
   for(int i=0;i<8;i++){
    DatagramPacket packet=new DatagramPacket(new byte[128],128);socket.receive(packet);
    String host=packet.getAddress().getHostAddress()+":"+port;
    if(!new String(packet.getData(),0,packet.getLength(),StandardCharsets.US_ASCII).equals("CodexLAN "+l.pin)||host.equals(l.base))continue;
    try{Link candidate=new Link(host,l.pin);candidate.token=l.token;candidate.localOnly=true;
    candidate.post("/info",new JSONObject());}catch(Exception failed){continue;}
    if(prefs.getString("pin","").equals(l.pin)){prefs.edit().putString("host",host).apply();l.base=host;}
    break;
   }
  }catch(Exception ignored){}
 }
 SSLSocketFactory cached;
 private synchronized SSLSocketFactory factory()throws Exception{
  if(cached!=null)return cached;
  SSLContext tls=SSLContext.getInstance("TLS");
  tls.init(null,new TrustManager[]{new X509TrustManager(){
   public void checkClientTrusted(X509Certificate[] c,String a)throws CertificateException{throw new CertificateException();}
   public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
   public void checkServerTrusted(X509Certificate[] c,String a)throws CertificateException{
    try{
     c[0].checkValidity();
     StringBuilder hex=new StringBuilder();
     for(byte b:MessageDigest.getInstance("SHA-256").digest(c[0].getEncoded()))hex.append(String.format("%02x",b&255));
     if(!pin.equals(hex.toString()))throw new CertificateException();
    }catch(Exception e){throw new CertificateException(e);}
   }
  }},null);
  return cached=tls.getSocketFactory();
 }
 boolean localOnly;
 String token="";
 interface Progress {void update(int p);}
 volatile Progress progress;
 Link(String host,String pin)throws Exception{
  if(!RoutePolicy.valid(host,false)||!pin.matches("[a-f0-9]{64}"))throw new IOException();
  this.base=host;this.pin=pin;
 }
 JSONObject post(String path,JSONObject body)throws Exception{
  if(!"/media".equals(path))return Handover.run(path,body.has("op")||body.has("base"),LanRoutes.network,()->{
   long epoch=LanRoutes.generation;
   JSONObject response=request(path,body,null);
   Main a=Watch.front;
   if(a!=null&&LanRoutes.network.settling())a.h.post(()->{
    if(a.link==this&&epoch==LanRoutes.generation)NetworkNotice.connected(a);
   });
   return response;
  });
  // Media reads resume at the same offset independently of network changes.
  for(int attempt=0;;attempt++){
   try{return request(path,body,null);}
   catch(javax.net.ssl.SSLProtocolException|java.io.EOFException|java.net.SocketException interrupted){
    if(attempt>=2)throw interrupted;
    Thread.sleep(150L*(attempt+1));
   }
  }
 }
 interface Stream {boolean read(JSONObject part);}
 volatile String route="系统默认";
 HttpsURLConnection connect(String path,String address,int length,android.net.Network network)throws Exception{
  SSLSocketFactory factory=factory();
  if(network!=null&&!network.equals(LanRoutes.wifi(address)))throw new SocketException("Network changed");
  URL url=new URL("https://"+address+path);
  HttpsURLConnection c=(HttpsURLConnection)(network==null?url.openConnection(Proxy.NO_PROXY):network.openConnection(url,Proxy.NO_PROXY));
  c.setSSLSocketFactory(factory);
  c.setHostnameVerifier((host,session)->host.equals(address.split(":")[0]));
  c.setUseCaches(false);c.setInstanceFollowRedirects(false);c.setConnectTimeout(4000);c.setReadTimeout(path.equals("/dictate")?75000:(path.equals("/receipt")||path.equals("/delivery"))?3000:path.equals("/alert-claim")?5000:30000);
  c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
  if(!token.isEmpty())c.setRequestProperty("Authorization",token);
  c.setFixedLengthStreamingMode(length);
  try{c.connect();return c;}catch(Exception failure){c.disconnect();throw failure;}
 }
 JSONObject request(String path,JSONObject body,Stream stream)throws Exception{
  if("/pair".equals(path)||"/list".equals(path)||"/events".equals(path)||"/info".equals(path)||"/device-name".equals(path)){
   body.put("model",Product.name);
   try{
    String name=android.provider.Settings.Global.getString(LanRoutes.app.getContentResolver(),"device_name");
    if(name!=null&&!name.trim().isEmpty())body.put("deviceName",name.trim());
   }catch(RuntimeException ignored){} // Some vendors restrict device name access.
  }
  byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);
  long generation=LanRoutes.generation;
  String primary=base;
  String address=token.isEmpty()?primary:LanRoutes.endpoint(primary,pin);
  String peer=token.isEmpty()||localOnly?"":Iroh.peer(pin);
  boolean remote=false;
  int tunnel=0;String profile="";
  boolean overlay=!address.equals(primary);
  android.net.Network wifi=overlay?null:LanRoutes.preferred(address);
  HttpsURLConnection c;
  // No request body or operation has been sent during route selection.
  // Do not probe a private LAN address over a cellular-only network every
  // time the remote cooldown expires. Re-evaluate network availability per request.
  boolean skipLan=RoutePolicy.skipLan(!peer.isEmpty(),overlay,LanRoutes.vpn(),
    !peer.isEmpty()&&LanRoutes.cellularOnly(),Iroh.remote(pin));
  c=null;
  if(!skipLan){
   try{
    try{c=connect(path,address,bytes.length,wifi);}
    catch(SocketException|SocketTimeoutException failure){
     LanRoutes.fallback.remove(address);
     if(overlay)throw failure;
     if(wifi==null){
      wifi=LanRoutes.wifi(address);
      if(wifi==null)throw failure;
     }else{
      wifi=null;
      address=LanRoutes.endpoint(primary,pin);
     }
     c=connect(path,address,bytes.length,wifi);
    }
   }catch(IOException unavailable){
    if(peer.isEmpty()||LanRoutes.vpn()||unavailable instanceof SSLHandshakeException)throw unavailable;
   }
  }
  if(c==null){
   if(LanRoutes.vpn()||generation!=LanRoutes.generation)throw new SocketException("Network changed");
   profile=Iroh.profile(pin);
   if(!ComputerPolicy.permits(Iroh.mode(pin),profile))throw new SocketException("Iroh disabled");
   tunnel=Iroh.tunnel(peer,profile,token);
   if(tunnel==0)throw new IOException("Iroh 连接失败");
   if(LanRoutes.vpn()||generation!=LanRoutes.generation)throw new SocketException("Network changed");
   c=connect(path,"127.0.0.1:"+Math.abs(tunnel),bytes.length,null);
   remote=true;wifi=null;
   if(!skipLan&&generation==LanRoutes.generation)Iroh.connected(pin);
  }
  if(wifi!=null&&generation==LanRoutes.generation)LanRoutes.remember(address);
  route=remote?(tunnel<0?(profile.isEmpty()?"Iroh · 官方中继":"Iroh · 自建中继"):"Iroh · P2P 直连"):address+" · "+(wifi!=null?"Wi-Fi 直连":LanRoutes.vpn()?"系统 VPN":"系统默认");
  try{
   try(OutputStream s=c.getOutputStream()){for(int i=0;i<bytes.length;i+=65536){
    int length=Math.min(bytes.length-i,65536);s.write(bytes,i,length);
    Progress p=progress;if(p!=null&&(path.equals("/send")||path.equals("/create")))p.update((int)((i+length)*100L/bytes.length));
   }}
   int status=c.getResponseCode();
   if(status!=200)throw new IOException("HTTP"+status);
   if(stream!=null){
    try(BufferedReader reader=new BufferedReader(new InputStreamReader(c.getInputStream(),StandardCharsets.UTF_8))){
     String line;while((line=reader.readLine())!=null&&generation==LanRoutes.generation&&stream.read(new JSONObject(line))){}
    }
    return null;
   }
   try(InputStream s=c.getInputStream();ByteArrayOutputStream buf=new ByteArrayOutputStream()){
    byte[] b=new byte[8192];int n;int last=-1,total=c.getContentLength();
    while((n=s.read(b))!=-1){
     buf.write(b,0,n);Progress p=progress;
     if(p!=null&&total>0&&(path.equals("/apk"))){
      int percent=(int)(buf.size()*100L/total);if(last!=percent){last=percent;p.update(percent);}
     }
    }
    JSONObject result=new JSONObject(buf.toString("UTF-8"));
    if(!remote&&!overlay&&("/info".equals(path)||"/pair".equals(path)))Iroh.learn(pin,result.optString("iroh",""),result.optString("relayProfile",""));
    return result;
   }
  }finally{c.disconnect();}
 }
}
