package lan.codex.mobile;

import java.io.IOException;
import org.json.JSONObject;

public class DeliveryRetryTest {
 public static void main(String[] args)throws Exception{
  for(String kind:new String[]{"normal","quick","create"}){
   String id=kind.equals("create")?"new:p":"chat";
   JSONObject body=new JSONObject().put("id",id).put("turn","prior").put("request","same").put("text","original");
   JSONObject ticket=new JSONObject().put("body",body).put("request","same");
   if(kind.equals("quick"))ticket.put("quick","original");
   int[] sends={0};
   String[] state={"unknown"};
   DeliveryRetry.Transport api=(path,b)->{
    if(path.equals("/history"))return new JSONObject().put("turn","prior").put("live",true).put("activity","idle").put("status","completed");
    assert b.getString("request").equals("same");
    if(path.equals("/delivery"))return new JSONObject().put("state",state[0]);
    assert path.equals(kind.equals("create")?"/create":"/send")&&b.getString("text").equals("original");
    sends[0]++;state[0]="pending";
    throw new IOException("lost after accept");
   };
   DeliveryRetry.check(api,id,ticket,()->false);
   DeliveryRetry.check(api,id,new JSONObject().put("request","same"),()->true);
   assert sends[0]==0;
   try{DeliveryRetry.check(api,id,ticket,()->true);throw new AssertionError();}
   catch(IOException expected){}
   for(String status:new String[]{"pending","delivered","notSent"}){
    state[0]=status;
    DeliveryRetry.check(api,id,ticket,()->true);
   }
   assert sends[0]==1;
  }
  System.out.println("DeliveryRetry OK");
 }
}
