package lan.codex.mobile;

import android.content.Intent;
import android.view.*;
import android.widget.*;
import android.view.accessibility.AccessibilityManager;
import android.os.Build;
import org.json.*;
import java.util.*;
import static lan.codex.mobile.Main.*;

final class CompletionBanner {
 final Main a;
 static final class Item {
  final JSONObject row;
  final String kind,key;
  final Intent peer;
  Item(JSONObject row,String kind,Intent peer){
   this.row=row;this.kind=kind;this.peer=peer;
   key=(peer==null?"":peer.getStringExtra("profile"))+row.optString("id");
  }
 }
 final Runnable retry=this::next;
 final LinkedHashMap<String,Item> pending=new LinkedHashMap<>();
 final Runnable timeout=this::dismiss;
 View card;
 String showing="";
 CompletionBanner(Main a){this.a=a;}
 static String elapsed(JSONObject row){
  return Changes.elapsed(row.optLong("durationMs",-1),row.optLong("started"),row.optLong("finished"));
 }
 boolean active(){
  return a.resumed&&a.link!=null&&!a.isFinishing();
 }
 boolean eligible(JSONObject row){
  String id=row.optString("id");
  return !id.isEmpty()&&!a.thread.equals(id)&&!a.deck.visible(id);
 }
 void remove(String id){
  pending.remove(id);
  if(id.equals(showing))dismiss();
 }
 void preview(){
  if(!active()||card!=null||!pending.isEmpty()){a.toast("请稍后再试");return;}
  JSONObject row=Workspace.obj("id","preview","turn",String.valueOf(android.os.SystemClock.elapsedRealtime()),
   "project","Codex LAN","title","清露 · 提示音试听");
  Watch.dispatch(a.prefs,row,"done",false,null,()->Watch.front==a&&active(),()->{});
 }
 void offer(JSONObject row,String kind,Intent peer){
  if(!active()||peer==null&&!eligible(row))return;
  Item item=new Item(row,kind,peer);
  if(pending.size()>=4&&!pending.containsKey(item.key))pending.remove(pending.keySet().iterator().next());
  pending.put(item.key,item);
  next();
 }
 void next(){
  a.h.removeCallbacks(retry);
  if(card!=null||pending.isEmpty())return;
  if(!active()){pending.clear();return;}
  if(a.ws.locked||!a.hasWindowFocus()){a.h.postDelayed(retry,400);return;}
  Item item=pending.remove(pending.keySet().iterator().next());
  JSONObject row=item.row;
  if(item.peer==null&&!eligible(row)){next();return;}
  showing=item.key;
  boolean preview=item.key.equals("preview");
  boolean complete=item.kind.equals("done");
  int color=complete?GREEN:a.BLUE;
  LinearLayout bar=a.box(false);card=bar;
  bar.setBackground(a.ui.border(a.ui.panel,a.ui.line,22));bar.setElevation(a.dp(7));
  bar.setPadding(a.dp(14),a.dp(10),a.dp(4),a.dp(10));
  ImageView check=a.ui.glyph(complete?"check":"bell",color,19);
  check.setBackground(a.bg(a.ui.shade(color),18));a.add(bar,check,34,34);a.space(bar,11);
  LinearLayout lines=a.box(true);a.fill(bar,lines);
  LinearLayout meta=a.box(false);a.add(lines,meta,-1,-2);
  TextView done=a.txt(preview?"通知预览":complete?"已完成":item.kind.equals("input")?"需要你回复":"需要审批",12,color,true);meta.addView(done);a.space(meta,7);
  TextView project=a.txt((item.peer==null?"":ComputerPicker.name(a,item.peer.getStringExtra("profile"),"其他电脑")+" · ")+row.optString("project"),12,GREY,false);a.one(project);a.fill(meta,project);
  String spent=complete?elapsed(row):"";
  if(!spent.isEmpty())meta.addView(a.txt("  "+spent,12,GREY,false));
  a.gap(lines,3);
  TextView title=a.txt(row.optString("title"),15,INK,true);a.one(title);a.add(lines,title,-1,-2);
  if(!preview&&item.peer==null){
   TextView enter=a.deck.button("进入 ↗",()->{
    if(card!=bar||!active()||a.ws.locked||!eligible(row)||a.sending||a.composer!=null&&a.composer.queueing)return;
    dismiss();a.deck.full(row);
    Main owner=a.deck.page(row.optString("id"));if(owner==null)owner=a;
    owner.ws.notice=row.optString("id");owner.ws.expectedNotice=row.optString("state");owner.ws.read();
   });a.add(bar,enter,68,36);
  }
  a.add(bar,a.ui.action("clear","关闭提醒",17,GREY,this::dismiss),44,44);
  bar.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
  Ui.click(bar,v->{
   if(card!=bar||!active()||a.ws.locked||item.peer==null&&!eligible(row))return;
   if(preview){dismiss();return;}
   if(a.sending||a.composer!=null&&a.composer.queueing){a.toast("请等待发送完成");return;}
   if(item.peer!=null){dismiss();Watch.open(a,item.peer);return;}
   dismiss();a.deck.reveal(row);
  });
  bar.setOnTouchListener(new View.OnTouchListener(){
   float y;boolean dragging;
   public boolean onTouch(View v,MotionEvent e){
    float delta=e.getRawY()-y;
    switch(e.getActionMasked()){
     case MotionEvent.ACTION_DOWN:
      y=e.getRawY();dragging=false;a.h.removeCallbacks(timeout);break;
     case MotionEvent.ACTION_MOVE:
      if(delta<-a.dp(7))dragging=true;
      if(dragging){v.animate().cancel();v.setTranslationY(Math.min(0,delta));v.setAlpha(Math.max(.2f,1+delta/v.getHeight()));return true;}break;
     case MotionEvent.ACTION_CANCEL:case MotionEvent.ACTION_UP:
      if(dragging&&delta<-a.dp(24)&&e.getActionMasked()==MotionEvent.ACTION_UP)dismiss();
      else{v.animate().translationY(0).alpha(1).setDuration(150);schedule();}
      if(dragging){v.setPressed(false);return true;}
    }
    return false;
   }
  });
  FrameLayout host=a.findViewById(android.R.id.content);
  FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(Math.min(a.dp(480),Math.max(1,a.frame.getWidth()-a.dp(24)-a.frame.getPaddingLeft()-a.frame.getPaddingRight())),-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
  lp.topMargin=a.frame.getPaddingTop()+a.dp(6);
  host.addView(bar,lp);a.ui.intro(bar,0,-28);schedule();NoticeSound.play(a,item.kind,preview);
 }
 void schedule(){
  a.h.removeCallbacks(timeout);
  int delay=5000;
  if(Build.VERSION.SDK_INT>=29)delay=a.getSystemService(AccessibilityManager.class).getRecommendedTimeoutMillis(delay,AccessibilityManager.FLAG_CONTENT_TEXT|AccessibilityManager.FLAG_CONTENT_CONTROLS);
  a.h.postDelayed(timeout,delay);
 }
 void dismiss(){
  a.h.removeCallbacks(timeout);View old=card;if(old==null)return;
  showing="";old.setClickable(false);
  old.animate().cancel();old.animate().translationY(-old.getHeight()).alpha(0).setDuration(165).withEndAction(()->{
   if(card==old){detach();next();}
  });
 }
 void detach(){
  View old=card;card=null;showing="";
  if(old!=null){old.animate().cancel();if(old.getParent()!=null)((ViewGroup)old.getParent()).removeView(old);}
 }
 void clear(){a.h.removeCallbacks(retry);a.h.removeCallbacks(timeout);pending.clear();detach();}

 // Without the system notification service, long-poll while the app is in use.
 // Keep this off the outgoing message executor.
 boolean waiting;
 String tag="";
 Map<String,String> states;
 final Runnable poll=this::poll;
 void stop(){clear();a.h.removeCallbacks(poll);states=null;tag="";}
 void poll(){
  a.h.removeCallbacks(poll);
  if(waiting||!a.resumed||a.ws.locked||a.link==null||"pair".equals(a.screen))return;
  if(a.prefs.getBoolean(Watch.ENABLED,false)&&Watch.manager(a).areNotificationsEnabled()){
   states=null;tag="";return;
  }
  Link link=a.link;int rev=a.version;String previous=tag;waiting=true;
  new Thread(()->{
   JSONObject result=null;
   try{result=link.post("/watch",new JSONObject().put("tag",previous));}catch(Exception ignored){}
   JSONObject page=result;
   a.h.post(()->{
    waiting=false;
    if(!a.resumed||a.link!=link)return;
    if(page!=null&&rev==a.version&&!a.ws.locked&&!(a.prefs.getBoolean(Watch.ENABLED,false)&&Watch.manager(a).areNotificationsEnabled())){
     tag=page.optString("tag");JSONArray rows=page.optJSONArray("rows");
     if(rows!=null){
      Map<String,String> next=new HashMap<>();
      for(int i=0;i<rows.length();i++){
       JSONObject r=rows.optJSONObject(i);if(r==null)continue;
       String id=r.optString("id"),state=Changes.state(r.optString("turn"),r.optString("status"),r.optString("activity"));
       next.put(id,state);
       if(states==null)continue;
       String before=states.getOrDefault(id,"");
       boolean read=state.endsWith("|done")&&!r.optBoolean("unread",true);
       if(!before.equals(state)||read)remove(id);
       String kind=Changes.event(before,state,false);
       if(!kind.isEmpty()&&!read&&active()&&eligible(r)&&!a.prefs.getBoolean("mute:"+r.optString("projectKey"),false)
          &&(!kind.equals("done")||!a.prefs.getBoolean("urgentOnly",false))){
        a.reads.execute(()->{
         if(Watch.claim(link,r,false))a.h.post(()->{
          if(a.version!=rev||!a.resumed||states==null||!state.equals(states.get(id))||!active()||!eligible(r))return;
          if(Watch.policy.route(link.pin,id,r.optString("turn"),kind,false,android.os.SystemClock.elapsedRealtime(),
             true,false)==NoticePolicy.Route.BANNER)offer(r,kind,null);
         });
        });
       }
      }
      states=next;
     }
    }
    a.h.postDelayed(poll,page==null?4000:250);
   });
  },"ChatCompletions").start();
 }
}
