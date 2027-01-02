package lan.codex.mobile;

import android.content.SharedPreferences;
import org.json.JSONObject;
import java.util.*;

final class SendRecovery {
 final Main a;
 boolean checking;
 final Runnable poll=this::scan;
 SendRecovery(Main a){this.a=a;}
 static String digest(String text){
  try{return android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256")
    .digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)),2);}
  catch(Exception impossible){throw new AssertionError(impossible);}
 }
 static void created(SharedPreferences prefs,SharedPreferences.Editor edit,String id,JSONObject reply){
  String key=reply.optString("id");
  if(!id.equals("new:")||key.isEmpty())return;
  edit.putBoolean("quiet:"+key,prefs.getBoolean("quiet:"+id,false))
      .putLong("warned:"+key,prefs.getLong("warned:"+id,0))
      .remove("quiet:"+id).remove("warned:"+id);
 }
 void scan(){
  if(a.host!=null){a.host.delivery.scan();return;}
  if(a.resumed)QuickRecovery.resume(a.prefs);
  a.h.removeCallbacks(poll);
  if(!a.resumed||checking||a.link==null||a.isDestroyed())return;
  SharedPreferences prefs=a.prefs;
  Map<String,String> ids=new HashMap<>();
  for(String key:prefs.getAll().keySet())if(key.startsWith("check:"))ids.put(key.substring(6),prefs.getString(key,""));
  if(ids.isEmpty())return;
  if(a.sending||a.ws.locked){a.h.postDelayed(poll,2000);return;}
  checking=true;
  Link link=a.link;
  a.reads.execute(()->{
   long next=60000;
   for(String id:ids.keySet()){
    String ticket=ids.get(id);
    if(ticket.isEmpty())continue;
    JSONObject item;
    try{item=new JSONObject(ticket);item.getString("request");}
    catch(Exception invalid){item=new JSONObject();}
    if(item.has("quick"))continue;
    next=Math.min(next,ReceiptPolicy.delay(System.currentTimeMillis()-item.optLong("at")));
    JSONObject reply=new JSONObject();
    if(item.has("resolved"))reply=item.optJSONObject("resolved");
    else if(item.has("request"))try{
     reply=DeliveryRetry.check((path,payload)->{
      if(path.equals("/send")||path.equals("/create"))android.util.Log.i("LanReceipt","SendRecovery retry after unknown");
      return link.post(path,payload);
     },id,item,()->prefs==Workspace.current(a)&&
       ticket.equals(prefs.getString("check:"+id,""))&&link==a.link&&!a.ws.locked);
    }catch(Exception ignored){}
    JSONObject result=reply,original=item;
    a.h.post(()->{
     if(!a.resumed||a.isDestroyed()||a.ws.locked||prefs!=a.prefs||link!=a.link||
        !ticket.equals(prefs.getString("check:"+id,"")))return;
     Main owner=a.deck.page(id);
     (owner==null?this:owner.delivery).settle(id,original,result);
    });
   }
   long delay=next;
   a.h.post(()->{checking=false;if(a.resumed)a.h.postDelayed(poll,delay);});
  });
 }
 void settle(String id,JSONObject item,JSONObject reply){
  ReceiptPolicy outcome=ReceiptPolicy.resolve(reply.optString("state"),reply.optString("turn"),
   System.currentTimeMillis()-item.optLong("at"));
  if(outcome==ReceiptPolicy.WAIT)return;
  boolean ok=outcome==ReceiptPolicy.DELIVERED;
  boolean active=id.equals(a.thread)&&"chat".equals(a.screen)&&a.editor!=null;
  SharedPreferences.Editor done=a.prefs.edit().remove("check:"+id).remove("receipt"+id);
  String draft=a.ws.get("draft"+id),hash=item.optString("draftHash");
  boolean same=outcome.clearDraft(hash,digest(draft),active,!active||
   (a.handoff.ready()&&draft.contentEquals(a.editor.getText())&&!a.handoff.composing()));
  if(ok)created(a.prefs,done,id,reply);
  if(same)done.remove("draft"+id).putBoolean("dirty:"+id,true);
  done.apply();
  if(!active){
   if(same)a.deck.delivered(id,hash);
   if(ok&&same){
    DraftFiles.delivered(a,a.prefs,id,item.optString("files"));
    a.clearExtras(id,item.optString("files"),item.optString("outgoingHash"),draft);
   }
   return;
  }
  if(same){
   if(item.optString("outgoingHash").equals(digest(a.studio.text(draft))))a.studio.quote("");
   if(ok&&a.composer!=null)a.composer.mode.sent();
   a.editor.setText("");
  }
  if(ok&&same&&a.composer!=null&&item.optString("files").equals(files(a.composer.files))){
   for(Composer.Part part:a.composer.files)part.discard();
   a.composer.files.clear();a.composer.render();
  }
  String message=ok?"已送达电脑":"未发送，已保留草稿";
  a.status.setText(message);a.studio.ack(message);
  if(ok&&id.startsWith("new:")&&!reply.optString("id").isEmpty()&&same&&a.composer!=null&&a.composer.files.isEmpty()){
   a.chat(Workspace.obj("id",reply.optString("id"),"projectKey",id.equals("new:")?"none":id.substring(4),"title",item.optString("title")));
  }else{a.etag="";a.signal();}
 }
 static String files(List<Composer.Part> parts){
  StringBuilder ids=new StringBuilder();
  for(Composer.Part part:parts)ids.append(part.sendId).append(',');
  return digest(ids.toString());
 }
}
