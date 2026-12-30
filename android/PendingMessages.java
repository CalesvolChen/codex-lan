package lan.codex.mobile;

import java.util.ArrayList;
import java.util.Iterator;

// Receipts arrive independently of history. Match each new history row once,
// including when two identical messages are sent before the next refresh.
final class PendingMessages {
 static final class Entry{
  final String text;
  final int attachments;
  final String original;
  boolean delivered;
  long after;
  Entry(String text,int attachments,long after){
   this.text=text.trim().replace("\r\n","\n").replaceAll("【(?:技能|插件)·([^】\\r\\n]{1,160})】","\\$$1");
   this.attachments=attachments;this.after=after;this.original=text;
  }
  boolean matches(String value){
   String s=value.trim().replace("\r\n","\n");
   if(s.equals(text))return true;
   if(attachments==0)return false;
   s=s.replaceAll("(?m)^〔图片〕\\s*$","").replaceAll("(?m)^\\[附件 [^\\r\\n]+?\\]\\([^\\r\\n]+\\)$","").trim();
   return s.equals(text)||!text.isEmpty()&&s.endsWith("\n"+text);
  }
 }
 final ArrayList<Entry> entries=new ArrayList<>();
 Entry add(String text,int count,long after){
  Entry e=new Entry(text,count,after);entries.add(e);return e;
 }
 Entry confirm(long pos,String value){
  Entry match=null;
  for(Iterator<Entry> it=entries.iterator();it.hasNext();){
   Entry e=it.next();
   if(pos<=e.after)continue;
   e.after=pos;
   if(match==null&&e.matches(value)){match=e;it.remove();}
  }
  return match;
 }
}
