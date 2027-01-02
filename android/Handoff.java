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
  if(!pending&&full()&&ready()&&!"input".equals(a.activity)&&!"approval".equals(a.activity)){
   if(a.prefs.contains("bundle:"+id+":conflict")||bundleFailed){
    a.status.setText(bundleFailed?"完整草稿未同步 · 点此重试":"草稿有冲突 · 点此选择版本");
    a.status.setTextColor(a.AMBER);
    Ui.click(a.status,v->{if(ready()&&id.equals(a.thread)&&full()){
     if(a.prefs.contains("bundle:"+id+":conflict"))new DraftBundle(a).settings();
     else{bundleFailed=false;extrasChanged();}
    }});
   }
   return;
  }
  if(!pending&&(!enabled()||!ready()||"input".equals(a.activity)||"approval".equals(a.activity)))return;
  boolean conflict=a.prefs.contains("conflict:"+id);
  String label=pending?"正在自动确认发送结果…":conflict?"文字有冲突 · 点此选择版本":
   failed==a.version?"文字未同步 · 点此重试":"blocked".equals(issue)?"电脑输入不同 · 已保留两端":
   "unsupported".equals(issue)?"桌面输入框不兼容 · 查看诊断":"offline".equals(issue)?"桌面同步中断 · 查看诊断":"";
  if(label.isEmpty())return;
  a.status.setText(label);a.status.setTextColor(a.AMBER);a.ui.lead(a.status,"dot",a.AMBER,9,5);
  if(pending){a.status.setOnClickListener(null);a.status.setClickable(false);return;}
  Ui.click(a.status,v->a.ui.from(v,()->{
   if(!a.resumed||a.ws.locked||!id.equals(a.thread))return;
   if(conflict||"blocked".equals(issue))remote(id,false);
   else if(failed==a.version){persist(true);a.refresh();}
   else a.ws.info();
  }));
 }
 void resetStatus(){
  issue="";failed=-1;bundleFailed=false;bundleScheduled=false;a.h.removeCallbacks(bundleLater);bundleBusy=null;
 }

 boolean composing(){return android.view.inputmethod.BaseInputConnection.getComposingSpanStart(a.editor.getText())>=0;}
 int busy=-1;
 final Runnable saveLater=()->persist(true);
 volatile DraftBundle bundleBusy;
 boolean bundleFailed,bundleScheduled;
 boolean full(){return !a.mobile.readonly&&!a.thread.startsWith("new:")&&a.prefs.getBoolean("bundle:"+a.thread,false);}
 final Runnable bundleLater=new Runnable(){
  public void run(){
   bundleScheduled=false;if(!a.resumed||!a.screen.equals("chat")||!full())return;
   if(ready()&&bundleBusy==null&&!a.prefs.contains("bundle:"+a.thread+":conflict"))new DraftBundle(a).read(false);
   bundleScheduled=true;a.h.postDelayed(this,bundleFailed?12000:4000);
  }
 };
 void extrasChanged(){
  if(!applying&&full()){
   if(a.studio!=null&&a.studio.reference!=null&&!a.studio.reference.equals(a.ws.get("bundle:"+a.thread+":quote")))a.ws.put("bundle:"+a.thread+":quote",a.studio.reference);
   bundleScheduled=true;a.h.removeCallbacks(bundleLater);a.h.postDelayed(bundleLater,650);}
 }
 boolean enabled(){return !full()&&!a.mobile.readonly&&a.prefs.getBoolean("draftSync",false)&&!a.thread.startsWith("new:");}
 boolean ready(){return a.editor!=null&&!a.thread.isEmpty()&&!a.ws.locked&&(a.questions==null||a.questions.draft==null);}
 void changed(){
  if(applying||!ready())return;
  extrasChanged();a.h.removeCallbacks(saveLater);a.h.postDelayed(saveLater,enabled()?220:700);
 }
 void archive(String id,String text){
  if(text.isEmpty()||text.length()>32000)return;
  JSONArray old=a.ws.array("versions:"+id),next=new JSONArray().put(text);
  JSONArray dates=a.ws.array("versionTimes:"+id),times=new JSONArray().put(System.currentTimeMillis());
  for(int i=0;i<old.length()&&next.length()<5;i++)if(!old.optString(i).equals(text)){
   next.put(old.optString(i));times.put(dates.optLong(i));
  }
  a.prefs.edit().putString("versions:"+id,next.toString()).putString("versionTimes:"+id,times.toString()).apply();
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
  if(full()){if(!bundleScheduled)extrasChanged();return;}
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
      a.ws.put("conflict:"+id,remote.toString());a.toast("两端草稿不同，请在工具 → 草稿历史中选择");return;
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
   int caret=a.editor.getSelectionEnd(),old=a.editor.length();
   int common=0;
   while(common<old&&common<value.length()&&a.editor.getText().charAt(common)==value.charAt(common))common++;
   int next=caret>=0&&caret<old&&caret<=common?caret:value.length();
   try{a.editor.setText(value);a.editor.setSelection(next);}finally{applying=false;}
   if(!a.editor.hasFocus())a.studio.ack("已同步其他设备的输入");
  }
  a.prefs.edit().putString("draft"+id,value).putLong("base:"+id,remote.optLong("rev")).remove("conflict:"+id).putBoolean("dirty:"+id,false).apply();
 }
 void toggle(){
    if(a.prefs.getBoolean("draftSync",false)){a.prefs.edit().putBoolean("draftSync",false).apply();a.toast("已停止同步，电脑草稿保留");}
    else a.ws.confirm("将已有会话的普通输入文字保存到配对电脑，其他已配对设备也可读取。附件、引用和问答不参与同步。开启？",()->{
     a.prefs.edit().putBoolean("draftSync",true).apply();check(-1);
    });
 }
 void menu(){
  if(!ready()){a.toast("请先退出问答");return;}
  persist(false);String id=a.thread;
  JSONArray old=a.ws.array("versions:"+id);
  JSONArray times=a.ws.array("versionTimes:"+id);
  Studio.Menu m=a.ws.section("草稿历史");
  for(int j=0;j<old.length();j++){
   String text=old.optString(j);
   long time=times.optLong(j);
   String stamp=time>0?android.text.format.DateFormat.format("yyyy-MM-dd HH:mm",time).toString():"历史版本 "+(j+1);
   m.add("clock",stamp+"\n"+text,()->{
    if(ready()&&id.equals(a.thread)){a.editor.setText(text);a.editor.setSelection(text.length());persist(true);}
   });
  }
  if(!id.startsWith("new:")){
   if(!a.mobile.readonly)m.add("edit",!full()?"自动同步完整草稿":a.prefs.contains("bundle:"+id+":conflict")?"解决完整草稿冲突":"完整草稿同步 · 已开启",()->new DraftBundle(a).settings());
   if(enabled()&&(a.prefs.contains("conflict:"+id)||"blocked".equals(issue)))m.add("edit","解决草稿冲突",()->remote(id,false));
   if(!full()&&(enabled()||a.prefs.contains("base:"+id)))m.add("|trash","清除电脑草稿",()->remote(id,true));
  }
  ContentPane pane=new ContentPane(a,"草稿历史");
  int clear=m.labels.indexOf("清除电脑草稿");
  pane.rows("草稿历史",m.labels.toArray(new String[0]),true,old.length(),clear,i->{
   pane.win.dismiss();m.actions.get(i).run();
  });
 }
 void remote(String id,boolean clear){
   a.ws.api("/handoff",obj("id",id),r->{
    if(!ready()||!id.equals(a.thread))return;
    if(clear){
     final JSONObject b=obj("id",id,"rev",r.optLong("rev"),"draft","");
     Runnable apply=()->a.ws.api("/handoff",b,answer->{
      if(answer.optBoolean("conflict")){a.toast("其他设备刚更新，请重试");return;}
      a.prefs.edit().putBoolean("draftSync",false).remove("conflict:"+id).putLong("base:"+id,answer.optLong("rev")).apply();
      a.toast("已清除电脑草稿并关闭同步");
     });
     a.ws.confirm("清除这条会话的电脑草稿并停止本机同步？",apply);
     return;
    }
    String local=a.editor.getText().toString(),other=r.optString("draft");
    if(local.equals(other)){accept(id,r);a.toast("两端文字一致");return;}
    new Prompt(a).setTitle("电脑草稿").setMessage(other.isEmpty()?"电脑草稿为空":other)
     .setPositiveButton("采用电脑版",(d,j)->{if(ready()&&id.equals(a.thread)&&local.contentEquals(a.editor.getText()))accept(id,r);})
     .setNeutralButton("保留本机版",(d,j)->{
      if(!ready()||!id.equals(a.thread)||!local.contentEquals(a.editor.getText()))return;
      archive(id,other);a.prefs.edit().remove("conflict:"+id).putBoolean("dirty:"+id,true).putLong("base:"+id,r.optLong("rev")).apply();check(-1);
     }).setNegativeButton("稍后处理",null).show();
   });
 }
}
