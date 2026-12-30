package lan.codex.mobile;

// Desktop previews can end partway through a directive. Keep only the readable prefix.
final class PanelText {
 static String summary(String text){
  int end=text.length();
  for(String tag:new String[]{"<heartbeat><automation_id>","<heartbeat automation-id=","::inbox-item{"}){
   int i=text.indexOf(tag);
   if(i>=0)end=Math.min(end,i);
  }
  return text.substring(0,end).trim();
 }
 static String excerpt(String text,String term){
  if(term.isEmpty())return text;
  for(int i=0;i+term.length()<=text.length();i++){
   if(!text.regionMatches(true,i,term,0,term.length()))continue;
   if(i<=12)return text;
   int start=i-10;
   if(Character.isLowSurrogate(text.charAt(start)))start--;
   return "…"+text.substring(start);
  }
  return text;
 }
}
