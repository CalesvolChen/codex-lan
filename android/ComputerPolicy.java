package lan.codex.mobile;

import java.util.Comparator;
import java.util.function.*;

final class ComputerPolicy {
 static boolean permits(String mode,String profile){
  return "auto".equals(mode)||"private".equals(mode)&&!profile.isEmpty();
 }
 static String hex(byte[] data){
  StringBuilder out=new StringBuilder();
  for(byte b:data)out.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
  return out.toString();
 }
 static String request(String code,String endpoint)throws Exception{
  if(!validId(endpoint)||!code.matches("[0-9a-f]{16}[.][A-Za-z0-9_-]{43}"))return "";
  byte[] key=java.security.MessageDigest.getInstance("SHA-256").digest(code.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
  javax.crypto.Mac mac=javax.crypto.Mac.getInstance("HmacSHA256");
  mac.init(new javax.crypto.spec.SecretKeySpec(key,"HmacSHA256"));
  String body="CL1.mobile."+code.substring(0,16)+"."+endpoint;
  return body+"."+hex(mac.doFinal(body.getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
 }
 static boolean validId(String id){return id!=null&&id.matches("[a-f0-9]{64}");}
 static boolean usable(String id,String savedId,boolean authenticated,String address){
  return validId(id)&&id.equals(savedId)&&authenticated&&RoutePolicy.valid(address,false);
 }
 static Comparator<String> order(String selected,Predicate<String> pinned,Function<String,String> name){
  return Comparator.comparing((String p)->!pinned.test(p))
    .thenComparing(p->!p.equals(selected)).thenComparing(name).thenComparing(p->p);
 }
}
