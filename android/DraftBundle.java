package lan.codex.mobile;
import android.net.Uri;
import java.io.File;
import java.util.ArrayList;
import org.json.*;
import static lan.codex.mobile.Workspace.obj;

// Per conversation opt-in. The old text-only setting never grants attachment access.
final class DraftBundle {
 final Main a;
 final String id,text,quote,key,fingerprint,files;
 final Link link;
 final Composer composer;
 final ArrayList<Composer.Part> parts;
 final Handoff h;
 DraftBundle(Main page){
  a=page;link=a.link;id=a.thread;composer=a.composer;h=a.handoff;
  text=a.editor.getText().toString();quote=a.studio.reference;
  parts=new ArrayList<>(composer.files);
  key="bundle:"+id;files=SendRecovery.files(parts);
  fingerprint=SendRecovery.digest(new JSONArray().put(text).put(quote).put(files).toString());
 }
 boolean current(){
  return a.resumed&&!a.ws.locked&&a.link==link&&id.equals(a.thread)&&a.composer==composer
   &&!a.mobile.readonly&&!a.sending&&!composer.queueing&&h.ready()&&!h.composing()&&!a.prefs.contains("check:"+id);
 }
 boolean unchanged(){
  return current()&&text.contentEquals(a.editor.getText())&&quote.equals(a.studio.reference)&&parts.equals(composer.files);
 }
 JSONObject request(String op,long rev){return obj("id",id,"bundle",op,"rev",rev);}
 boolean empty(){return parts.isEmpty()&&text.isEmpty()&&quote.isEmpty();}
 void settings(){
  if(!unchanged())return;
  if(!h.full()){
   a.ws.confirm("为本会话自动同步文字、引用和附件？内容将上传到配对电脑，其他获开发权限的设备也可取回。此会话改用完整草稿，不再单独同步输入框文字。",()->{
    if(!unchanged())return;
    if(h.busy==a.version){a.toast("文字正在同步，请稍后重试");return;}
    a.prefs.edit().putBoolean(key,true).apply();h.extrasChanged();
   });
  }else if(a.prefs.contains(key+":conflict"))read(true);
  else new Prompt(a).setTitle("完整草稿同步").setMessage("在本机停止同步会保留电脑上的草稿。")
    .setNegativeButton("取消",null).setPositiveButton("停止同步",(d,i)->stop())
    .setNeutralButton("清除电脑草稿",(d,i)->a.ws.confirm("清除已同步的完整草稿并停止本机同步？保留本机输入。",()->{
     if(!unchanged())return;
     a.ws.api("/handoff",request("clear",a.prefs.getLong(key+":rev",0)),r->{if(current())stop();});
    })).show();
 }
 void stop(){
  if(!current())return;
  a.prefs.edit().remove(key).remove(key+":conflict").remove(key+":rev").remove(key+":base").remove(key+":files").remove(key+":quote").apply();
  h.bundleBusy=null;h.bundleScheduled=false;a.h.removeCallbacks(h.bundleLater);
  a.toast("已停止本会话的完整草稿同步");
 }
 void read(boolean resolve){
  if(!unchanged()||!h.full()||h.bundleBusy!=null)return;
  h.bundleBusy=this;
  a.ws.api("/handoff",request("read",0),r->{
   finish();
   if(!unchanged()||!h.full()||!r.has("rev"))return;
   long rev=r.optLong("rev"),base=a.prefs.getLong(key+":rev",-1);
   boolean remote=r.has("files"),changed=!fingerprint.equals(a.ws.get(key+":base"));
   if(resolve){
    String summary=remote?r.optString("draft").length()+" 字，"+r.optJSONArray("files").length()+" 个附件"+(r.optString("quote").isEmpty()?"":"，含引用"):"空";
    new Prompt(a).setTitle("两端草稿不同").setMessage("电脑草稿："+summary+"。选择一侧会替换另一侧的完整内容。")
     .setPositiveButton("采用电脑版",(d,i)->transfer(r,true))
     .setNeutralButton("保留本机版",(d,i)->transfer(r,false))
     .setNegativeButton("停止同步",(d,i)->stop()).show();
   }else if(base<0&&!remote&&empty())mark(rev);
   else if(base<0&&remote&&!empty()||base>=0&&rev!=base&&changed){
    a.ws.put(key+":conflict","1");a.toast("完整草稿有冲突，请在草稿历史中选择");
   }else if(base<0||rev!=base||changed)transfer(r,base<0?remote:rev!=base);
   else h.bundleFailed=false;
  },()->{finish();if(current()&&h.full())h.bundleFailed=true;},true);
 }
 void mark(long rev){
  a.prefs.edit().putLong(key+":rev",rev).putString(key+":base",fingerprint).putString(key+":files",files).putString(key+":quote",quote).remove(key+":conflict").apply();
 }
 void finish(){if(h.bundleBusy==this)h.bundleBusy=null;}
 void transfer(JSONObject snapshot,boolean restore){
  if(!unchanged()||!h.full()||h.bundleBusy!=null)return;
  h.bundleBusy=this;
  long rev=snapshot.optLong("rev");
  boolean reuse=rev==a.prefs.getLong(key+":rev",-1)&&files.equals(a.ws.get(key+":files"))&&snapshot.has("files");
  a.io.execute(()->{
   ArrayList<Composer.Part> incoming=new ArrayList<>();
   try{
    long result=rev;
    if(restore){
     JSONArray manifest=snapshot.optJSONArray("files");
     for(int i=0;manifest!=null&&i<manifest.length();i++){
      JSONObject meta=manifest.getJSONObject(i);
      File tmp=File.createTempFile("draft-",".part",a.getCacheDir());
      Composer.Part p=new Composer.Part(Uri.fromFile(tmp),meta.getString("name"),meta.getBoolean("image"));
      p.cameraFile=tmp;incoming.add(p);
      TransferWire.download(link,request("part",rev).put("index",i),tmp,"",tag->{},()->a.link==link&&h.bundleBusy==this,"/handoff");
     }
     if(link.post("/handoff",request("read",0)).getLong("rev")!=rev)throw new java.io.IOException();
    }else{
     JSONObject req=request(empty()?"clear":"save",rev).put("draft",text).put("quote",quote);
     if(!empty()){
      if(reuse)req.put("reuse",true);
      else{
       JSONArray manifest=new JSONArray();
       for(Composer.Part p:parts)manifest.put(p.name);
       if(parts.size()>0)link.post("/handoff",request("check",rev).put("names",manifest)).getBoolean("ok");
       req.put("files",Transfers.upload(a,link,parts,id));
      }
     }
     if(h.bundleBusy!=this||a.link!=link)throw new java.io.IOException();
     result=link.post("/handoff",req).getLong("rev");
    }
    long saved=result;
    a.h.post(()->{
     if(h.bundleBusy!=this){incoming.forEach(Composer.Part::discard);return;}
     finish();
     if(!restore&&a.link==link&&a.prefs.getBoolean(key,false))mark(saved);
     if(!unchanged()||!h.full()){incoming.forEach(Composer.Part::discard);return;}
     if(restore){
      h.archive(id,text);h.applying=true;
      try{
       parts.forEach(Composer.Part::discard);composer.files.clear();composer.files.addAll(incoming);
       a.studio.quote(snapshot.optString("quote"));a.editor.setText(snapshot.optString("draft"));
       a.editor.setSelection(a.editor.length());composer.render();a.save();
       new DraftBundle(a).mark(saved);
      }finally{h.applying=false;}
      a.studio.ack("已同步完整草稿");
     }
     h.bundleFailed=false;
    });
   }catch(Exception e){
    incoming.forEach(Composer.Part::discard);
    a.h.post(()->{finish();if(current()&&h.full()&&!h.bundleFailed){h.bundleFailed=true;a.toast("完整草稿未同步，已保留本机内容，请检查连接和附件");}});
   }
  });
 }
}
