package lan.codex.mobile;

import org.json.JSONObject;

final class TaskScope {
 static boolean archived(JSONObject item){
  return item.optBoolean("archived")||"archive".equals(item.optString("folder"));
 }
 static boolean completed(JSONObject item){
  return "completed".equals(item.optString("status"))&&"idle".equals(item.optString("activity","idle"));
 }
 static boolean active(JSONObject item){
  return "running".equals(item.optString("activity"))||item.optInt("queued")>0||"inProgress".equals(item.optString("status"));
 }
}
