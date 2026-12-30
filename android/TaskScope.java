package lan.codex.mobile;

import org.json.JSONObject;

final class TaskScope {
 static boolean archived(JSONObject item){
  return item.optBoolean("archived")||"archive".equals(item.optString("folder"));
 }
 static boolean completed(JSONObject item){
  return "completed".equals(item.optString("status"))&&"idle".equals(item.optString("activity","idle"));
 }
 // A failed or interrupted turn can be unread too. Only completed unread
 // results join active work in the default view.
 static boolean visible(JSONObject item){
  if(archived(item))return false;
  switch(item.optString("activity")){
   case "approval":case "input":case "running":return true;
   default:return completed(item)&&item.optBoolean("unread");
  }
 }
}
