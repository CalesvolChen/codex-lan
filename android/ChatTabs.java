package lan.codex.mobile;

import java.util.*;

// A conversation has exactly one owner even when it is hidden behind another tab.
final class ChatTabs {
 static final class Group {
  final List<String> tabs=new ArrayList<>();
  String selected;
  float weight=1;
  Group(String id){selectNew(id);}
  void selectNew(String id){tabs.add(id);selected=id;}
 }
 final List<Group> groups=new ArrayList<>();
 final Set<String> temporary=new HashSet<>();
 ChatTabs(String id){groups.add(new Group(id));}
 Group owner(String id){
  for(Group g:groups)if(g.tabs.contains(id))return g;
  return null;
 }
 void add(Group g,String id){
  Group old=owner(id);
  if(old!=null)old.selected=id;
  else if(g!=null)g.selectNew(id);
  else if(groups.size()<3){groups.add(new Group(id));equal();}
 }
 // A new conversation can acquire a project and then a server ID while
 // other tabs are visible. Never steal the owner of an existing conversation.
 boolean replace(String old,String next){
  Group g=owner(old);
  if(g==null||next.isEmpty()||owner(next)!=null)return false;
  g.tabs.set(g.tabs.indexOf(old),next);
  if(old.equals(g.selected))g.selected=next;
  temporary.remove(old);
  return true;
 }
 void equal(){for(Group g:groups)g.weight=1;}
 void remove(String id){
  Group g=owner(id);if(g==null)return;
  temporary.remove(id);
  int index=g.tabs.indexOf(id);g.tabs.remove(index);
  if(g.tabs.isEmpty()){groups.remove(g);equal();}
  else if(id.equals(g.selected))g.selected=g.tabs.get(Math.max(0,index-1));
 }
 void move(String id,Group target){
  if(owner(id)==target||!groups.contains(target))return;
  boolean temp=temporary.contains(id);
  remove(id);add(target,id);if(temp)temporary.add(id);
 }
 void merge(int count){
  while(groups.size()>count){
   Group last=groups.remove(groups.size()-1);
   groups.get(count-1).tabs.addAll(last.tabs);
  }
  equal();
 }
 boolean split(){
  if(groups.size()>=3)return false;
  for(Group g:groups)for(String id:g.tabs)if(!id.equals(g.selected)){
   g.tabs.remove(id);groups.add(new Group(id));equal();return true;
  }
  return false;
 }
 static boolean writable(String expected,String actual,boolean live,boolean readonly,String turn,String status){
  return !expected.isEmpty()&&expected.equals(actual)&&live&&!readonly&&!turn.isEmpty()&&
   ("idle".equals(status)||"input".equals(status)||"approval".equals(status));
 }
 static boolean matches(String turn,String kind,String current,String requested,String key){
  return !turn.isEmpty()&&turn.equals(requested)&&!key.isEmpty()&&kind.equals(current);
 }
}
