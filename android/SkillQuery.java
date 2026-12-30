package lan.codex.mobile;
import java.util.*;

final class SkillQuery {
 // Older desktop services only return the identifier.
 static String label(String name){
  StringBuilder out=new StringBuilder();
  for(String word:name.substring(name.lastIndexOf(':')+1).split("[-_]+")){
   if(word.isEmpty())continue;
   if(out.length()>0)out.append(' ');
   if(out.length()>0&&Arrays.asList("with","of","the","for","to","in","and").contains(word))out.append(word);
   else out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
  }
  return out.length()==0?name:out.toString();
 }
 static boolean part(char c){
  return Character.isLetterOrDigit(c)||"._:-/".indexOf(c)>=0;
 }
 static int start(CharSequence s,int pos){
  if(pos<1||pos>s.length())return -1;
  int i=pos;
  while(i>0&&part(s.charAt(i-1))&&pos-i<=160)i--;
  if(i==0||s.charAt(i-1)!='$'||pos-i>160)return -1;
  if(i>1){
   char prev=s.charAt(i-2);
   if(prev=='$'||prev=='\\'||prev=='_'||prev<128&&Character.isLetterOrDigit(prev))return -1;
  }
  if(pos>i&&Character.isDigit(s.charAt(i)))return -1;
  return i-1;
 }
 static int rank(String name,String q){
  String n=name.toLowerCase(Locale.ROOT);
  if(n.equals(q))return 0;
  if(n.startsWith(q))return 1;
  StringBuilder initials=new StringBuilder();
  for(String p:n.split("[^\\p{L}\\p{N}]+"))if(!p.isEmpty())initials.append(p.charAt(0));
  if(initials.toString().equals(q))return 2;
  if(initials.toString().startsWith(q))return 3;
  if(n.contains(q))return 4;
  int j=0;
  for(int i=0;i<n.length()&&j<q.length();i++)if(n.charAt(i)==q.charAt(j))j++;
  return j==q.length()?5:6;
 }
 static List<String> matches(Collection<String> names,String query){
  String q=query.toLowerCase(Locale.ROOT);
  Map<String,Integer> scores=new HashMap<>();
  for(String n:names){
   int score=rank(n,q);
   if(score<6)scores.put(n,score);
  }
  List<String> out=new ArrayList<>(scores.keySet());
  out.sort(Comparator.<String>comparingInt(scores::get).thenComparing(String.CASE_INSENSITIVE_ORDER).thenComparing(Comparator.naturalOrder()));
  return out;
 }
}
