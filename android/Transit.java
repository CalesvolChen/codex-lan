package lan.codex.mobile;

import android.content.SharedPreferences;
import java.util.concurrent.CopyOnWriteArrayList;

// Only the current upload needs controls. Download progress belongs to its own dialog.
final class Transit {
 final Main a;
 Transit(Main a){this.a=a;}
 final CopyOnWriteArrayList<Job> active=new CopyOnWriteArrayList<>();
 final class Job {
  final String name;
  final SharedPreferences store=a.prefs;
  volatile boolean paused,cancel;
  volatile String detail="准备上传";
  Job(String name){this.name=name;active.add(this);}
  boolean proceed(){
   while(paused&&!cancel&&!a.isDestroyed()&&store==a.prefs){
    try{Thread.sleep(150);}catch(InterruptedException e){return false;}
   }
   return !cancel&&store==a.prefs&&!a.isDestroyed();
  }
  void finish(){active.remove(this);}
 }
 void show(){
  for(Job job:active)if(job.store==a.prefs){
   a.ws.menu(job.name+" · "+job.detail,new String[]{job.paused?"继续上传":"暂停上传","取消上传"},i->{
    if(!active.contains(job))return;
    if(i==1)job.cancel=true;
    else{job.paused=!job.paused;if(job.paused)a.status.setText("上传已暂停 · 点此继续");}
   });
   return;
  }
 }
}
