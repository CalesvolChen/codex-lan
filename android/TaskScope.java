package lan.codex.mobile;

import org.json.JSONObject;

final class TaskScope {
 static boolean archived(JSONObject item){
  return item.optBoolean("archived")||"archive".equals(item.optString("folder"));
 }
 static boolean completed(JSONObject item){
  return "completed".equals(item.optString("status"))&&"idle".equals(item.optString("activity","idle"));
 }
 static boolean matches(JSONObject item,int filter){
  if(archived(item))return false;
  String state=item.optString("activity");
  switch(filter){
   case 0:return "approval".equals(state)||"input".equals(state);
   case 1:return "running".equals(state)||item.optInt("queued")>0;
   case 2:return completed(item);
   case 3:return item.has("queueIssue")||"failed".equals(item.optString("status"))||"interrupted".equals(item.optString("status"));
   default:return visible(item);
  }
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
