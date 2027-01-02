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
 float splitRatio=.5f;
 void equal(){
  for(Group g:groups)g.weight=1;
  if(adjustable()){
   groups.get(0).weight=2*splitRatio;
   groups.get(1).weight=2-groups.get(0).weight;
  }
 }
 boolean adjustable(){return groups.size()==2;}
 static int clampWidth(int proposed,int total,int minimum){
  int min=Math.min(total/2,minimum);
  return Math.max(min,Math.min(total-min,proposed));
 }
 boolean resize(Group left,Group right,int width,int total){
  if(!adjustable()||groups.get(0)!=left||groups.get(1)!=right||width<=0||width>=total)return false;
  splitRatio=(float)width/total;equal();
  return true;
 }
 void remove(String id){
  Group g=owner(id);if(g==null)return;
  temporary.remove(id);
  int index=g.tabs.indexOf(id);g.tabs.remove(index);
  if(g.tabs.isEmpty()){groups.remove(g);equal();}
  else if(id.equals(g.selected))g.selected=g.tabs.get(Math.max(0,index-1));
 }
 boolean canSplit(String id,Group target,int limit){
  return groups.size()<limit&&groups.contains(target)&&(owner(id)!=target||target.tabs.size()>1);
 }
 // The target is a group, not an index. Removing the source may shift it.
 boolean place(String id,Group target,int edge,int limit){
  if(id.isEmpty()||!groups.contains(target)||edge!=0&&!canSplit(id,target,limit))return false;
  if(edge==0&&owner(id)==target){target.selected=id;return true;}
  boolean temp=temporary.contains(id);
  remove(id);
  if(edge==0)target.selectNew(id);
  else{groups.add(groups.indexOf(target)+(edge>0?1:0),new Group(id));equal();}
  if(temp)temporary.add(id);
  return true;
 }
 static final float EDGE=.22f;
 static int edge(float x,float y,float width,float header){
  return y<header?0:x<width*EDGE?-1:x>width*(1-EDGE)?1:0;
 }
 void merge(int count){
  while(groups.size()>count){
   Group last=groups.remove(groups.size()-1);
   groups.get(count-1).tabs.addAll(last.tabs);
  }
  equal();
 }
 static boolean writable(String expected,String actual,boolean live,boolean readonly,String turn,String status){
  return !expected.isEmpty()&&expected.equals(actual)&&live&&!readonly&&!turn.isEmpty()&&
   ("idle".equals(status)||"input".equals(status)||"approval".equals(status));
 }
 static boolean matches(String turn,String kind,String current,String requested,String key){
  return !turn.isEmpty()&&turn.equals(requested)&&!key.isEmpty()&&kind.equals(current);
 }
}
