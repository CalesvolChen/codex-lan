package lan.codex.mobile;

import java.util.*;
import org.json.JSONObject;

public class RecentOrderTest {
 static void check(String expected,JSONObject... rows){
  Arrays.sort(rows,Library.RECENT_ORDER);
  StringBuilder ids=new StringBuilder();
  for(JSONObject row:rows)ids.append(row.optString("id"));
  if(!expected.equals(ids.toString()))throw new AssertionError(ids.toString());
 }
 public static void main(String[] args)throws Exception{
  JSONObject a=new JSONObject().put("id","a").put("recencyAt",100);
  JSONObject b=new JSONObject().put("id","b").put("recencyAt",200);
  JSONObject c=new JSONObject().put("id","c").put("recencyAt",0).put("started",900);
  check("bac",a,b,c);
  check("bac",c,b,a.put("updated",800).put("activity","running"));
  check("bac",a.put("activity","idle").put("finished",900),b,c);
  check("abc",b,c,a.put("recencyAt",200));
  check("bac",c,a.put("createdAt",1),b.put("createdAt",2));
  check("abc",b,c,a.put("recencyAt",300));
  a.remove("recencyAt");b.remove("recencyAt");
  check("bac",a.put("updated",1),b.put("updated",2),c);
  List<JSONObject> first=Arrays.asList(a.put("order",1).put("pin",true),b.put("order",1));
  List<JSONObject> second=Arrays.asList(c.put("order",2).put("recencyAt",9000));
  List<List<JSONObject>> projects=Arrays.asList(second,first);
  Library.order(projects);
  for(int i=0;i<2;i++){
   List<JSONObject> display=Library.projectThreads(projects.get(0));
   if(projects.get(0)!=first||projects.get(1)!=second||first.get(0)!=a||display.get(0)!=b)
    throw new AssertionError("project order, header or thread order changed");
   a.put("activity","running").put("recencyAt",1000).put("updated",9999);
  }
  System.out.println("Recent order OK");
 }
}
