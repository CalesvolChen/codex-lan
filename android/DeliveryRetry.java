package lan.codex.mobile;

import org.json.JSONObject;
import java.io.IOException;
import java.util.function.BooleanSupplier;
import java.util.concurrent.ConcurrentHashMap;

final class DeliveryRetry {
 interface Transport { JSONObject post(String path,JSONObject body)throws Exception; }
 static final java.util.Set<String> active=ConcurrentHashMap.newKeySet();
 static JSONObject check(Transport api,String id,JSONObject ticket,BooleanSupplier current)throws Exception{
  String key=ticket.getString("request");
  if(!active.add(key))return new JSONObject();
  try{
   JSONObject query=new JSONObject().put("request",key);
   JSONObject status=api.post("/delivery",query);
   if(!"unknown".equals(status.optString("state"))||ticket.optBoolean("rejected"))return status;
   JSONObject body=ticket.optJSONObject("body");
   // Older journals have no immutable payload. Never reconstruct it from a live draft.
   if(body==null||!id.equals(body.optString("id"))||!key.equals(body.optString("request"))||!current.getAsBoolean())return status;
   boolean create=id.startsWith("new:");
   if(ticket.has("quick")&&!ready(api,body)){
    JSONObject latest=api.post("/delivery",query);
    return "unknown".equals(latest.optString("state"))?new JSONObject().put("state","notSent"):latest;
   }
   if(!current.getAsBoolean())return status;
   try{
    JSONObject result=api.post(create?"/create":"/send",body);
    if(!result.optString("turn").isEmpty()&&(!create||!result.optString("id").isEmpty()))
     result.put("state","delivered");
    return result;
   }catch(IOException error){
    if(!String.valueOf(error.getMessage()).matches("HTTP(400|403|409|412|413)"))throw error;
    JSONObject after=api.post("/delivery",query);
    if("unknown".equals(after.optString("state")))return new JSONObject().put("state","notSent");
    return after;
   }
  }finally{active.remove(key);}
 }
 static boolean ready(Transport api,JSONObject body)throws Exception{
  JSONObject page=api.post("/history",new JSONObject().put("id",body.getString("id")));
  return body.getString("turn").equals(page.optString("turn"))&&page.optBoolean("live")&&
   "idle".equals(page.optString("activity"))&&"completed".equals(page.optString("status"));
 }
}
