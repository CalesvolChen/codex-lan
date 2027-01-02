package lan.codex.mobile;

import android.app.LocalActivityManager;
import android.content.Intent;
import org.json.JSONObject;

// Each tablet tab owns a normal Main page. Only the outer activity owns the
// window, device notifications, external activity results and send recovery.
@SuppressWarnings("deprecation")
final class FullChat {
 final LocalActivityManager lifecycle;
 final Main page;
 boolean shown;

 FullChat(Main host,JSONObject row){
  lifecycle=new LocalActivityManager(host,true);
  lifecycle.dispatchCreate(null);
  lifecycle.startActivity("chat",new Intent(host,Main.class).putExtra("chatRow",row.toString()));
  page=(Main)lifecycle.getActivity("chat");
  if(page==null||page.host!=host||!page.thread.equals(row.optString("id")))
   throw new IllegalStateException("Cannot attach chat");
 }
 static void create(Main page,Main host){
  try{
   JSONObject row=new JSONObject(page.getIntent().getStringExtra("chatRow"));
   if(page.prefs!=host.prefs||host.link==null||host.ws.locked)throw new IllegalStateException();
   page.link=new Link(host.link.base,host.link.pin);
   page.link.token=host.link.token;
   page.projectName=row.optString("project");
   sync(page,host);
   String id=row.optString("id");
   Composer.Extras extras=host.extras.remove(id);
   if(extras!=null)page.extras.put(id,extras);
   page.chat(row);
  }catch(Exception error){throw new IllegalStateException("Cannot open tab",error);}
 }
 static void sync(Main page,Main host){
  page.list=host.list;page.projectRows=host.projectRows;page.hasSnapshot=host.hasSnapshot;
  page.projectAdmin=host.projectAdmin;page.restricted=host.restricted;
  page.deck.expanded=host.deck.expanded;
 }
 void show(boolean visible){
  if(visible)sync(page,page.host);
  if(shown==visible)return;
  shown=visible;
  if(visible)lifecycle.dispatchResume();
  else lifecycle.dispatchPause(false);
 }
 void destroy(){
  show(false);
  if(page.composer!=null&&!page.sending)page.composer.stash();
  page.host.extras.putAll(page.extras);page.extras.clear();
  ChatDeck.detach(page.frame);
  lifecycle.dispatchDestroy(true);
 }
 // Android may return a picker or permission after the tab was closed or
 // reused. Never fall through to the currently focused editor in that case.
 static final class Result {
  final Main owner;
  final int version,code;
  final String id;
  Result(Main page,int request){
   owner=page;version=page.version;id=page.thread;code=request;
  }
  boolean valid(Main host){
   return !owner.isDestroyed()&&owner.version==version&&owner.thread.equals(id)
    &&owner.prefs==host.prefs&&host.prefs==Workspace.current(host)
    &&(owner==host||host.deck.page(id)==owner);
  }
 }
}
