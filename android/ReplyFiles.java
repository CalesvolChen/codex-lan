package lan.codex.mobile;

import java.util.*;
import org.commonmark.node.*;

// Only bind destinations to indices already granted by the desktop for this message.
final class ReplyFiles {
 final List<String> names=new ArrayList<>(),sources=new ArrayList<>();
 final Set<Integer> used=new HashSet<>();
 static String path(String s){
  if(s.startsWith("<")&&s.endsWith(">"))s=s.substring(1,s.length()-1);
  return s.replace('\\','/').replaceFirst("^/([A-Za-z]:/)","$1");
 }
 void add(String name,String source){names.add(name);sources.add(path(source));}
 int resolve(Node n){
  boolean image=n instanceof Image;
  if(!image&&!(n instanceof org.commonmark.node.Link))return -1;
  String dest=path(image?((Image)n).getDestination():((org.commonmark.node.Link)n).getDestination());
  boolean drive=dest.matches("^[a-zA-Z]:/.*");
  if(dest.isEmpty()||dest.startsWith("//")||(!drive&&dest.matches("(?i)^[a-z][a-z0-9+.-]+:.*")))return -1;
  String leaf=dest.substring(dest.lastIndexOf('/')+1);
  int fallback=-1;
  for(int i=0;i<names.size();i++){
   if(used.contains(i))continue;
   String name=names.get(i),src=sources.get(i);
   boolean photo=name.toLowerCase(Locale.ROOT).matches(".*[.](png|jpe?g|gif|webp|bmp|tiff?|avif|heic)");
   if(image&&!photo||name.toLowerCase(Locale.ROOT).matches(".*[.](mp4|mov|webm|m4v)"))continue;
   if(src.equals(dest))return i;
   // Older desktops sometimes send only a basename. Avoid ambiguous matches.
   if(image&&!drive&&src.isEmpty()&&leaf.equals(name))fallback=fallback==-1?i:-2;
  }
  return fallback<0?-1:fallback;
 }
}
