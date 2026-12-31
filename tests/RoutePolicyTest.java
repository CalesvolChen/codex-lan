package lan.codex.mobile;

public final class RoutePolicyTest {
 public static void main(String[] args){
  for(boolean cooling:new boolean[]{true,false}){
   check(RoutePolicy.skipLan(true,false,false,true,cooling),"cellular, including expired cooldown");
   check(!RoutePolicy.skipLan(false,false,false,true,cooling),"pairing / discovery / missing peer");
   check(!RoutePolicy.skipLan(true,true,false,true,cooling),"overlay");
   check(!RoutePolicy.skipLan(true,false,true,true,cooling),"VPN");
  }
  check(!RoutePolicy.skipLan(true,false,false,false,false),"Wi-Fi, Ethernet or unknown");
  check(RoutePolicy.skipLan(true,false,false,false,true),"recent failure");
  check(!RoutePolicy.allowWifi(true,true,true),"VPN cannot bind Wi-Fi");
  System.out.println("route checks passed");
 }
 static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);}
}
