package lan.codex.mobile;
import java.io.*;
import java.util.*;
import org.json.*;
import static lan.codex.mobile.TransferWire.*;

final class Link {
 interface Progress {void update(int p);}
 Progress progress;
 byte[] source=new byte[1280123];
 int offset,reads;
 boolean corrupt;
 JSONObject post(String path,JSONObject b)throws Exception{
  if(path.equals("/chunk")){
   if(b.has("data")){
    byte[] data=Base64.getUrlDecoder().decode(b.getString("data"));
    if(offset!=b.getInt("offset")||!Arrays.equals(data,Arrays.copyOfRange(source,offset,offset+data.length)))throw new IOException();
    offset+=data.length;
   }
   return obj("offset",offset);
  }
  int pos=b.getInt("offset");reads++;
  byte[] data=Arrays.copyOfRange(source,pos,Math.min(source.length,pos+524288));
  return obj("size",source.length,"version","a","check",corrupt?"bad":hash(data),"data",Base64.getEncoder().encodeToString(data));
 }
}
public class WireFixture {
 static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);System.out.println("PASS "+name);}
 public static void main(String[] args)throws Exception{
  check(Changes.reminder("a|input",1,300001,false)&&!Changes.reminder("a|approval",1,300000,false)&&!Changes.reminder("a|approval",1,500001,true),"remind once");
  check("done".equals(Changes.event("a|running","a|done",false))&&Changes.event("a|done","a|done",false).isEmpty(),"catch up and dedup");
  check(Changes.event("","a|done",true).isEmpty(),"no old completions on first connection");
  for(String state:new String[]{"approval","input","running"})
   check(TaskScope.visible(obj("activity",state,"status","inProgress")),state);
  JSONObject result=obj("activity","idle","status","completed","unread",true);
  check(TaskScope.visible(result),"unread completion visible");
  result.put("unread",false);
  check(!TaskScope.visible(result),"read completion removed");
  for(String status:new String[]{"failed","interrupted","unknown"})
   check(!TaskScope.visible(obj("status",status,"unread",true,"queued",1,"queueIssue","paused")),status+" excluded");
  check(TaskScope.matches(obj("activity","approval"),0),"pending approval");
  check(TaskScope.matches(obj("activity","input"),0),"pending input");
  check(TaskScope.matches(obj("queued",1),1),"queued work discoverable");
  check(TaskScope.matches(result,2),"read results in completed filter");
  check(TaskScope.matches(obj("queueIssue","paused"),3),"paused queue in errors");
  for(int filter=0;filter<4;filter++)check(!TaskScope.matches(obj("activity","running","archived",true),filter),"exclude archives");
  check(!TaskScope.visible(obj("activity","running","folder","archive")),"hidden task excluded");
  check(!TaskScope.visible(obj("status","completed","unread",true,"archived",true)),"archived completion excluded");
  Link l=new Link();new Random(7).nextBytes(l.source);l.offset=524288;
  upload(l,obj("size",l.source.length,"digest",hash(l.source)),new ByteArrayInputStream(l.source),new byte[524288],null);
  check(l.offset==l.source.length,"upload resume");
  File f=File.createTempFile("lan-test-",".part");
  try{
   try{download(l,obj(),f,"a",x->{},()->l.reads<1);throw new AssertionError();}
   catch(InterruptedIOException e){check(f.length()==524288,"pause at chunk boundary");}
   download(l,obj(),f,"a",x->{},()->true);
   check(Arrays.equals(l.source,java.nio.file.Files.readAllBytes(f.toPath())),"download resume");
   l.corrupt=true;
   try{download(l,obj(),f,"changed",x->{},()->true);throw new AssertionError();}
   catch(IOException e){check(f.length()==0&&"chunk".equals(e.getMessage()),"reject corrupt or outdated part");}
  }finally{java.nio.file.Files.delete(f.toPath());}
 }
}