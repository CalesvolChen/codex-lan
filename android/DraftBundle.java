package lan.codex.mobile;
import android.net.Uri;
import java.io.File;
import java.util.ArrayList;
import org.json.*;
import static lan.codex.mobile.Workspace.obj;

// Explicit snapshot. Automatic text sync must never start uploading local files.
final class DraftBundle {
 final Main a;
 final String id,text,quote;
 final Link link;
 final Composer composer;
 final ArrayList<Composer.Part> parts;
 DraftBundle(Main page){
  a=page;link=a.link;id=a.thread;composer=a.composer;
  text=a.editor.getText().toString();quote=a.studio.reference;
  parts=new ArrayList<>(composer.files);
 }
 boolean current(){
  return a.resumed&&!a.ws.locked&&a.link==link&&id.equals(a.thread)&&a.composer==composer
   &&!a.mobile.readonly&&!a.sending&&!composer.queueing&&a.handoff.ready();
 }
 boolean unchanged(){
  return current()&&text.contentEquals(a.editor.getText())&&quote.equals(a.studio.reference)&&parts.equals(composer.files);
 }
 JSONObject request(String op,long rev){return obj("id",id,"bundle",op,"rev",rev);}
 void open(){
  if(!current())return;
  a.ws.api("/handoff",request("read",0),r->{
   if(!unchanged())return;
   if(!r.has("rev")){a.toast("请先更新电脑服务");return;}
   long rev=r.optLong("rev");JSONArray files=r.optJSONArray("files");
   String info=files==null?"电脑暂无完整草稿":"电脑已保存 "+r.optString("draft").length()+" 字、"+files.length()+" 个附件"+(r.optString("quote").isEmpty()?"":"和引用");
   Prompt menu=new Prompt(a);
   menu.setTitle("完整草稿").setMessage(info+"。保存会替换电脑快照，取回会替换当前输入。");
   if(!parts.isEmpty()||!text.isEmpty()||!quote.isEmpty())menu.setPositiveButton("保存到电脑",(d,i)->transfer(r,false));
   if(files!=null){
    menu.setNeutralButton("取回草稿",(d,i)->transfer(r,true));
    menu.setNegativeButton("清除快照",(d,i)->a.ws.confirm("确认清除电脑上的完整草稿快照？",()->{
     if(current())a.ws.api("/handoff",request("clear",rev),ok->a.toast("已清除快照"));
    }));
   }
   menu.show();
  });
 }
 void transfer(JSONObject snapshot,boolean restore){
  if(!unchanged())return;
  long rev=snapshot.optLong("rev");
  a.io.execute(()->{
   ArrayList<Composer.Part> incoming=new ArrayList<>();
   try{
    if(restore){
     JSONArray files=snapshot.getJSONArray("files");
     for(int i=0;i<files.length();i++){
      JSONObject meta=files.getJSONObject(i);
      File tmp=File.createTempFile("draft-",".part",a.getCacheDir());
      Composer.Part p=new Composer.Part(Uri.fromFile(tmp),meta.getString("name"),meta.getBoolean("image"));
      p.cameraFile=tmp;incoming.add(p);
      TransferWire.download(link,request("part",rev).put("index",i),tmp,"",tag->{},()->a.link==link,"/handoff");
     }
     if(link.post("/handoff",request("read",0)).getLong("rev")!=rev)throw new java.io.IOException();
    }else{
     JSONArray files=Transfers.upload(a,link,parts,id);
     link.post("/handoff",request("save",rev).put("draft",text).put("quote",quote).put("files",files)).getLong("rev");
    }
    a.h.post(()->{
     if(!unchanged()){
      incoming.forEach(Composer.Part::discard);
      if(current())a.toast("输入已改变，已保留本机内容");
      return;
     }
     if(restore){
      parts.forEach(Composer.Part::discard);composer.files.clear();composer.files.addAll(incoming);
      a.studio.quote(snapshot.optString("quote"));a.editor.setText(snapshot.optString("draft"));
      a.editor.setSelection(a.editor.length());composer.render();a.save();
     }
     a.toast(restore?"已取回完整草稿":"已保存完整草稿");
    });
   }catch(Exception e){
    incoming.forEach(Composer.Part::discard);
    a.h.post(()->{if(current())a.toast("传输失败或快照已变化，请重新打开核对");});
   }
  });
 }
}
