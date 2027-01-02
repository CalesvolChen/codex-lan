package lan.codex.mobile;

public final class ChatTabsTest {
 public static void main(String[] args) {
  ChatTabs t=new ChatTabs("a");
  t.add(null,"b");t.add(null,"c");t.add(null,"d");
  assert t.owner("d")==null;
  t.add(t.owner("a"),"b");assert t.owner("b")!=t.owner("a");
  t.add(t.owner("b"),"d");t.temporary.add("d");
  assert t.place("d",t.owner("a"),0,3);assert t.owner("d")==t.owner("a");
  assert t.temporary.contains("d")&&"b".equals(t.owner("b").selected);
  t.merge(1);assert t.groups.size()==1&&t.groups.get(0).tabs.size()==4;
  assert t.place("b",t.owner("a"),1,3)&&t.place("c",t.owner("a"),-1,3);
  assert t.groups.get(0)==t.owner("c")&&t.groups.get(2)==t.owner("b");
  assert !t.place("d",t.owner("b"),1,3)&&t.owner("d")==t.owner("a");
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
  assert !draft.place("b",middle,-1,3); // Never leave an empty pane.
  assert !draft.place("d",middle,1,2)&&draft.owner("d")==null;
  assert draft.place("b",draft.owner("c"),1,3)&&draft.groups.get(1)==draft.owner("b");
  assert !draft.place("stale",middle,0,3);
  assert draft.place("b",draft.owner("c"),0,3)&&draft.groups.size()==1;
  assert draft.place("c",draft.owner("b"),0,3)&&draft.groups.get(0).selected.equals("c");
  assert draft.groups.get(0).tabs.size()==2;
  assert ChatTabs.edge(5,12,400,48)==0&&ChatTabs.edge(5,100,400,48)==-1;
  assert ChatTabs.edge(200,100,400,48)==0&&ChatTabs.edge(345,100,400,48)==1;
  ChatTabs split=new ChatTabs("left");
  ChatTabs.Group l=split.owner("left");
  assert !split.adjustable()&&split.place("right",l,1,3);
  ChatTabs.Group r=split.owner("right");
  assert split.adjustable()&&split.resize(l,r,600,1000);
  assert Math.abs(l.weight-1.2f)<.001f&&Math.abs(r.weight-.8f)<.001f;
  assert ChatTabs.clampWidth(10,1000,335)==335&&ChatTabs.clampWidth(950,1000,335)==665;
  assert ChatTabs.clampWidth(0,600,335)==300&&ChatTabs.clampWidth(425,1000,335)==425;
  assert split.place("third",r,1,3)&&!split.adjustable();
  assert !split.resize(l,r,400,1000);
  for(ChatTabs.Group g:split.groups)assert g.weight==1;
  split.remove("left");
  assert split.adjustable()&&!split.resize(l,r,400,1000);
  assert Math.abs(r.weight-1.2f)<.001f;
  assert ChatTabs.clampWidth(Math.round(851*335f/1142),851,335)==335;
  assert split.resize(r,split.owner("third"),500,1000)&&r.weight==1;
  assert split.resize(r,split.owner("third"),400,1000);
 }
}
