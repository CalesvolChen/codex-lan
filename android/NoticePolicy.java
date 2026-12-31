package lan.codex.mobile;

import java.util.LinkedHashMap;

// Called only on the UI thread, shared by foreground polling and both service paths.
final class NoticePolicy {
 enum Route { IGNORE, BANNER, SYSTEM }
 private final LinkedHashMap<String,Long> delivered=new LinkedHashMap<>();
 Route route(String pin,String id,String turn,String kind,boolean reminder,long now,boolean foreground,boolean visible){
  if(visible||id.isEmpty())return Route.IGNORE;
  String key=pin+":"+id+":"+turn+":"+kind+":"+reminder;
  Long last=delivered.get(key);
  if(last!=null&&now-last<15000)return Route.IGNORE;
  delivered.put(key,now);
  if(delivered.size()>128)delivered.remove(delivered.keySet().iterator().next());
  return foreground?Route.BANNER:Route.SYSTEM;
 }
}
