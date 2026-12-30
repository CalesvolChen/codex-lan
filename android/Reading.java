package lan.codex.mobile;

import android.view.View;
import java.util.Map;
import org.json.JSONObject;

// Positions are scoped to one open timeline and use a fraction of a message
// instead of pixels because phone and tablet line wraps differ.
final class Reading {
 final Timeline page;
 boolean loaded,touched,moved,saving;
 int fraction,initialFraction;
 long initial=-1;
 long revision;
 final Runnable later=this::flush;
 Reading(Timeline page){this.page=page;}
 void restore(JSONObject value){
  if(loaded||value==null)return;
  loaded=true;revision=value.optLong("rev");
  Main a=page.a;
  if(revision>0&&a.prefs.getBoolean("readSync",true)){initial=value.optLong("pos",-1);initialFraction=value.optInt("fraction");}
  if(revision==0||page.explicitJump||touched||moved||a.thread.equals(a.ws.notice)||!a.prefs.getBoolean("readSync",true))return;
  a.ws.target=value.optLong("pos",-1);a.ws.offset=0;fraction=value.optInt("fraction");
  if(a.ws.target<0){page.stick=true;page.scroll.post(()->{if(!touched&&a.timeline==page)page.scroll.scrollTo(0,page.body.getHeight());});}
 }
 void schedule(){
  page.a.h.removeCallbacks(later);page.a.h.postDelayed(later,900);
 }
 void flush(){
  Main a=page.a;
  if(a.timeline!=page||!loaded||!moved||saving||a.ws.target>=0||a.ws.locked||!a.prefs.getBoolean("readSync",true))return;
  long pos=-1;int part=0;
  if(!page.stick){
   int top=page.scroll.getScrollY();
   for(Map.Entry<Long,View> e:page.rows.entrySet()){
    View v=e.getValue();
    if(v.getBottom()<=top||v.getHeight()==0)continue;
    pos=e.getKey();part=Math.max(0,(int)(1000L*(top-v.getTop())/v.getHeight()));break;
   }
   if(pos<0)return;
  }
  Link link=a.link;JSONObject b=Workspace.obj("id",a.thread,"pos",pos,"fraction",part,"rev",revision);
  saving=true;moved=false;
  a.io.execute(()->{
   try{
    JSONObject result=link.post("/reading",b);
    a.h.post(()->{saving=false;revision=result.optLong("rev");if(moved&&a.timeline==page)schedule();});
   }catch(Exception ignored){a.h.post(()->{saving=false;moved=true;});}
  });
 }
}
