package lan.codex.mobile;

final class RoutePolicy {
 static boolean skipLan(boolean pairedPeer,boolean overlay,boolean vpn,boolean cellularOnly,boolean coolingDown){
  return pairedPeer&&!overlay&&!vpn&&(cellularOnly||coolingDown);
 }
 static boolean allowWifi(boolean cellular,boolean notVpn,boolean vpn){
  return cellular&&notVpn&&!vpn;
 }
 static boolean valid(String endpoint,boolean virtual){
  if(endpoint==null||!endpoint.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}:[0-9]{4,5}"))return false;
  String[] fields=endpoint.split("[.:]");
  int port=Integer.parseInt(fields[4]);
  if(port<1024||port>65535)return false;
  for(int i=0;i<4;i++)if(Integer.parseInt(fields[i])>255||fields[i].length()>1&&fields[i].startsWith("0"))return false;
  int a=Integer.parseInt(fields[0]),b=Integer.parseInt(fields[1]);
  return a==10||a==192&&b==168||a==172&&b>=16&&b<=31||virtual&&a==100&&b>=64&&b<=127;
 }
 static boolean sameSubnet(byte[] local,byte[] remote,int prefix){
  if(local.length!=4||remote.length!=4||prefix<1||prefix>32)return false;
  for(int i=0;i<prefix;i++)if(((local[i/8]^remote[i/8])&(128>>(i%8)))!=0)return false;
  return true;
 }
}
