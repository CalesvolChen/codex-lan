package lan.codex.mobile;

public final class ChatTabsTest {
 public static void main(String[] args) {
  ChatTabs t=new ChatTabs("a");
  t.add(null,"b");t.add(null,"c");t.add(null,"d");
  assert t.owner("d")==null;
  t.add(t.owner("a"),"b");assert t.owner("b")!=t.owner("a");
  t.add(t.owner("b"),"d");t.temporary.add("d");
  t.move("d",t.owner("a"));assert t.owner("d")==t.owner("a");
  assert t.temporary.contains("d")&&"b".equals(t.owner("b").selected);
  t.merge(1);assert t.groups.size()==1&&t.groups.get(0).tabs.size()==4;
  assert t.split()&&t.split()&&!t.split();
  t.remove("d");assert !t.temporary.contains("d")&&t.owner("d")==null;
  for(String id:new String[]{"a","b","c"})assert t.owner(id).tabs.contains(t.owner(id).selected);
  assert ChatTabs.writable("b","b",true,false,"turn","idle");
  assert !ChatTabs.writable("b","a",true,false,"turn","idle");
  assert !ChatTabs.writable("b","b",false,false,"turn","approval");
  assert !ChatTabs.writable("b","b",true,true,"turn","input");
  assert !ChatTabs.matches("new","approval","approval","old","request");
  assert !ChatTabs.matches("new","approval","input","new","request");
  assert !ChatTabs.matches("new","approval","approval","new","");
  assert ChatTabs.matches("new","approval","approval","new","request");
  ChatTabs draft=new ChatTabs("a");
  draft.add(null,"new:");draft.add(null,"c");
  ChatTabs.Group middle=draft.owner("new:");
  assert !draft.replace("new:","a")&&!draft.replace("new:","");
  assert draft.replace("new:","new:project")&&draft.replace("new:project","b");
  assert middle==draft.owner("b")&&middle.selected.equals("b")&&draft.owner("new:")==null;
  assert !draft.replace("new:project","late");
  draft.remove("a");
  assert draft.groups.size()==2&&draft.groups.get(0)==middle&&draft.owner("c")!=middle;
 }
}
