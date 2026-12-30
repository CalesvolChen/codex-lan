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
  JSONObject a=new JSONObject().put("id","a").put("lastUserAt",100);
  JSONObject b=new JSONObject().put("id","b").put("lastUserAt",200);
  JSONObject c=new JSONObject().put("id","c").put("lastUserAt",0).put("started",900);
  check("bac",a,b,c);
  check("bac",c,b,a.put("updated",800).put("activity","running"));
  check("bac",a.put("activity","idle").put("finished",900),b,c);
  check("abc",b,c,a.put("lastUserAt",200));
  check("abc",b,c,a.put("lastUserAt",300));
  a.remove("lastUserAt");b.remove("lastUserAt");
  check("bac",a.put("started",1),b.put("started",2),c);
  System.out.println("Recent order OK");
 }
}
