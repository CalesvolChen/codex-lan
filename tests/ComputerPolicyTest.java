package lan.codex.mobile;
import java.util.*;

public class ComputerPolicyTest {
 public static void main(String[] args)throws Exception{
  String a="a".repeat(64),b="b".repeat(64),c="c".repeat(64),d="d".repeat(64);
  String host="192.168.1.5:18773";
  assert ComputerPolicy.permits("auto","");
  assert ComputerPolicy.permits("auto","configured");
  assert !ComputerPolicy.permits("lan","configured");
  assert !ComputerPolicy.permits("private","");
  assert ComputerPolicy.permits("private","configured");
  assert !ComputerPolicy.permits("unknown","configured");
  String id="0".repeat(16);
  assert ComputerPolicy.request("bad",a).isEmpty();
  assert ComputerPolicy.request(id+"."+"X".repeat(43),a).equals("CL1.mobile."+id+"."+a+".120db23242cb9abfa1a8d76681b5e8d668e61ba90c845e5287386a04a4df8bbb");
  assert ComputerPolicy.usable(a,a,true,host);
  assert !ComputerPolicy.usable(a,b,true,host);
  assert !ComputerPolicy.usable(a,a,false,host);
  assert !ComputerPolicy.usable("active","active",true,host);
  assert !ComputerPolicy.usable(a,a,true,"");
  assert !ComputerPolicy.usable(a,a,true,"127.0.0.1:18773");
  List<String> sameNames=Arrays.asList(d,c,b,a);
  sameNames.sort(ComputerPolicy.order(c,b::equals,pin->"同名电脑"));
  assert sameNames.equals(Arrays.asList(b,c,a,d));
 }
}
