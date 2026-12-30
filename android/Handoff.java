package lan.codex.mobile;
import android.content.SharedPreferences;
import android.view.View;
import java.util.*;
import org.json.*;
import static lan.codex.mobile.Workspace.obj;

final class Handoff {
 final Main a;
 Handoff(Main a){this.a=a;}
 boolean applying;
 int failed=-1;
 String issue="";
 void status(JSONObject page){
  if(!page.optBoolean("same"))issue=page.optString("syncWarning");
  String id=a.thread;
  boolean pending=a.prefs.contains("check:"+id);
  if(!pending&&(!enabled()||!ready()||"input".equals(a.activity)||"approval".equals(a.activity)))return;
  boolean conflict=a.prefs.contains("conflict:"+id);
  String label=pending?"发送结果待核实 · 点此查询":conflict?"文字有冲突 · 点此选择版本":
   failed==a.version?"文字未同步 · 点此重试":"blocked".equals(issue)?"电脑输入不同 · 已保留两端":
   "unsupported".equals(issue)?"桌面输入框不兼容 · 查看诊断":"offline".equals(issue)?"桌面同步中断 · 查看诊断":"";
  if(label.isEmpty())return;
  a.status.setText(label);a.status.setTextColor(a.AMBER);a.ui.lead(a.status,"dot",a.AMBER,9,5);
  a.status.setOnClickListener(v->a.ui.from(v,()->{
   if(!a.resumed||a.ws.locked||!id.equals(a.thread))return;
   if(pending)a.ws.recover(id);
   else if(conflict||"blocked".equals(issue))menu();
   else if(failed==a.version){persist(true);a.refresh();}
   else a.ws.info();
  }));
 }
 void resetStatus(){
  issue="";failed=-1;
 }

 boolean composing(){return android.view.inputmethod.BaseInputConnection.getComposingSpanStart(a.editor.getText())>=0;}
 int busy=-1;
 final Runnable saveLater=()->persist(true);
 boolean enabled(){return a.prefs.getBoolean("draftSync",false)&&!a.thread.startsWith("new:");}
 boolean ready(){return a.editor!=null&&!a.thread.isEmpty()&&!a.ws.locked&&(a.questions==null||a.questions.draft==null);}
 void changed(){
  if(applying||!ready())return;
  a.h.removeCallbacks(saveLater);a.h.postDelayed(saveLater,enabled()?220:700);
 }
 void archive(String id,String text){
  if(text.isEmpty()||text.length()>32000)return;
  JSONArray old=a.ws.array("versions:"+id),next=new JSONArray().put(text);
  for(int i=0;i<old.length()&&next.length()<5;i++)if(!old.optString(i).equals(text))next.put(old.optString(i));
  a.ws.put("versions:"+id,next.toString());
 }
 void persist(boolean network){
  a.h.removeCallbacks(saveLater);
  if(!ready()||!a.screen.equals("chat"))return;
  String id=a.thread,text=a.editor.getText().toString(),old=a.ws.get("draft"+id);
  if(!text.equals(old)){
   archive(id,old);
   a.prefs.edit().putString("draft"+id,text).putBoolean("dirty:"+id,true).apply();
  }
  if(network&&enabled()&&a.resumed)check(a.prefs.getLong("base:"+id,0));
 }
 // Consume revision hints immediately, independently of the slower history refresh.
 void hint(JSONArray rows){
  if(rows==null||!a.resumed||!a.screen.equals("chat")||!enabled()||!ready())return;
  for(int i=0;i<rows.length();i++){
   JSONObject item=rows.optJSONObject(i);
   if(item==null||!a.thread.equals(item.optString("id")))continue;
   long rev=item.optLong("handoff");
   if(rev>a.prefs.getLong("base:"+a.thread,0)){
    a.expectedRev=Math.max(a.expectedRev,rev);
    check(rev);
   }
   return;
  }
 }
 void check(long rev){
  if(!ready()||composing()||!enabled()||busy==a.version||a.sending||a.composer.queueing)return;
  String id=a.thread;
  if(a.prefs.contains("check:"+id)||a.prefs.contains("conflict:"+id))return;
  String text=a.editor.getText().toString();
  if(!text.equals(a.ws.get("draft"+id)))return;
  long base=a.prefs.getLong("base:"+id,0);
  boolean dirty=a.prefs.getBoolean("dirty:"+id,!text.isEmpty());
  if(!dirty&&rev==base)return;
  if(text.length()>32000){a.toast("草稿超过同步长度，已保留在本机");return;}
  JSONObject request=dirty?obj("id",id,"rev",base,"draft",text):obj("id",id);
  exchange(id,text,request);
 }
 void exchange(String id,String text,JSONObject request){
  int token=busy=a.version;Link link=a.link;SharedPreferences prefs=a.prefs;
  a.io.execute(()->{
   try{
    JSONObject remote=link.post("/handoff",request);
    a.h.post(()->{
     if(busy==token)busy=-1;
     if(token==a.version)failed=-1;
     if(request.has("draft")&&!remote.optBoolean("conflict")&&prefs==a.prefs&&prefs.getBoolean("draftSync",false)&&prefs.getLong("base:"+id,0)==request.optLong("rev")){
      SharedPreferences.Editor done=prefs.edit().putLong("base:"+id,remote.optLong("rev"));
      if(text.equals(prefs.getString("draft"+id,"")))done.putBoolean("dirty:"+id,false);
      done.apply();
     }
     if(a.version!=token||a.link!=link||!a.resumed||!ready()||composing()||!enabled()||a.sending||a.composer.queueing)return;
     if(!text.contentEquals(a.editor.getText())){
      if(prefs.getBoolean("dirty:"+id,false))check(a.expectedRev);
      return;
     }
     String other=remote.optString("draft");
     if(!other.equals(text)&&(remote.optBoolean("conflict")||a.prefs.getBoolean("dirty:"+id,false))){
      a.ws.put("conflict:"+id,remote.toString());a.toast("两端草稿不同，请在工具 → 草稿接续中选择");return;
     }
     accept(id,remote);
     if(a.expectedRev>remote.optLong("rev")){long next=a.expectedRev;a.expectedRev=remote.optLong("rev");check(next);}
    });
   }catch(Exception e){a.h.post(()->{if(busy==token)busy=-1;if(token==a.version)failed=token;});}
  });
 }
 void accept(String id,JSONObject remote){
  String value=remote.optString("draft");
  if(!value.contentEquals(a.editor.getText())){
   archive(id,a.editor.getText().toString());applying=true;
   try{a.editor.setText(value);a.editor.setSelection(value.length());}finally{applying=false;}
   if(!a.editor.hasFocus())a.studio.ack("已同步其他设备的输入");
  }
  a.prefs.edit().putString("draft"+id,value).putLong("base:"+id,remote.optLong("rev")).remove("conflict:"+id).putBoolean("dirty:"+id,false).apply();
 }
 void menu(){
  if(!ready()){a.toast("请先退出问答");return;}
  persist(false);String id=a.thread;
  a.ws.menu("草稿接续",new String[]{"本机历史 · 最近 5 版","输入框文字同步 · "+(a.prefs.getBoolean("draftSync",false)?"开":"关"),
   a.prefs.contains("conflict:"+id)?"解决草稿冲突":"查看电脑草稿","分享当前阅读位置","跳转到共享位置","清除电脑草稿","自动同步阅读位置 · "+(a.prefs.getBoolean("readSync",true)?"开":"关")},i->{
   if(i==6){boolean on=!a.prefs.getBoolean("readSync",true);a.prefs.edit().putBoolean("readSync",on).apply();a.toast(on?"再次打开会话时自动接续":"已停止自动同步阅读位置");return;}
   if(i==0){
    JSONArray old=a.ws.array("versions:"+id);if(old.length()==0){a.toast("没有历史草稿");return;}
    String[] lines=new String[old.length()];for(int j=0;j<lines.length;j++)lines[j]=old.optString(j).substring(0,Math.min(60,old.optString(j).length()));
    a.ws.menu("恢复草稿",lines,j->{if(ready()&&id.equals(a.thread)){a.editor.setText(old.optString(j));a.editor.setSelection(a.editor.length());persist(true);}});return;
   }
   if(i==1){
    if(a.prefs.getBoolean("draftSync",false)){a.prefs.edit().putBoolean("draftSync",false).apply();a.toast("已停止同步，电脑草稿保留");}
    else a.ws.confirm("将已有会话的普通输入文字保存到配对电脑，其他已配对设备也可读取。附件、引用和问答不参与同步。开启？",()->{
     a.prefs.edit().putBoolean("draftSync",true).apply();check(-1);
    });
    return;
   }
   if(id.startsWith("new:")){a.toast("请先建立会话");return;}
   if(i==2&&!enabled()){a.toast("请先开启跨设备同步");return;}
   a.ws.api("/handoff",obj("id",id),r->{
    if(i==4){if(r.isNull("pos")){a.toast("还没有共享位置");return;}a.ws.target=r.optLong("pos");a.ws.locate();return;}
    if(i==3||i==5){
     final JSONObject b=obj("id",id,"rev",r.optLong("rev"));
     if(i==3){
      long pos=-1;
      for(Map.Entry<Long,View> e:a.timeline.rows.entrySet())if(e.getValue().getBottom()>a.scroll.getScrollY()){pos=e.getKey();break;}
      if(pos<0){a.toast("当前没有可定位消息");return;}
      try{b.put("pos",pos);}catch(Exception ignored){return;}
     }else try{b.put("draft","");}catch(Exception ignored){return;}
     Runnable apply=()->a.ws.api("/handoff",b,answer->{
      if(answer.optBoolean("conflict")){a.toast("其他设备刚更新，请重试");return;}
      if(i==5){a.prefs.edit().putBoolean("draftSync",false).remove("conflict:"+id).putLong("base:"+id,answer.optLong("rev")).apply();}
      a.toast(i==3?"已分享阅读位置":"已清除电脑草稿并关闭同步");
     });
     if(i==5)a.ws.confirm("清除这条会话的电脑草稿并停止本机同步？",apply);else apply.run();
     return;
    }
    String local=a.editor.getText().toString(),other=r.optString("draft");
    new Prompt(a).setTitle("电脑草稿").setMessage(other.isEmpty()?"电脑草稿为空":other)
     .setPositiveButton("采用电脑版",(d,j)->{if(ready()&&id.equals(a.thread)&&local.contentEquals(a.editor.getText()))accept(id,r);})
     .setNeutralButton("保留本机版",(d,j)->{
      if(!ready()||!id.equals(a.thread)||!local.contentEquals(a.editor.getText()))return;
      archive(id,other);a.prefs.edit().remove("conflict:"+id).putBoolean("dirty:"+id,true).putLong("base:"+id,r.optLong("rev")).apply();check(-1);
     }).setNegativeButton("稍后处理",null).show();
   });
  });
 }
}
