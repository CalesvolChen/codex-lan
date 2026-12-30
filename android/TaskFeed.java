package lan.codex.mobile;

import java.util.*;
import org.json.*;

final class TaskFeed {
 static final int LIMIT=5;
 static final long DAY=86400000L;
 final List<JSONObject> waiting=new ArrayList<>(),active=new ArrayList<>(),done=new ArrayList<>();
 int unread;
 static long millis(long time){return time<100000000000L?time*1000:time;}
 static long end(JSONObject t){
  long time=t.optLong("finished");
  return millis(time>0?time:t.optLong("updated"));
 }
 static boolean failed(JSONObject t){
  return t.has("queueIssue")||"failed".equals(t.optString("status"))||"interrupted".equals(t.optString("status"));
 }
 static boolean pending(JSONObject t){
  String state=t.optString("activity");
  return "approval".equals(state)||"input".equals(state);
 }
 TaskFeed(JSONArray rows,String query,long now){
  String term=query.trim().toLowerCase(Locale.ROOT);
  for(int i=0;i<rows.length();i++){
   JSONObject t=rows.optJSONObject(i);
   if(t==null||TaskScope.archived(t)||!(t.optString("title")+" "+t.optString("project")).toLowerCase(Locale.ROOT).contains(term))continue;
   if(pending(t)||t.has("queueIssue"))waiting.add(t);
   else if(TaskScope.active(t))active.add(t);
   else if(TaskScope.completed(t)||failed(t)){
    boolean fresh=t.optBoolean("unread");
    if(!fresh&&end(t)<=now-DAY)continue;
    if(fresh)unread++;
    done.add(t);
   }
  }
  active.sort(Comparator.comparingLong(t->t.optLong("started")));
  done.sort(Comparator.comparingLong(TaskFeed::end).reversed());
 }
 List<JSONObject> results(boolean all){
  if(all)return done;
  List<JSONObject> list=new ArrayList<>();
  int read=0;
  for(JSONObject t:done)if(t.optBoolean("unread")||read++<LIMIT)list.add(t);
  return list;
 }
}
