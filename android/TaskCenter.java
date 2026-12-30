package lan.codex.mobile;

import android.widget.*;
import org.json.*;
import static lan.codex.mobile.Workspace.obj;

// The same feed as the home tab. Do not copy a partial list into the home cache.
final class TaskCenter {
 final Main a;
 TaskCenter(Studio studio){a=studio.a;}
 void open(){
  ContentPane pane=new ContentPane(a,"任务");
  pane.body.removeAllViews();
  ScrollView sc=new ScrollView(a);LinearLayout rows=a.box(true);sc.addView(rows);a.fill(pane.body,sc);
  if(a.list.length()>0)a.board.render(rows,"",true);
  else a.add(rows,a.ui.center("正在读取任务…",14,a.GREY),-1,86);
  Runnable refresh=()->a.ws.api("/list",obj("taskPreview",true),r->{
   if(pane.live())a.board.render(rows,"",true,r.optJSONArray("threads"));
  },()->{if(pane.live()&&a.list.length()==0)pane.failed();});
  a.add(pane.bar,a.ui.action("refresh","刷新任务",20,a.GREY,refresh),44,44);
  refresh.run();
 }
}
