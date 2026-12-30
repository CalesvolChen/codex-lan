package lan.codex.mobile;

import android.content.SharedPreferences;
import android.widget.*;
import java.util.*;
import org.json.*;
import static lan.codex.mobile.Workspace.obj;

final class Transit {
 final Main a;
 int filter;
 Transit(Main a){this.a=a;}
 final List<Job> active=new java.util.concurrent.CopyOnWriteArrayList<>();
 final class Job {
  final String id=UUID.randomUUID().toString(),name,thread;
  final SharedPreferences store=a.prefs;
  final JSONObject file;
  final boolean upload;
  volatile boolean paused,cancel;
  volatile String detail="准备传输";
  Job(String name,String thread,JSONObject file,boolean upload){
   this.name=name;this.thread=thread;this.file=file;this.upload=upload;
   active.add(this);record("进行中");
  }
  boolean proceed(){
   while(paused&&!cancel&&!a.isDestroyed()&&store==a.prefs&&!(a.media.halt&&!upload)){
    try{Thread.sleep(150);}catch(InterruptedException e){return false;}
   }
   return !cancel&&store==a.prefs&&!a.isDestroyed()&&(upload||!a.media.halt);
  }
  void finish(String state){
   active.remove(this);record(cancel?"已取消":state);
  }
  void record(String state){
   synchronized(store){
    JSONArray next=new JSONArray().put(obj("name",name,"thread",thread,"file",file,"upload",upload,"key",id,"state",state,"at",System.currentTimeMillis()));
    try{
     JSONArray prev=new JSONArray(store.getString("transit","[]"));
     for(int i=0;i<prev.length()&&next.length()<50;i++){
      JSONObject row=prev.optJSONObject(i);
      if(!id.equals(row.optString("key")))next.put(row);
     }
    }catch(Exception ignored){}
    store.edit().putString("transit",next.toString()).apply();
   }
  }
 }
 void show(){
  if(a.isFinishing()||a.isDestroyed()||a.ws.locked)return;
  a.studio.close();
  Panel panel=new Panel(a,"传输中心");a.studio.sheet=panel;
  TabSwipe pages=new TabSwipe(a);pages.setOrientation(LinearLayout.VERTICAL);
  LinearLayout filters=a.box(false);a.add(pages,filters,-1,44);
  ScrollView scroll=new ScrollView(a);LinearLayout body=a.box(true);
  scroll.addView(body);
  pages.deck(scroll,i->{
   ScrollView preview=new ScrollView(a);LinearLayout rows=a.box(true);
   preview.addView(rows);entries(filters,rows,i);return preview;
  });
  a.fill(panel.box,pages);
  String[] names={"全部","上传","下载","已完成","中断"};
  pages.pages(names.length,()->filter,i->{filter=i;render(filters,body);scroll.scrollTo(0,0);},scroll);
  for(int n=0;n<names.length;n++){
   int k=n;TextView tab=a.button(names[k],0,a.GREY,()->{
    if(filter==k){scroll.smoothScrollTo(0,0);return;}
    int dx=k>filter?44:-44;filter=k;render(filters,body);scroll.scrollTo(0,0);a.ui.intro(scroll,dx,0);
   });tab.setTextSize(13);tab.setMinHeight(a.dp(44));a.fill(filters,tab);
  }
  render(filters,body);panel.showList();
 }
 void render(LinearLayout filters,LinearLayout body){
  for(int i=0;i<filters.getChildCount();i++){
   TextView tab=(TextView)filters.getChildAt(i);
   tab.setSelected(i==filter);tab.setTextColor(i==filter?a.INK:a.GREY);
   tab.setBackground(a.ui.touch(i==filter?a.LIGHT:0,12));
  }
  body.removeAllViews();entries(filters,body,filter);
 }
 void entries(LinearLayout filters,LinearLayout body,int filter){
  if(a.ws.array("downloads").length()>0)a.add(body,a.button("下载记录",a.LIGHT,a.INK,a.files::history),-1,46);
  if(a.media.batching||a.media.pendingBatch!=null||a.ws.array("batchPending").length()>0)
   a.add(body,a.button("批量续传",a.LIGHT,a.INK,a.media::batchTools),-1,46);
  JSONArray history=a.ws.array("transit");int count=0;
  for(Job job:active)if(job.store==a.prefs&&(filter==0||filter==(job.upload?1:2))){
   count++;
   TextView status=a.txt("",14,a.INK,true);a.pad(status,6,12);body.addView(status);
   Runnable tick=new Runnable(){public void run(){
    if(!status.isAttachedToWindow())return;
    status.setText((job.upload?"上传":"下载")+" · "+job.name+"\n"+(active.contains(job)?job.paused?"已暂停":job.detail:"传输已结束"));
    if(active.contains(job))status.postDelayed(this,450);
   }};status.post(tick);
   LinearLayout actions=a.box(false);a.add(body,actions,-1,44);
   a.fill(actions,a.button(job.paused?"继续":"暂停",0,a.BLUE,()->{job.paused=!job.paused;render(filters,body);}));
   a.fill(actions,a.button("取消",0,a.ui.danger,()->{job.cancel=true;render(filters,body);}));
  }
  if(count==0&&filter<3)a.add(body,a.ui.center("暂无进行中的传输",14,a.GREY),-1,52);
  a.line(body);
  for(int i=0;i<history.length();i++){
   JSONObject r=history.optJSONObject(i);
   if(active.stream().anyMatch(j->j.id.equals(r.optString("key"))))continue;
   boolean upload=r.optBoolean("upload");
   String state=r.optString("state");
   if("进行中".equals(state))state="中断";
   boolean done=state.equals("已上传")||state.equals("已下载")||state.equals("已缓存");
   if(filter==1&&!upload||filter==2&&upload||filter==3&&!done||filter==4&&done)continue;
   String time=android.text.format.DateFormat.format("MM/dd HH:mm",r.optLong("at")).toString();
   TextView entry=a.txt((upload?"↑  ":"↓  ")+r.optString("name")+"\n"+state+" · "+time,15,a.INK,false);
   entry.setBackground(a.ui.touch(0,12));a.pad(entry,8,12);body.addView(entry);
   entry.setOnClickListener(v->{
    String thread=r.optString("thread");JSONObject item=r.optJSONObject("file");
    a.ws.menu(r.optString("name"),upload?new String[]{"回到会话 · 原文件可重新选择续传"}:new String[]{"查看来源会话","重新打开或续传"},k->{
     if(k==1&&item!=null){a.media.fetch("/media",item,r.optString("name"),true);return;}
     for(int n=0;n<a.list.length();n++){JSONObject t=a.list.optJSONObject(n);if(thread.equals(t.optString("id"))){if(!thread.equals(a.thread))a.ws.open(t);return;}}
     a.toast("来源会话暂不可用");
    });
   });
  }
  if(history.length()>0)a.add(body,a.button("清除传输记录",0,a.GREY,()->{a.ws.put("transit","[]");render(filters,body);}),-1,48);
 }
}
