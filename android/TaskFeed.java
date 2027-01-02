package lan.codex.mobile;

import java.util.*;
import org.json.*;

final class TaskFeed {
 static final int LIMIT=5;
 static final long DAY=86400000L;
 final List<JSONObject> waiting=new ArrayList<>(),active=new ArrayList<>(),done=new ArrayList<>();
 final List<JSONObject> drafts=new ArrayList<>();
 int unread;
 static long millis(long time){return time<100000000000L?time*1000:time;}
 // Desktop catalog order. Older servers and cached lists lack recencyAt.
 static final Comparator<JSONObject> RECENT_ORDER=Comparator
   .comparingLong((JSONObject t)->t.optLong("recencyAt",millis(t.optLong("updated"))))
   .thenComparingLong(t->t.optLong("createdAt")).reversed().thenComparing(t->t.optString("id"));
 static long end(JSONObject t){
  long time=t.optLong("finished");
  return millis(time>0?time:t.optLong("updated"));
 }
 static boolean failed(JSONObject t){
  return t.has("queueIssue")||"failed".equals(t.optString("status"))||"interrupted".equals(t.optString("status"));
 }
 static boolean result(JSONObject t){
  return !pending(t)&&!t.has("queueIssue")&&!TaskScope.active(t)&&(TaskScope.completed(t)||failed(t));
 }
 static boolean pending(JSONObject t){
  String state=t.optString("activity");
  return "approval".equals(state)||"input".equals(state);
 }
 TaskFeed(JSONArray rows,String query,long now){this(rows,query,now,id->false);}
 TaskFeed(JSONArray rows,String query,long now,java.util.function.Predicate<String> hasDraft){
  String term=query.trim().toLowerCase(Locale.ROOT);
  for(int i=0;i<rows.length();i++){
   JSONObject t=rows.optJSONObject(i);
   if(t==null||TaskScope.archived(t)||!(t.optString("title")+" "+t.optString("project")).toLowerCase(Locale.ROOT).contains(term))continue;
   // Drafts overlap task states and are independent of the recent results window.
   if(hasDraft.test(t.optString("id")))drafts.add(t);
   if(pending(t)||t.has("queueIssue"))waiting.add(t);
   else if(TaskScope.active(t))active.add(t);
   else if(result(t)){
    boolean fresh=TaskScope.unread(t);
    if(!fresh&&end(t)<=now-DAY)continue;
    if(fresh)unread++;
    done.add(t);
   }
  }
  waiting.sort(RECENT_ORDER);
  active.sort(RECENT_ORDER);
  drafts.sort(RECENT_ORDER);
  done.sort(RECENT_ORDER);
 }
 List<JSONObject> results(boolean all){
  if(all)return done;
  List<JSONObject> list=new ArrayList<>();
  int read=0;
  for(JSONObject t:done)if(TaskScope.unread(t)||read++<LIMIT)list.add(t);
  return list;
 }
}
