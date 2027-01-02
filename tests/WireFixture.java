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
  JSONObject result=obj("status","completed","unread",true);
  check(TaskScope.unread(result),"completed unread");
  for(String activity:new String[]{"running","approval","input","unknown"})
   check(!TaskScope.unread(result.put("activity",activity)),"hide stale unread "+activity);
  result.put("activity","idle");
  for(String status:new String[]{"inProgress","failed","interrupted"})
   check(!TaskScope.unread(result.put("status",status)),"hide stale unread "+status);
  check(!TaskScope.unread(result.put("status","completed").put("unread",false)),"completed read");
  check(!TaskScope.unread(result.put("unread",true).put("queued",1)),"queued unread");
  JSONArray states=new JSONArray().put(obj("activity","approval")).put(obj("activity","input"))
   .put(obj("activity","running")).put(obj("queued",1)).put(obj("queueIssue","paused"))
   .put(obj("activity","running","folder","archive")).put(obj("status","completed","unread",true,"archived",true));
  TaskFeed grouped=new TaskFeed(states,"",System.currentTimeMillis());
  check(grouped.waiting.size()==3&&grouped.active.size()==2&&grouped.done.isEmpty(),"grouping and archives");
  long now=1800000000000L;
  JSONArray draftRows=new JSONArray()
   .put(obj("id","old","project","Alpha","status","completed","finished",now-2*TaskFeed.DAY,"recencyAt",1))
   .put(obj("id","live","project","Beta","activity","running","recencyAt",2))
   .put(obj("id","none","project","Alpha","activity","approval"))
   .put(obj("id","hidden","archived",true));
  check(TaskFeed.result(draftRows.getJSONObject(0)),"recent retains old completion");
  for(String status:new String[]{"completed","failed","interrupted"}){
   check(TaskFeed.result(obj("status",status)),"result "+status);
   for(JSONObject live:new JSONObject[]{obj("queued",1),obj("activity","input"),obj("activity","running"),obj("queueIssue","paused")})
    check(!TaskFeed.result(live.put("status",status)),"active state supersedes "+status);
  }
  check(!TaskFeed.result(obj("status","unknown")),"unknown is not a result");
  TaskFeed drafts=new TaskFeed(draftRows,"",now,id->!id.equals("none"));
  check(drafts.drafts.size()==2&&drafts.drafts.get(0).optString("id").equals("live"),"draft order, archived and empty");
  check(drafts.active.size()==1&&drafts.waiting.size()==1&&drafts.done.isEmpty(),"drafts preserve task groups");
  check(new TaskFeed(draftRows,"alpha",now,id->id.equals("old")).drafts.size()==1,"old draft remains searchable");
  JSONArray tasks=new JSONArray();
  for(int n=0;n<9;n++)tasks.put(obj("id","r"+n,"status","completed","finished",now-1000*(9-n),"recencyAt",now-1000*n));
  tasks.put(obj("status","completed","finished",now-TaskFeed.DAY));
  tasks.put(obj("id","old","status","completed","finished",(now-TaskFeed.DAY*2)/1000,"unread",true));
  tasks.put(obj("activity","approval")).put(obj("activity","input")).put(obj("queued",1));
  tasks.put(obj("queueIssue","paused")).put(obj("activity","running")).put(obj("activity","running","archived",true));
  TaskFeed feed=new TaskFeed(tasks,"",now);
  check(feed.waiting.size()==3&&feed.active.size()==2,"group once, exclude archives");
  check(feed.results(false).size()==6&&feed.results(false).get(5).optBoolean("unread"),"five read plus old unread");
  check(feed.results(true).size()==10&&feed.results(true).get(0).optString("id").equals("r0"),"24 hours and newest first");
  JSONArray mixed=new JSONArray();
  for(String state:new String[]{"approval","running","idle"})
   for(String id:new String[]{"c","b","a"})
    mixed.put(obj("id",id,"activity",state,"status","completed","finished",now,"started",id.equals("c")?1:2,
      "recencyAt",100,"createdAt",id.equals("c")?1:2));
  TaskFeed ordered=new TaskFeed(mixed,"",now);
  for(List<JSONObject> group:Arrays.asList(ordered.waiting,ordered.active,ordered.done))
   check(group.size()==3&&group.get(0).optString("id").equals("a")&&group.get(2).optString("id").equals("c"),"stable task order");
  tasks.getJSONObject(0).put("unread",true);
  check(new TaskFeed(tasks,"",now).results(false).size()==7,"unread outside limit");
  tasks.getJSONObject(0).put("unread",false);
  check(new TaskFeed(tasks,"",now).results(false).get(0).optString("id").equals("r0"),"other device read retains recent result");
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
