package lan.codex.mobile;

import android.widget.*;
import java.util.*;
import org.json.JSONObject;

final class Creators {
 private String selected="";
 boolean matches(JSONObject row){
  return selected.isEmpty()||!row.optBoolean("shared")||selected.equals(row.optString("creatorKey"));
 }
 static String caption(JSONObject row){
  String name=row.optString("creator");
  if(name.isEmpty()||"unknown".equals(row.optString("creatorKey")))return name;
  return name+(row.optBoolean("createdHere")?"（本机）":"")+" 创建";
 }
 void filter(Main a,LinearLayout parent,Runnable refresh){
  Map<String,String> labels=new LinkedHashMap<>();
  Map<String,String> models=new HashMap<>();
  for(int i=0;i<a.list.length();i++){
   JSONObject row=a.list.optJSONObject(i);
   String key=row.optString("creatorKey");
   if(key.isEmpty())continue;
   labels.put(key,row.optString("creator")+(row.optBoolean("createdHere")?"（本机）":""));
   models.put(key,row.optString("creatorModel"));
  }
  if(!labels.containsKey(selected))selected="";
  if(labels.isEmpty())return;
  List<String> keys=new ArrayList<>(labels.keySet());keys.add(0,"");
  String[] names=new String[keys.size()];names[0]="全部创建者";
  for(int i=1;i<keys.size();i++){
   String key=keys.get(i),name=labels.get(key);
   names[i]=Collections.frequency(labels.values(),name)>1&&!models.get(key).isEmpty()?name+" · "+models.get(key):name;
  }
  TextView button=a.button("共享会话 · "+names[keys.indexOf(selected)],0,selected.isEmpty()?a.GREY:a.BLUE,()->
   a.ws.menu("按创建设备筛选",names,i->{selected=keys.get(i);refresh.run();}));
  a.one(button);button.setTextSize(14);a.ui.trail(button,"down",a.GREY,14);
  a.add(parent,button,-1,44);
 }
}
