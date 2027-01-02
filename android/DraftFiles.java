package lan.codex.mobile;

import android.content.SharedPreferences;
import android.net.Uri;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

// The per-computer preferences own the manifest. Each immutable payload has a
// random name independent of the provider's filename and of the conversation.
final class DraftFiles {
 private static final String PREFIX="draftFiles:";
 private static final ExecutorService writer=Executors.newSingleThreadExecutor();
 private static final Map<String,Composer.Part> pending=new ConcurrentHashMap<>();
 private static File file(Main a,String token){
  return new File(a.getNoBackupFilesDir(),"draft-"+UUID.fromString(token));
 }
 static boolean has(Main a,String id){return a.prefs.contains(PREFIX+id);}
 static boolean marked(Main a,String id){
  if(id==null||id.isEmpty())return false;
  if(id.equals(a.thread)&&a.composer!=null&&"chat".equals(a.screen))
   return !a.composer.files.isEmpty()||!(a.questions!=null&&a.questions.draft!=null?
    a.questions.draft:a.editor.getText().toString()).trim().isEmpty();
  return has(a,id)||!a.ws.get("draft"+id).trim().isEmpty();
 }
 private static JSONArray read(SharedPreferences prefs,String id){
  try{return new JSONArray(prefs.getString(PREFIX+id,"[]"));}
  catch(JSONException bad){return new JSONArray();}
 }
 private static void copy(Main a,Composer.Part part){
  String token=part.sendId;
  File target=file(a,token),temp=new File(target+".tmp");
  Composer.Part source=new Composer.Part(part.uri,part.name,part.image);
  source.bytes=part.bytes;
  pending.put(token,source);
  writer.execute(()->{
   try{
    try(InputStream in=Transfers.open(a,source);FileOutputStream out=new FileOutputStream(temp)){
     byte[] buf=new byte[65536];long total=0;
     for(int n;(n=in.read(buf))!=-1;){
      if(total%8388608==0&&temp.getUsableSpace()<33554432L+n)throw new IOException();
      out.write(buf,0,n);total+=n;
     }
     if(total==0&&source.image)throw new IOException();
     out.getFD().sync();
    }
    if(!temp.renameTo(target))throw new IOException();
   }catch(Exception error){
    temp.delete();
    a.h.post(()->{if(!a.isDestroyed()&&part.sendId.equals(token))
     a.toast("附件未能保存到本机，退出后可能无法恢复");});
   }finally{pending.remove(token);}
  });
 }
 static void save(Composer c){
  Main a=c.a;
  SharedPreferences prefs=a.prefs;
  JSONArray old=read(prefs,c.id),next=new JSONArray();
  Set<String> removed=new HashSet<>();
  for(int i=0;i<old.length();i++)removed.add(old.optJSONObject(i).optString("token"));
  for(Composer.Part p:c.files){
   if(!removed.remove(p.sendId))copy(a,p);
   next.put(Workspace.obj("token",p.sendId,"name",p.name,"image",p.image,"video",p.video));
  }
  if(next.length()==0)prefs.edit().remove(PREFIX+c.id).apply();
  else prefs.edit().putString(PREFIX+c.id,next.toString()).apply();
  for(String token:removed)delete(a,token);
 }
 private static void delete(Main a,String token){
  try{
   File f=file(a,token);
   writer.execute(()->{f.delete();new File(f+".tmp").delete();});
  }catch(IllegalArgumentException ignored){}
 }
 static void restore(Composer c){
  Main a=c.a;
  JSONArray list=read(a.prefs,c.id);
  for(int i=0;i<list.length();i++){
   try{
    JSONObject item=list.getJSONObject(i);
    String token=item.getString("token");
    File f=file(a,token);
    Composer.Part source=pending.get(token);
    if(source==null&&!f.isFile())continue;
    Composer.Part p=new Composer.Part(source==null?Uri.fromFile(f):source.uri,item.getString("name"),item.getBoolean("image"));
    p.video=!p.image&&item.optBoolean("video",p.video);
    p.sendId=token;
    if(source!=null)p.bytes=source.bytes;
    c.files.add(p);
   }catch(Exception ignored){}
  }
  if(c.files.size()!=list.length())a.toast("部分草稿附件无法恢复，请重新添加");
  if(list.length()>0)c.render();
 }
 static void delivered(Main a,SharedPreferences prefs,String id,String fingerprint){
  JSONArray list=read(prefs,id);
  if(list.length()==0)return;
  StringBuilder ids=new StringBuilder();
  for(int i=0;i<list.length();i++)ids.append(list.optJSONObject(i).optString("token")).append(',');
  if(!SendRecovery.digest(ids.toString()).equals(fingerprint))return;
  prefs.edit().remove(PREFIX+id).apply();
  for(int i=0;i<list.length();i++)delete(a,list.optJSONObject(i).optString("token"));
 }
 static void forget(Main a){
  for(String key:a.prefs.getAll().keySet())if(key.startsWith(PREFIX)){
   JSONArray list=read(a.prefs,key.substring(PREFIX.length()));
   for(int i=0;i<list.length();i++)delete(a,list.optJSONObject(i).optString("token"));
  }
 }
 static void move(Main a,String to){
  String from=PREFIX+a.thread;
  if(a.prefs.contains(from))a.prefs.edit().putString(PREFIX+to,a.ws.get(from)).remove(from).apply();
 }
}
