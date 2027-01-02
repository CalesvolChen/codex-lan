package lan.codex.mobile;
import android.app.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import android.graphics.*;
import android.os.*;
import org.json.*;
import java.util.*;
import java.util.function.Consumer;

final class Workspace {
 final Main a;
 String folder="",seen="",notice="",expectedNotice="";
 Dialog drawer;
 long target=-1;int offset;
 boolean locked;
 Intent pendingNotice;
 void processNotice(){if(!locked&&pendingNotice!=null){Intent it=pendingNotice;pendingNotice=null;Watch.open(a,it);}}
 Workspace(Main a){this.a=a;}
 static JSONObject obj(Object... args){
  JSONObject o=new JSONObject();try{for(int i=0;i<args.length;i+=2)o.put((String)args[i],args[i+1]);}catch(Exception ignored){}return o;
 }
 JSONArray array(String k){try{return new JSONArray(a.prefs.getString(k,"[]"));}catch(Exception e){return new JSONArray();}}
 void put(String k,String s){a.prefs.edit().putString(k,s).apply();}
 String get(String k){return a.prefs.getString(k,"");}
 void api(String route,JSONObject b,Consumer<JSONObject> ok){
  api(route,b,ok,()->{});
 }
 void api(String route,JSONObject b,Consumer<JSONObject> ok,Runnable discarded){
  api(route,b,ok,discarded,false);
 }
 void api(String route,JSONObject b,Consumer<JSONObject> ok,Runnable discarded,boolean quiet){
  Link l=a.link;int rev=a.version;PopupAnchor origin=a.ui.origin;
  a.io.execute(()->{try{
   JSONObject r=l.post(route,b);
   a.h.post(()->{if(rev==a.version&&a.resumed&&!locked)a.ui.withOrigin(origin,()->ok.accept(r));else discarded.run();});
  }catch(Exception e){a.h.post(()->{discarded.run();if(!quiet&&rev==a.version)a.toast("HTTP412".equals(e.getMessage())?"当前桌面接口不可用，请核对版本或账号":"HTTP422".equals(e.getMessage())?"无法读取该文件或当前目录不是 Git 仓库根目录":"HTTP403".equals(e.getMessage())?"当前设备没有此权限，请在电脑托盘核对":"HTTP423".equals(e.getMessage())?"请先处理正在执行、等待回复或排队的任务":"HTTP409".equals(e.getMessage())?"状态已变化，请刷新":"未确认操作结果，请核对电脑端");});}});
 }
 void menu(String title,String[] names,Consumer<Integer> pick){
  a.studio.menu(title,names,pick);
 }
 void input(String title,String value,Consumer<String> done){
  EditText e=a.input(title);a.pad(e,22,12);e.setText(value);e.selectAll();
  Panel prompt=new Prompt(a).setTitle(title).setView(e).setPositiveButton("确定",(d,i)->{String s=e.getText().toString().trim();if(!s.isEmpty())done.accept(s);}).setNegativeButton("取消",null).show();
  if(a.tablet.active&&prompt!=null){
   e.requestFocus();
   if(title.equals("搜索消息正文")){
    e.setSingleLine();e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
    e.setOnEditorActionListener((v,i,k)->{
     String query=e.getText().toString().trim();
     if(!query.isEmpty()&&prompt.isShowing()&&(k==null||k.getAction()==KeyEvent.ACTION_DOWN)){prompt.dismiss();done.accept(query);}
     return true;
    });
   }
  }
 }
 void confirm(String msg,Runnable run){
  new Prompt(a).setMessage(msg).setPositiveButton("确定",(d,i)->run.run()).setNegativeButton("取消",null).show();
 }
 JSONObject row(String id){
  for(int n=0;n<a.list.length();n++){JSONObject t=a.list.optJSONObject(n);if(id.equals(t.optString("id")))return t;}
  return obj("id",id,"title",a.title,"project",a.projectName,"turn",a.turn,"archived",id.equals(a.thread)&&a.studio.last!=null&&a.studio.last.optBoolean("archived"));
 }
 boolean show(JSONObject o){
  if(folder.equals("unread"))return TaskScope.unread(o)&&o.optString("folder").isEmpty();
  return folder.equals(o.optString("folder"));
 }
 void open(JSONObject t){a.handoff.persist(true);if(drawer!=null)drawer.dismiss();if(a.workspaceDeck().select(t.optString("id")))return;a.save();a.projectName=t.optString("project");a.chat(t);}
 void panel(){
  if(a.host!=null){a.host.ws.panel();return;}
  a.hide();
  Drawer menu=new Drawer(a);drawer=menu;menu.open();
 }
 android.content.pm.PackageInfo installed(){
  try{return a.getPackageManager().getPackageInfo(a.getPackageName(),0);}catch(android.content.pm.PackageManager.NameNotFoundException e){throw new IllegalStateException(e);}
 }
 int buildCode(){return installed().versionCode;}
 String buildName(){return installed().versionName;}
 Panel infoPanel;
 TextView infoState,infoModel;
 void closeInfo(){
  if(infoPanel!=null)infoPanel.dismiss();
  infoPanel=null;infoState=infoModel=null;
 }
 void conversationInfo(){
  if(locked||infoPanel!=null)return;
  a.hide();
  Panel sheet=infoPanel=new Panel(a,"会话信息");
  LinearLayout body=a.box(true);a.pad(body,8,4);
  LinearLayout heading=a.box(false);heading.setGravity(Gravity.TOP);
  String title=a.title.trim().isEmpty()?"未命名对话":a.title;
  TextView name=a.ui.heading(title,18);
  name.setLineSpacing(a.dp(3),1.08f);name.setTextIsSelectable(true);a.pad(name,2,8);
  a.fill(heading,name);
  a.add(heading,a.ui.action("copy","复制标题",18,a.GREY,()->a.copyText(title)),44,44);
  body.addView(heading);a.gap(body,10);
  LinearLayout facts=a.box(true);facts.setBackground(a.bg(a.ui.soft,20));a.pad(facts,14,5);
  String project=row(a.thread).optString("project",a.projectName);
  infoRow(facts,"folder","项目").setText(project.isEmpty()?"常规会话":project);
  infoModel=infoRow(facts,"tools","模型");
  infoState=infoRow(facts,"running","状态");
  body.addView(facts);a.gap(body,8);
  if(a.mobile.continuity!=null)a.add(body,a.button("轻量交接",0,a.BLUE,()->{sheet.dismiss();a.mobile.continuity.preview();}),-1,46);
  sheet.setOnDismissListener(d->{if(infoPanel==sheet){infoPanel=null;infoState=infoModel=null;}});
  refreshInfo();sheet.showBody(body,true);
 }
 TextView infoRow(LinearLayout parent,String icon,String label){
  LinearLayout line=a.box(false);line.setMinimumHeight(a.dp(44));
  TextView key=a.txt(label,14,a.GREY,false);a.ui.lead(key,icon,a.GREY,17,9);
  line.addView(key);a.space(line,16);
  TextView value=a.txt("",14,a.INK,false);value.setGravity(Gravity.END);a.pad(value,0,8);
  a.fill(line,value);parent.addView(line);return value;
 }
 void refreshInfo(){
  if(infoPanel==null)return;
  String model=a.studio.modelLabel;
  infoModel.setText(model.isEmpty()?"未指定":model);
  String state=a.sending?"正在发送":!a.liveKnown?"实时状态暂不可用":
    a.studio.state(obj("activity",a.activity,"status",a.phase));
  infoState.setText(state);
  infoState.setTextColor(a.liveKnown&&!a.sending&&!"idle".equals(a.activity)?a.color(a.activity):a.INK);
 }
 void options(){
  if(!a.thread.isEmpty()){
   ChatDeck deck=a.workspaceDeck();
   boolean tabs=deck.active()&&deck.wide();
   if(a.thread.startsWith("new:")){
    if(tabs){Studio.Menu menu=section(a.title);deck.bar.actions(a,menu);menu.show();}
    return;
   }
   boolean layout=a.tablet.split()&&a.mobile.fitsRail();
   Studio.Menu items=section(a.title);
   if(tabs)deck.bar.actions(a,items);
   items.add("tasks>","执行详情",a.studio::execution)
    .add("search>","搜索本会话",()->search(a.thread));
   if(a.mobile.viewOnly)items.add("tools>","查看成果",a.studio::tools);
   else items.add("edit>","管理会话",this::currentManagement);
   if(a.timeline!=null&&a.studio.last!=null)items.add("tasks","会话用量与连接能力",a.mobile::diagnostics);
   if(layout)items.add("columns>","本轮详情栏",a.mobile::layout);
   if(a.host!=null||a.tablet.split()&&a.sidebar!=null)items.show();else commonOptions(items);
   return;
  }
  libraryOptions();
 }
 void currentManagement(){
  String id=a.thread;
  JSONObject item=row(id);
  if(item.optBoolean("archived")||!item.optString("folder").isEmpty()){manage(item);return;}
  Runnable show=((MenuWindow)a.studio.sheet).deferred(()->manage(item));
  api("/pin",obj("id",id),r->{
   try{item.put("pin",r.getBoolean("pin"));}catch(JSONException invalid){a.toast("无法读取置顶状态");}
   show.run();
  },()->{if(id.equals(a.thread)&&a.resumed&&!locked)show.run();});
 }
 void libraryOptions(){
  Studio.Menu items=section("");
  if(!a.tablet.split()||a.sidebar==null)items.add("select",folder.equals("unread")?"取消未读筛选":"只看未读",()->filter(folder.equals("unread")?"":"unread"));
  commonOptions(items);
 }
 void commonOptions(Studio.Menu items){
  if(a.projectAdmin)items.add("share","项目共享",()->ProjectAccess.open(a,null));
  items.add(items.labels.isEmpty()?"monitor":"|monitor","电脑与连接",this::connection);
  if(a.tablet.tablet)items.add("keyboard","快捷键",a.tablet::show);
  items.add("|tools","设置",this::settings).show();
 }
 void filter(String kind){
  if(a.tablet.split()&&a.sidebar!=null)a.sidebar.filter(kind);
  else{folder=kind;a.home();}
 }
 Studio.Menu section(String title){return new Studio.Menu(a.studio,title);}
 void connection(){ConnectionPanel.open(a,ConnectionPanel.HOME);}
 enum FollowUp {
  APPEND("追加到当前轮次","追加到当前轮次","send"),
  QUEUE("排队发送","排队发送","queue"),
  ASK("每次询问","选择发送方式","more");
  final String label,hint,icon;
  FollowUp(String label,String hint,String icon){this.label=label;this.hint=hint;this.icon=icon;}
 }
 FollowUp followUp(){
  String value=get("followUp");
  return "QUEUE".equals(value)?FollowUp.QUEUE:"ASK".equals(value)?FollowUp.ASK:FollowUp.APPEND;
 }
 void setFollowUp(int i){
  put("followUp",FollowUp.values()[i].name());
  if(a.composer!=null){a.composer.state();if("running".equals(a.activity))a.composer.hint();}
 }
 void settings(){SettingsPanel.open(a,SettingsPanel.HOME);}
 void notifications(){SettingsPanel.open(a,SettingsPanel.NOTICES);}
 void toggleRow(LinearLayout rows,String title,String key,boolean fallback,Runnable action){
  Switch toggle=a.ui.toggle();
  toggle.setText(title);toggle.setTextSize(15);toggle.setTextColor(Main.INK);toggle.setMinHeight(a.dp(50));
  toggle.setChecked(a.prefs.getBoolean(key,fallback));a.pad(toggle,10,4);
  // A permission request or a draft-sync confirmation can finish after the tap.
  SharedPreferences prefs=a.prefs;
  toggle.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
   final SharedPreferences.OnSharedPreferenceChangeListener listener=(p,k)->{
    if(key.equals(k))toggle.setChecked(p.getBoolean(key,fallback));
   };
   public void onViewAttachedToWindow(View v){prefs.registerOnSharedPreferenceChangeListener(listener);}
   public void onViewDetachedFromWindow(View v){prefs.unregisterOnSharedPreferenceChangeListener(listener);}
  });
  Ui.click(toggle,v->a.ui.from(v,()->{
   action.run();toggle.setChecked(a.prefs.getBoolean(key,fallback));
  }));
  a.add(rows,toggle,-1,-2);
 }
 void syncControls(LinearLayout rows){
  toggleRow(rows,"输入框文字同步","draftSync",false,a.handoff::toggle);
  toggleRow(rows,"自动同步阅读位置","readSync",true,()->{
   boolean read=a.prefs.getBoolean("readSync",true);
   a.prefs.edit().putBoolean("readSync",!read).apply();a.toast(read?"已停止自动同步阅读位置":"再次打开会话时自动接续");
  });
 }
 void clearOffline(){
  confirm("清除本机离线记录和暂存的问答？",()->{clearCache();a.toast("已清除本机离线记录");});
 }
 void longPress(JSONObject t){
  if(!t.optBoolean("viewOnly"))manage(t,true);
 }
 void manage(JSONObject t){manage(t,false);}
 void manage(JSONObject t,boolean fromLongPress){
  if(t.optBoolean("viewOnly"))return;
  String id=t.optString("id");
  boolean pin=t.optBoolean("pin"),archived=t.optBoolean("archived"),legacy=!t.optString("legacyFolder").isEmpty();
  Studio.Menu m=section(t.optString("title"));
  if(fromLongPress&&!id.isEmpty())m.add("copy","复制会话 ID",()->a.copyText(id));
  if(archived||legacy||!t.optString("folder").isEmpty()){
   m.add("archive",archived?"取消归档":"恢复至列表",()->mark(id,"folder",""));
   if(fromLongPress)m.add("select>","批量管理",()->new Batch(a).choose());
   m.show();
   return;
  }
  if(fromLongPress&&a.screen.equals("chat")&&!id.equals(a.thread)&&!id.isEmpty())
   m.add("columns","临时查看",()->{if(drawer!=null)drawer.dismiss();a.deck.reveal(t);});
  m.add("edit","重命名桌面会话",()->rename(t))
   .add("pin",pin?"取消置顶":"置顶",()->mark(id,"pin",!pin));
  if(fromLongPress&&!id.isEmpty()&&!t.optString("turn").isEmpty()&&TaskScope.completed(t)&&!TaskScope.active(t)&&!t.has("queueIssue")){
   boolean unread=!TaskScope.unread(t);
   String turn=t.optString("turn");
   m.add(unread?"dot":"check",unread?"标为未读":"标为已读",()->setUnread(id,turn,unread));
  }
  if(fromLongPress)m.add("select>","批量管理",()->new Batch(a).choose());
  m.add("|archive","归档",()->mark(id,"folder","archive")).show();
 }
 void setUnread(String id,String turn,boolean unread){
  String state=turn+"|completed",key=id+state;
  // Keep the visible result from acknowledging itself until the next explicit visit.
  String before=seen;
  if(id.equals(a.thread)&&turn.equals(a.turn))seen=key;
  api("/mark",obj("id",id,"key",unread?"unread":"seen","value",state),r->{
   JSONObject item=row(id);
   if(turn.equals(item.optString("turn"))){
    try{item.put("unread",unread);}catch(JSONException ignored){}
    if(folder.isEmpty()||folder.equals("unread"))cache("",obj("threads",a.list));
   }
   if(drawer instanceof Drawer&&drawer.isShowing()){
    SideList side=((Drawer)drawer).side;side.sig="";side.update();
   }
   if(a.sidebar!=null){a.sidebar.sig="";a.sidebar.update();}
   if("list".equals(a.screen)){a.etag="";a.signature="";a.renderList();a.refresh();}
   a.toast(unread?"已标为未读":"已标为已读");
  },()->{if(seen.equals(key))seen=before;});
 }
 void rename(JSONObject t){
  String id=t.optString("id");
  input("重命名",t.optString("title"),s->api("/control",obj("id",id,"turn",id.equals(a.thread)?a.turn:t.optString("turn"),"action","rename","title",s),r->{
      if(a.tablet.split()&&a.sidebar!=null){
       if(id.equals(a.thread)){a.title=s;a.tablet.remember();a.bar.removeAllViews();a.header(s,true);}
       a.sidebar.refreshOnOpen();
      }else{a.save();a.home();}
     }));
 }
 void mark(String id,String k,Object v){
  boolean folderChange=k.equals("folder"),archive="archive".equals(v);
  api(folderChange?"/archive":"/mark",folderChange?obj("id",id,"archived",archive):obj("id",id,"key",k,"value",v),r->{
   if(!folderChange&&(!r.has("pin")||!v.equals(r.optBoolean("pin")))){a.toast("请更新电脑端后重试");return;}
   for(int i=0;i<a.list.length();i++){
    JSONObject item=a.list.optJSONObject(i);
    if(item!=null&&id.equals(item.optString("id"))){
     try{item.put(k,v);item.remove("threadPinOrder");if(folderChange)item.put("archived",archive).remove("legacyFolder");}catch(JSONException invalid){a.refresh();return;}
     if(!folder.equals("archive")&&(a.sidebar==null||!a.sidebar.archived()))cache("",obj("threads",a.list));
     break;
    }
   }
   if(drawer instanceof Drawer&&drawer.isShowing())((Drawer)drawer).side.update();
   if(a.sidebar!=null)a.sidebar.update();
   if("list".equals(a.screen)){a.etag="";a.signature="";a.renderList();a.refresh();}
   if(!folderChange&&drawer instanceof Drawer&&drawer.isShowing())((Drawer)drawer).side.refreshOnOpen();
   if(folderChange){
    if(id.equals(a.thread)){a.etag="";a.refresh();}
    a.toast(archive?"已归档":"已恢复至列表");
   }
  });
 }
 void read(){
  String id=a.thread,state=a.turn+"|"+a.phase;
  if(!a.resumed||locked||a.turn.isEmpty()||!a.column.isShown()||a.deck.shade!=null)return;
  if(notice.equals(id)){
   if(!a.liveKnown)return;
   notice="";
   boolean changed=!expectedNotice.isEmpty()&&!expectedNotice.equals(Changes.state(a.turn,a.phase,a.activity));
   expectedNotice="";
   if(changed)a.toast("提醒状态已更新，已打开最新会话");
   a.bottom();
   View panel="approval".equals(a.activity)?a.approvals.banner:"input".equals(a.activity)?a.questions.banner:null;
   if(panel!=null&&panel.isShown()){
    a.hide();a.ui.intro(panel,0,10);
    panel.announceForAccessibility("approval".equals(a.activity)?"待审批":"待回复");
   }
  }
  if(seen.equals(id+state)||a.mobile.readonly||!"completed".equals(a.phase))return;
  Timeline page=a.timeline;
  if(page==null||page.cached||page.history!=null||target>=0||!a.turn.equals(page.finalTurn)
    ||!a.hasWindowFocus()||page.scroll.isLayoutRequested())return;
  View reply=page.rows.get(page.finalReply);
  if(!(reply instanceof ReplyRow))return;
  Rect visible=new Rect();
  if(!((ReplyRow)reply).content.getGlobalVisibleRect(visible)||visible.height()<a.dp(12))return;
  seen=id+state;Link l=a.link;
  a.io.execute(()->{
   try{
    l.post("/mark",obj("id",id,"key","seen","value",state));
    a.h.post(()->{
     if(a.link!=l)return;
     JSONObject item=row(id);
     if(item.optBoolean("unread")&&state.equals(item.optString("turn")+"|"+item.optString("status"))){
      try{item.put("unread",false);}catch(JSONException ignored){}
      if(a.sidebar!=null){a.sidebar.sig="";a.sidebar.update();}
      if(a.screen.equals("list"))a.renderList();
     }
    });
   }catch(Exception ignored){a.h.post(()->{if(seen.equals(id+state))seen="";});}
  });
 }
 void stop(){
  if(a.mobile.readonly){a.toast("只读会话不能停止任务");return;}
  String id=a.thread,turn=a.turn;
  new Prompt(a).setTitle("")
   .setPositiveButton("停止当前轮次",(d,i)->api("/control",obj("id",id,"turn",turn,"action","stop"),r->a.refresh()))
   .setNegativeButton("取消",null).show();
 }
 void rememberModel(JSONObject r){
  JSONObject d=r.optJSONObject("defaultModel");JSONArray models=r.optJSONArray("models");
  if(d==null||d.optString("model").isEmpty())d=models==null?null:models.optJSONObject(0);
  if(d!=null){put("baseModel",d.optString("model"));put("baseEffort",d.optString("effort"));}
 }
 void models(){
  String id=a.thread;
  api("/info",obj(),r->{
   if(!id.equals(a.thread)||a.studio.model==null)return;
   rememberModel(r);
   ModelPanel.open(a,r.optJSONArray("models"));
  });
 }
 void search(String id){
  new SearchPanel(a,id).show();
 }
 void find(JSONObject b){
  find(b,new ContentPane(a,"搜索结果"));
 }
 void find(JSONObject b,ContentPane pane){
  pane.message("正在搜索…");
  api("/find",b,r->{
   JSONArray arr=r.optJSONArray("matches");JSONObject next=r.optJSONObject("next");
   boolean directory=b.optBoolean("directory");
   String[] names=new String[arr.length()+(next!=null?1:0)];
   for(int i=0;i<arr.length();i++){
    JSONObject t=arr.optJSONObject(i);
    String date=t.optLong("time")>0?android.text.format.DateFormat.format("MM-dd HH:mm",t.optLong("time")).toString():"";
    String line=t.optString("text").replaceAll("\\s+"," ").trim();
    String origin=(t.optBoolean("user")?"用户":"助手")+" · "+date;
    if(b.optString("id").isEmpty())origin+=" · "+t.optString("project")+" · "+t.optString("title");
    names[i]=directory?line+"\n"+date:origin+"\n"+PanelText.excerpt(line,b.optString("query"));
   }
   if(next!=null)names[arr.length()]=directory?"更早的问题":"继续搜索更早消息";
   String title=directory?"问题目录":b.optString("query");
   pane.rows(names.length==0?"没有匹配的消息":title,names,false,i->{
    if(i==arr.length()){
     try{b.put("index",next.optInt("index")).put("cursor",next.optString("cursor")).put("before",next.optLong("before"));}catch(JSONException ignored){return;}
     find(b,pane);return;
    }
    pane.win.dismiss();a.studio.hit(arr,i,b.optString("query"));
   });
  },pane::failed);
 }
 void locate(){
  if(target<0||a.timeline==null)return;
  Timeline page=a.timeline;
  if(page.positioning==target)return;
  View v=page.rows.get(target);
  if(v==null){
   if(page.earlier.getVisibility()==View.VISIBLE&&page.first>target){a.load(page.first);return;}
   if(!page.rows.isEmpty()&&!page.cached)page.cancelTarget();
   return;
  }
  if(v instanceof Space)page.window();
  // Keep the key protected from trimming until layout has the final coordinates.
  long key=page.positioning=target;
  page.stick=false;
  ScrollView sc=page.scroll;
  int ticket=++page.navigation;
  sc.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
   public boolean onPreDraw(){
    sc.getViewTreeObserver().removeOnPreDrawListener(this);
    if(page!=a.timeline||target!=key)return true;
    if(ticket!=page.navigation||page.dragging){page.cancelTarget();return true;}
    View focus=page.rows.get(key);
    if(focus==null||focus instanceof Space||!focus.isAttachedToWindow()){
     page.positioning=-1;
     if(focus==null)locate();else page.cancelTarget();
     return true;
    }
    int y=focus.getTop()+offset+(int)(focus.getHeight()*(page.reading.fraction/1000f));
    page.stick=false;
    sc.scrollTo(0,y);
    sc.fling(0);
    page.cancelTarget();
    page.trackViewport();page.updateJump();
    highlight(focus,a.studio.needle);
    if(!a.studio.needle.isEmpty())a.ui.intro(focus,0,3);
    return true;
   }
  });
  sc.invalidate();
 }
 void highlight(View v,String needle){
  if(needle.isEmpty())return;
  if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)highlight(g.getChildAt(i),needle);}
  if(v instanceof TextView){
   TextView t=(TextView)v;android.text.SpannableString s=new android.text.SpannableString(t.getText());
   java.util.regex.Matcher m=java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(needle),66).matcher(s);
   while(m.find())s.setSpan(new android.text.style.BackgroundColorSpan(0x66ffc24b),m.start(),m.end(),33);
   t.setText(s);
  }
 }
 void insert(String s){
  EditText e=a.editor;if(e.length()>0)e.append("\n");e.append(s);e.requestFocus();e.setSelection(e.length());
  a.getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(e,1);
 }
 void queue(ContentPane pane,Runnable back){
  String k="queue"+a.thread;JSONArray q=array(k);String[] names=new String[q.length()+1];names[0]="移入本机草稿箱（仅文字）";
  for(int i=0;i<q.length();i++)names[i+1]=q.optString(i);
  pane.page.back.setVisibility(View.VISIBLE);
  pane.page.intercept=()->{
   pane.page.intercept=null;
   if(pane.win.path.size()==1)pane.page.back.setVisibility(View.GONE);
   back.run();return true;
  };
  pane.rows("本机草稿箱 · 手动发送",names,false,i->{
   if(i==0){
    if(a.editor.length()==0){a.toast("输入框为空");return;}
    q.put(a.editor.getText().toString());put(k,q.toString());a.editor.setText("");a.save();queue(pane,back);return;
   }
   pane.options(i,new String[]{"取出编辑","移到最前","移除"},j->{
    String text=q.optString(i-1);q.remove(i-1);
    if(j==1){
     JSONArray copy=new JSONArray().put(text);for(int n=0;n<q.length();n++)copy.put(q.opt(n));put(k,copy.toString());
    }else put(k,q.toString());
    if(j==0){pane.win.dismiss();insert(text);a.save();}else queue(pane,back);
   });
  });
 }
 void recover(String id){
  if(id.equals(a.thread)&&a.status!=null)a.status.setText("正在发送…");
  a.delivery.scan();
 }
 void info(){ConnectionPanel.open(a,ConnectionPanel.DIAG);}
 SharedPreferences profiles(){return a.getSharedPreferences("computers",0);}
 void remember(Link l){
  
  profiles().edit().putString(l.pin,obj("host",l.base).toString()).apply();
 }
 void openProject(){
  input("电脑上的本地文件夹路径","",folder->confirm("将现有文件夹加入电脑项目列表？\n"+folder,()->api("/project",obj("folder",folder),r->
   Composer.destination(a,r.optString("id"),r.optString("name")))));
 }
 void newProject(){
  input("新建本地项目","",name->confirm("在电脑配置的项目目录下新建独立文件夹和项目「"+name+"」？",()->api("/project",obj("name",name),r->{
   Composer.destination(a,r.optString("id"),name);
  })));
 }
 void switchTo(String pin){
  if(a.sending){a.toast("请等待发送结束再切换");return;}
  a.save();a.version++;a.stopService(new Intent(a,Watch.class));Watch.manager(a).cancelAll();
  profiles().edit().putString("active",pin).apply();
  a.setIntent(new Intent(a,Main.class));a.recreate();
 }
 void computers(){ConnectionPanel.open(a,ConnectionPanel.PAIRS);}
 void activate(Link l){
  remember(l);SharedPreferences p=l.pin.equals(a.getSharedPreferences("private",0).getString("pin",""))?a.getSharedPreferences("private",0):a.getSharedPreferences("peer-"+l.pin,0);
  p.edit().putString("host",l.base).putString("pin",l.pin).putString("key",l.token).apply();
  switchTo(l.pin);
 }
 static SharedPreferences current(Context c){
  String key=c.getSharedPreferences("computers",0).getString("active","");if(!key.isEmpty()&&key.equals(c.getSharedPreferences("private",0).getString("pin","")))return c.getSharedPreferences("private",0);
  return c.getSharedPreferences(key.isEmpty()?"private":"peer-"+key,0);
 }
 // Retire the local history for all paired computers without resetting notification preferences.
 void discardLegacyAlerts(){
  SharedPreferences base=a.getSharedPreferences("private",0);
  if(base.getBoolean("legacyAlertsRemoved",false))return;
  String first=base.getString("pin","");
  for(String pin:profiles().getAll().keySet()){
   if(pin.equals("active")||pin.equals(first))continue;
   SharedPreferences peer=a.getSharedPreferences("peer-"+pin,0);
   if(peer.contains("alerts")&&!peer.edit().remove("alerts").commit())return;
  }
  base.edit().remove("alerts").putBoolean("legacyAlertsRemoved",true).apply();
 }
 void clearCache(){
  a.media.posters.clear();
  SharedPreferences.Editor e=a.prefs.edit().remove("transit");
  for(String k:a.prefs.getAll().keySet())if(k.startsWith("answerDraft:")||k.startsWith("cache:")||k.startsWith("lan-"))e.remove(k);e.remove("downloads").apply();
  java.io.File[] files=a.getCacheDir().listFiles();if(files!=null)for(java.io.File f:files)if(f.getName().matches("lan-[a-f0-9]{64}[.]part"))f.delete();
 }
 void cache(String id,JSONObject data){cache(id,cacheText(id,data));}
 static String cacheText(String id,JSONObject data){
  if(data.optBoolean("same"))return null;
  if(id.isEmpty())return data.optJSONArray("threads").toString();
  JSONArray rows=data.optJSONArray("messages");
  String page=obj("messages",rows,"more",data.optBoolean("more")).toString();
  if(page.length()<=400000)return page;
  // Retain a bounded suffix of long threads within the existing per-thread limit.
  int start=rows.length(),budget=399900;
  while(start>0&&(budget-=rows.optJSONObject(start-1).toString().length()+1)>=0)start--;
  JSONArray tail=new JSONArray();
  for(int i=start;i<rows.length();i++)tail.put(rows.optJSONObject(i));
  return obj("messages",tail,"more",true).toString();
 }
 void cache(String id,String s){
  if(!a.projectAdmin||s==null)return;
  if(s.length()>400000||get("cache:"+id).equals(s))return;
  String key="cache:"+id;
  ArrayList<String> order=new ArrayList<>(Arrays.asList(get("recent").split(",")));
  order.remove(key);order.add(0,key);
  if(order.size()>8)a.prefs.edit().remove(order.remove(order.size()-1)).apply();
  put("recent",String.join(",",order));put(key,s);
 }
 void offline(){
  if(!a.resumed)return;
  if(a.projectAdmin&&a.thread.isEmpty()&&a.list.length()==0){a.list=array("cache:");for(int i=0;i<a.list.length();i++)try{a.list.optJSONObject(i).put("activity","unknown");}catch(Exception ignored){}a.renderList();}
  if(a.timeline!=null){a.timeline.cancelWork();if(a.timeline.rows.isEmpty())a.timeline.failed();}
 }
 void lockSetting(){
  if(!get("lock").isEmpty()){put("lock","");a.recreate();return;}
  authenticate(true);
 }
 boolean prompting;
 void authenticate(boolean enable){
  if(prompting)return;prompting=true;
  android.hardware.biometrics.BiometricPrompt.Builder b=new android.hardware.biometrics.BiometricPrompt.Builder(a).setTitle("解锁 Codex LAN");
  if(Build.VERSION.SDK_INT>=30)b.setAllowedAuthenticators(0x000f|0x8000);
  else b.setNegativeButton("取消",a.getMainExecutor(),(d,i)->{prompting=false;if(!enable)a.finish();});
  b.build().authenticate(new CancellationSignal(),a.getMainExecutor(),new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback(){
   public void onAuthenticationError(int code,CharSequence err){prompting=false;a.toast(err.toString());if(!enable)a.finish();}
   public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult result){
    prompting=false;locked=false;a.frame.setVisibility(View.VISIBLE);a.deck.resume();processNotice();
    if(enable){put("lock","1");a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);a.toast("应用锁已开启");}
    if(a.resumed)a.refresh();
   }
  });
 }
}
