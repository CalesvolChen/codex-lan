package lan.codex.mobile;

import android.app.Application;
import android.content.Context;
import android.net.*;
import android.os.SystemClock;
import java.net.*;
import java.util.concurrent.ConcurrentHashMap;

// Never change the process route. Only a failed connection may use a Wi-Fi socket.
public final class LanRoutes extends Application {
 static ConnectivityManager cm;
 static Context app;
 static final ConcurrentHashMap<String,Long> fallback=new ConcurrentHashMap<>();
 public void onCreate(){
  super.onCreate();app=this;cm=getSystemService(ConnectivityManager.class);
  try{cm.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback(){
   boolean seen;
   Network active;
   public void onAvailable(Network n){
    boolean switching=seen&&!n.equals(active);
    seen=true;active=n;changed(switching);Watch.networkAvailable();}
   public void onLost(Network n){if(n.equals(active)){active=null;changed(true);}}
   public void onLinkPropertiesChanged(Network n,LinkProperties p){changed(false);}
  });}catch(RuntimeException ignored){} // polling still selects a route per connection
 }
 static volatile long generation;
 static volatile long transition;
 static final Handover.Network network=new Handover.Network(){
  public long generation(){return generation;}
  public boolean settling(){return transition!=0&&SystemClock.elapsedRealtime()-transition<6000;}
  public boolean ready(){
   try{return SystemClock.elapsedRealtime()-transition>=250&&cm.getActiveNetwork()!=null;}
   catch(RuntimeException ignored){return true;}
  }
 };
 static void changed(){changed(false);}
 static synchronized void changed(boolean switching){
  if(switching)transition=SystemClock.elapsedRealtime();
  generation++;
  fallback.clear();Iroh.clear();
  Main a=Watch.front;
  if(a!=null){
   if(switching)a.h.post(()->{NetworkNotice.start(a);a.delivery.scan();});
   a.h.removeCallbacks(a.routeRefresh);a.h.postDelayed(a.routeRefresh,300);
  }
 }
 static boolean vpn(){
  if(cm==null)return false;
  try{
   NetworkCapabilities c=cm.getNetworkCapabilities(cm.getActiveNetwork());
   return c!=null&&(c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)||!c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN));
  }catch(RuntimeException e){return false;}
 }
 static String alternate(String pin){
  if(app==null)return "";
  String file=pin.equals(app.getSharedPreferences("private",0).getString("pin",""))?"private":"peer-"+pin;
  return app.getSharedPreferences(file,0).getString("overlay","");
 }
 static String endpoint(String host,String pin){
  String other=alternate(pin);
  return !other.isEmpty()&&RoutePolicy.valid(other,true)&&vpn()?other:host;
 }
 // A cellular default alone does not exclude a concurrent local Wi-Fi network.
 // On incomplete network information, keep the normal LAN-first policy.
 static boolean cellularOnly(){
  if(cm==null)return false;
  try{
   Network active=cm.getActiveNetwork();
   NetworkCapabilities current=cm.getNetworkCapabilities(active);
   if(active==null||current==null||!RoutePolicy.allowWifi(current.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
     current.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN),current.hasTransport(NetworkCapabilities.TRANSPORT_VPN)))return false;
   boolean seen=false;
   for(Network n:cm.getAllNetworks()){
    NetworkCapabilities c=active.equals(n)?current:cm.getNetworkCapabilities(n);
    if(c==null||c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
      ||c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)||!c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))return false;
    if(active.equals(n))seen=true;
   }
   return seen&&active.equals(cm.getActiveNetwork());
  }catch(RuntimeException ignored){return false;}
 }
 static Network wifi(String address){
  if(cm==null)return null;
  try{
   Network active=cm.getActiveNetwork();
   NetworkCapabilities current=cm.getNetworkCapabilities(active);
   if(current==null||!RoutePolicy.allowWifi(current.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
     current.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN),current.hasTransport(NetworkCapabilities.TRANSPORT_VPN)))return null;
   InetAddress target=InetAddress.getByName(address.split(":")[0]);
   if(!target.isSiteLocalAddress())return null;
   for(Network n:cm.getAllNetworks()){
    NetworkCapabilities c=cm.getNetworkCapabilities(n);
    if(c==null||!c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||!c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)||c.hasTransport(NetworkCapabilities.TRANSPORT_VPN))continue;
    LinkProperties p=cm.getLinkProperties(n);
    if(p==null)continue;
    for(LinkAddress ip:p.getLinkAddresses()){
     if(ip.getAddress() instanceof Inet4Address&&RoutePolicy.sameSubnet(ip.getAddress().getAddress(),target.getAddress(),ip.getPrefixLength())
       &&active.equals(cm.getActiveNetwork())&&!vpn())return n;
    }
   }
  }catch(Exception ignored){}
  return null;
 }
 static Network preferred(String address){
  Long until=fallback.get(address);
  return until!=null&&until>SystemClock.elapsedRealtime()?wifi(address):null;
 }
 static void remember(String address){fallback.put(address,SystemClock.elapsedRealtime()+60000);}
}
