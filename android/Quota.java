package lan.codex.mobile;

import android.os.SystemClock;
import java.util.ArrayList;
import java.util.function.BiConsumer;
import org.json.JSONObject;

// In-memory only. A drawer and a detail sheet can share one account read.
final class Quota {
 private final Main a;
 private Link owner;
 private long updated;
 private JSONObject snapshot;
 private final ArrayList<BiConsumer<JSONObject,String>> pending=new ArrayList<>();
 Quota(Main main){a=main;}

 JSONObject current(){
  return !a.ws.locked&&owner==a.link&&SystemClock.elapsedRealtime()-updated<60000?snapshot:null;
 }
 void read(boolean force,BiConsumer<JSONObject,String> done){
  Link link=a.link;
  if(link==null||a.ws.locked||!a.resumed)return;
  if(owner!=link){
   owner=link;snapshot=null;pending.clear();
  }
  JSONObject recent=current();
  if(!force&&recent!=null){done.accept(recent,null);return;}
  pending.add(done);
  if(pending.size()>1)return;
  new Thread(()->{
   try{
    JSONObject data=link.post("/quota",new JSONObject());
    a.h.post(()->complete(link,data,null));
   }catch(Exception e){
    String error="HTTP412".equals(e.getMessage())?"请核对电脑端登录的 Codex 账号":
      "HTTP404".equals(e.getMessage())?"请更新电脑端 Codex LAN 后重试":"暂时无法读取额度，请检查电脑连接后刷新";
    a.h.post(()->complete(link,null,error));
   }
  },"LanQuota").start();
 }
 private void complete(Link link,JSONObject data,String error){
  if(owner!=link)return;
  ArrayList<BiConsumer<JSONObject,String>> callbacks=new ArrayList<>(pending);pending.clear();
  snapshot=link==a.link&&!a.ws.locked?data:null;updated=SystemClock.elapsedRealtime();
  if(a.isDestroyed())return;
  for(BiConsumer<JSONObject,String> done:callbacks)done.accept(snapshot,error);
 }
}
