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
  Link l=a.link;int rev=a.version;Rect origin=a.ui.origin;
  a.io.execute(()->{try{
   JSONObject r=l.post(route,b);
   a.h.post(()->{if(rev==a.version&&a.resumed&&!locked)a.ui.withOrigin(origin,()->ok.accept(r));else discarded.run();});
  }catch(Exception e){a.h.post(()->{discarded.run();if(rev==a.version)a.toast("HTTP412".equals(e.getMessage())?"当前桌面接口不可用，请核对版本或账号":"HTTP422".equals(e.getMessage())?"无法读取该文件或当前目录不是 Git 仓库根目录":"HTTP403".equals(e.getMessage())?"当前设备没有此权限，请在电脑托盘核对":"HTTP423".equals(e.getMessage())?"请先处理正在执行、等待回复或排队的任务":"HTTP409".equals(e.getMessage())?"状态已变化，请刷新":"未确认操作结果，请核对电脑端");});}});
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
  if(folder.equals("unread"))return o.optBoolean("unread")&&o.optString("folder").isEmpty();
  return folder.equals(o.optString("folder"));
 }
 void open(JSONObject t){a.handoff.persist(true);if(drawer!=null)drawer.dismiss();a.save();a.projectName=t.optString("project");a.chat(t);}
 void panel(){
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
  String id=a.thread;
  a.add(body,a.button("复制会话 ID",0,a.BLUE,()->a.copyText(id)),-1,46);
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
   if(a.thread.startsWith("new:"))return;
   boolean layout=a.tablet.split()&&a.mobile.fitsRail();
   Studio.Menu items=section(a.title).add("tasks>","任务详情与文件变更",a.studio::execution)
    .add("search>","搜索本会话",()->search(a.thread)).add("edit>","管理会话",this::currentManagement);
   if(layout)items.add("columns>","本轮详情栏",a.mobile::layout);
   if(a.tablet.split()&&a.sidebar!=null)items.show();else commonOptions(items);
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
  Studio.Menu items=section("Codex LAN");
  if(!a.tablet.split()||a.sidebar==null)items.add("select>","会话筛选",()->
   menu("会话筛选",new String[]{"全部会话","未读"},k->filter(k==0?"":"unread")));
  commonOptions(items);
 }
 void commonOptions(Studio.Menu items){
  items.add(items.labels.isEmpty()?"clock>":"|clock>","通知记录",this::history).add("monitor>","电脑与连接",this::connection)
   .add("tools>","设置",this::settings).show();
 }
 void filter(String kind){
  if(a.tablet.split()&&a.sidebar!=null)a.sidebar.filter(kind);
  else{folder=kind;a.home();}
 }
 Studio.Menu section(String title){return new Studio.Menu(a.studio,title);}
 void connection(){
  Studio.Menu m=section("电脑与连接").add("monitor>","切换或添加电脑",this::computers)
   .add("monitor","电脑状态",a.board::machine);
  if(a.timeline!=null&&a.studio.last!=null)m.add("tasks","会话用量与连接能力",a.mobile::diagnostics);
  m.add("|edit","异地组网地址",this::overlay).add("refresh","连接诊断与 APK 更新",this::info).show();
 }
 enum FollowUp {
  APPEND("追加到当前轮次","追加指令","send"),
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
 void settings(){
  section("设置").add("image>","外观与显示",this::display)
   .add("chat>","消息与同步",this::messages).add("|bell>",Watch.warning(a)?"通知 · 需要检查":"通知",this::notifications)
   .add("lock>","隐私与安全",this::privacy).add("|tools>","高级设置",this::advanced).show();
 }
 void segments(LinearLayout rows,String title,String[] names,int selected,java.util.function.IntConsumer apply){
  segments(rows,title,names,selected,true,apply);
 }
 void segments(LinearLayout rows,String title,String[] names,int selected,boolean restart,java.util.function.IntConsumer apply){
  TextView label=a.txt(title,14,Main.GREY,false);a.pad(label,10,8);rows.addView(label);
  LinearLayout rail=a.box(false);rail.setBackground(a.bg(Main.LIGHT,13));a.pad(rail,3,3);rows.addView(rail);
  for(int n=0;n<names.length;n++){
   int i=n;boolean active=i==selected;
   TextView option=a.button(names[i],0,Main.INK,()->{
    if(rail.getChildAt(i).isSelected())return;
    if(restart){a.studio.close();a.save();apply.accept(i);a.recreate();return;}
    for(int j=0;j<rail.getChildCount();j++){
     View cell=rail.getChildAt(j);cell.setSelected(i==j);cell.setBackground(a.ui.touch(i==j?Main.WHITE:0,10));
    }
    apply.accept(i);
   });
   option.setTextSize(13);option.setSelected(active);option.setMinHeight(a.dp(42));a.pad(option,0,4);
   option.setBackground(a.ui.touch(active?Main.WHITE:0,10));a.fill(rail,option);
  }
  a.gap(rows,7);
 }
 void display(){
  int theme="1".equals(get("theme"))?1:"2".equals(get("theme"))?2:0;
  int[] scales={0,1,3,-1},leading={0,3,4,-1};
  int style=Arrays.asList(0,1,3,-1).indexOf(a.studio.scale);
  Studio.Menu m=section("外观与显示")
   .control("image",rows->segments(rows,"主题",new String[]{"跟随系统","浅色","深色"},theme,j->put("theme",""+j)))
   .control("select",rows->segments(rows,"阅读样式",new String[]{"标准","舒展","大字","紧凑"},style,
     j->a.prefs.edit().putInt("scale",scales[j]).putInt("leading",leading[j]).apply()));
  if(a.tablet.tablet)m.control("|keyboard",a.tablet::controls);
  m.show();
 }
 void toggleRow(LinearLayout rows,String title,String key,boolean fallback,Runnable action){
  Switch toggle=new Switch(a);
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
  toggle.setOnClickListener(v->a.ui.from(v,()->{
   action.run();toggle.setChecked(a.prefs.getBoolean(key,fallback));
  }));
  a.add(rows,toggle,-1,-2);
 }
 void messages(){
  Studio.Menu m=section("消息与同步").control("send",rows->segments(rows,"执行中发送消息",
   new String[]{"追加指令","排队","每次询问"},followUp().ordinal(),false,this::setFollowUp));
  m.control("|edit",rows->toggleRow(rows,"输入框文字同步","draftSync",false,a.handoff::toggle))
   .control("clock",rows->toggleRow(rows,"自动同步阅读位置","readSync",true,()->{
    boolean read=a.prefs.getBoolean("readSync",true);
    a.prefs.edit().putBoolean("readSync",!read).apply();a.toast(read?"已停止自动同步阅读位置":"再次打开会话时自动接续");
   }));
  if(a.prefs.getAll().keySet().stream().anyMatch(k->k.startsWith("check:")))m.control("|clock",this::pendingList);
  m.show();
 }
 void notifications(){
  section("通知").control("bell",rows->Watch.controls(a,rows)).show();
 }
 void privacy(){
  section("隐私与安全").add("lock","应用锁 · "+(get("lock").isEmpty()?"关":"开"),this::lockSetting)
   .add("monitor","当前设备与解除配对\n"+a.link.base,a::options).show();
 }
 void advanced(){
  section("高级设置").add("trash","清除文件缓存",a.media::clearChunks)
   .add("trash","清除离线记录",()->confirm("清除本机离线记录、暂存的问答和通知历史？",()->{clearCache();a.toast("已清除会话缓存与通知记录");})).show();
 }
 void longPress(JSONObject t){
  manage(t,true);
 }
 void manage(JSONObject t){manage(t,false);}
 void manage(JSONObject t,boolean batch){
  String id=t.optString("id");
  boolean pin=t.optBoolean("pin"),archived=t.optBoolean("archived"),legacy=!t.optString("legacyFolder").isEmpty();
  if(archived||legacy||!t.optString("folder").isEmpty()){
   Studio.Menu m=section(t.optString("title")).add("archive",archived?"取消归档":"恢复至列表",()->mark(id,"folder",""));
   if(batch)m.add("select>","批量管理",()->new Batch(a).choose());
   m.show();
   return;
  }
  Studio.Menu m=section(t.optString("title")).add("edit","重命名桌面会话",()->rename(t))
   .add("pin",pin?"取消置顶":"置顶",()->mark(id,"pin",!pin));
  if(batch)m.add("select>","批量管理",()->new Batch(a).choose());
  m.add("|archive","归档",()->mark(id,"folder","archive")).show();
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
  if(!a.resumed||locked||a.turn.isEmpty())return;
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
  if(seen.equals(id+state))return;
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
    String origin=(t.optBoolean("user")?"我":"助手")+" · "+date;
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
  View v=a.timeline.rows.get(target);
  if(v==null){if(a.timeline.earlier.getVisibility()==0){a.load(a.timeline.first);return;}target=-1;return;}
  if(v instanceof Space){a.timeline.window();v=a.timeline.rows.get(target);}target=-1;a.timeline.stick=false;ScrollView sc=a.scroll;
  int delta=offset;offset=0;
  final int fraction=a.timeline.reading.fraction;a.timeline.reading.fraction=0;
  final View focus=v;highlight(focus,a.studio.needle);
  // A cached row can already be attached while its replacement still needs layout.
  Timeline page=a.timeline;
  sc.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
   public boolean onPreDraw(){
    sc.getViewTreeObserver().removeOnPreDrawListener(this);
    if(page!=a.timeline||page.dragging||!focus.isAttachedToWindow())return true;
    page.stick=false;
    sc.scrollTo(0,focus.getTop()+delta+(int)(focus.getHeight()*(fraction/1000f)));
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
  String k="queue"+a.thread;JSONArray q=array(k);String[] names=new String[q.length()+1];names[0]="保存输入框文字到队列";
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
 void history(){
  JSONArray arr=array("alerts");
  String[] names=new String[arr.length()];
  for(int i=0;i<arr.length();i++){JSONObject t=arr.optJSONObject(i);names[i]=t.optString("label")+" · "+t.optString("when")+"\n"+t.optString("title");}
  new ContentPane(a,"通知记录").rows("通知记录",names,true,i->{a.studio.close();open(arr.optJSONObject(i));});
 }
 void overlay(){
  EditText field=a.input("例如 100.90.10.2:18773");field.setSingleLine();field.setText(get("overlay"));
  new Prompt(a).setTitle("异地组网地址").setMessage("仅在系统 VPN 生效时使用这台电脑的虚拟 IPv4 和端口。留空时沿用原地址。")
   .setView(field).setPositiveButton("保存",(d,i)->{
    String value=field.getText().toString().trim();
    if(!value.isEmpty()&&!RoutePolicy.valid(value,true)){a.toast("请输入私网或 100.64–100.127 地址及端口");return;}
    put("overlay",value);LanRoutes.changed();a.toast(value.isEmpty()?"已恢复原地址":"已保存异地组网地址");
   }).setNegativeButton("取消",null).show();
 }
 void pendingList(LinearLayout rows){
  ArrayList<String> ids=new ArrayList<>(),labels=new ArrayList<>();
  for(String key:a.prefs.getAll().keySet())if(key.startsWith("check:")){
   try{
    JSONObject item=new JSONObject(get(key));
    ids.add(key.substring(6));
    labels.add(android.text.format.DateFormat.format("MM-dd HH:mm",item.optLong("at"))+"  "+item.optString("title","新对话"));
   }catch(Exception ignored){}
  }
  if(ids.isEmpty()){a.toast("没有待核实消息");return;}
  rows.addView(a.ui.heading("待核实消息",15));
  for(int n=0;n<ids.size();n++){
   String id=ids.get(n);
   rows.addView(a.ui.menuRow(labels.get(n),"clock",Main.INK,()->recover(id)));
  }
 }
 void recover(String id){
  if(a.sending){a.toast("正在发送，请稍后核对");return;}
  String key="check:"+id,ticket=get(key);
  if(ticket.isEmpty())return;
  String request;
  try{request=new JSONObject(ticket).getString("request");}catch(Exception e){return;}
  api("/delivery",obj("request",request),r->{
   deliveryDialog(id,ticket,r);
  },()->{if(a.resumed&&!locked)a.toast("回执查询未完成，已保留待核实标记");});
 }
 void deliveryDialog(String id,String ticket,JSONObject r){
  String key="check:"+id;
  if(ticket.isEmpty()||!ticket.equals(get(key)))return;
  String state=r.optString("state"),target=r.optString("id",id);
  if("notSent".equals(state)){
   a.prefs.edit().remove(key).remove("receipt"+id).apply();
   if(id.equals(a.thread))a.signal();
   a.ui.withOrigin(null,()->new Prompt(a).setTitle("消息未发送").setMessage(Main.refusalMessage(r.optString("reason"))).setPositiveButton("知道了",null).show());
   return;
  }
  boolean ok="delivered".equals(state);
  Runnable clear=()->{
   if(!ticket.equals(get(key)))return;
   a.prefs.edit().remove(key).remove("receipt"+id).apply();
   a.toast(ok?"已确认送达":"已移除提醒，草稿已保留");
   if(id.equals(a.thread))a.signal();
  };
  String message=ok?"电脑已确认送达，请勿重复发送。":"pending".equals(state)?
   "电脑已收到请求，还没确认消息是否发出。请先查看会话记录，避免重复发送。":"暂时无法确认是否送达，请先核对电脑上的会话记录。";
  Prompt dialog=new Prompt(a).setTitle(ok?"消息已送达":"发送结果待核实").setMessage(message+" 草稿已保留，不会自动重发。");
  if(ok)dialog.setPositiveButton("知道了",(d,i)->clear.run());
  else dialog.setPositiveButton("重新查询",(d,i)->recover(id));
  if(!target.startsWith("new:"))dialog.setNeutralButton("查看记录",(d,i)->{
   if(target.equals(a.thread)){a.bottom();a.refresh();}else open(obj("id",target,"title","核对记录"));
  });
  if(!ok)dialog.setNegativeButton("已核对，移除提醒",(d,i)->a.ui.withOrigin(null,()->
   new Prompt(a).setTitle("移除待核实提醒？").setMessage("只移除本机提醒，不会取消任务或重新发送。如果记录里已有这条消息，请勿再发。")
    .setPositiveButton("移除提醒",(p,j)->clear.run()).setNegativeButton("取消",null).show(true)));
  // A dismissed menu row is not a stable anchor for the next receipt dialog.
  a.ui.withOrigin(null,()->dialog.show(true));
 }
 void info(){
  java.util.function.BooleanSupplier target=a.studio.dialogTarget();
  long start=SystemClock.elapsedRealtime();
  api("/info",obj(),r->{
   if(!target.getAsBoolean())return;
   JSONArray issues=r.optJSONArray("issues");
   String report="手机 "+buildName()+" · 服务 "+r.optString("version")+" · 协议 "+r.optInt("protocol",1)
    +"\nCodex "+r.optString("desktop","未知")+" · "+(r.optBoolean("connected")?"已连接":"不可用")
    +"\n"+(r.optBoolean("readonly")?"只读":"可读写")+" · "+(r.optBoolean("review")?"有审批权限":"仅会话");
   if(issues!=null)for(int i=0;i<issues.length();i++)report+="\n"+issues.optString(i);
   final String copy=report;
   Prompt box=new Prompt(a).setTitle("连接诊断").setMessage(a.link.route+"\n证书已核对 · "+(SystemClock.elapsedRealtime()-start)+" ms\n"+report+(r.optInt("code")>buildCode()?"\n有新版本":""))
    .setPositiveButton("关闭",null).setNegativeButton("复制脱敏报告",(d,i)->{
     a.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Codex LAN",copy));a.toast("已复制诊断报告");
    });
   if(r.optInt("code")>=buildCode())box.setNeutralButton("下载 APK",(d,i)->a.media.fetch("/apk",obj(),"Codex-LAN.apk",false));
   box.show();
  });
 }
 SharedPreferences profiles(){return a.getSharedPreferences("computers",0);}
 void remember(Link l){
  
  profiles().edit().putString(l.pin,obj("host",l.base).toString()).apply();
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
 void computers(){
  if(a.link!=null)remember(a.link);ArrayList<String> pins=new ArrayList<>(profiles().getAll().keySet());pins.remove("active");
  String[] names=new String[pins.size()+1];names[0]="＋ 扫码添加电脑";
  for(int i=0;i<pins.size();i++)try{names[i+1]=new JSONObject(profiles().getString(pins.get(i),"")).getString("host")+(a.link!=null&&pins.get(i).equals(a.link.pin)?" · 当前":"");}catch(Exception ignored){}
  names=java.util.Arrays.copyOf(names,names.length+1);
  names[names.length-1]="同时监听其他已开启通知的电脑 · "+(Watch.allHosts(a,a.prefs)?"开":"关");
  menu("已配对电脑",names,i->{
   if(i==pins.size()+1){
    boolean all=!Watch.allHosts(a,a.prefs);a.getSharedPreferences("alerts-global",0).edit().putBoolean("allHosts",all).apply();
    a.stopService(new Intent(a,Watch.class));if(a.link!=null)Watch.launch(a);a.toast(all?"已开启多电脑提醒，请确保各电脑分别开启通知":"只接收当前电脑提醒");return;
   }
   if(i==0){a.save();a.pair();}else if(a.link==null||!pins.get(i-1).equals(a.link.pin))switchTo(pins.get(i-1));
  });
 }
 void activate(Link l){
  remember(l);SharedPreferences p=l.pin.equals(a.getSharedPreferences("private",0).getString("pin",""))?a.getSharedPreferences("private",0):a.getSharedPreferences("peer-"+l.pin,0);
  p.edit().putString("host",l.base).putString("pin",l.pin).putString("key",l.token).apply();
  switchTo(l.pin);
 }
 static SharedPreferences current(Context c){
  String key=c.getSharedPreferences("computers",0).getString("active","");if(!key.isEmpty()&&key.equals(c.getSharedPreferences("private",0).getString("pin","")))return c.getSharedPreferences("private",0);
  return c.getSharedPreferences(key.isEmpty()?"private":"peer-"+key,0);
 }
 void clearCache(){
  a.media.posters.clear();
  SharedPreferences.Editor e=a.prefs.edit().remove("alerts").remove("transit");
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
  if(s==null)return;
  if(s.length()>400000||get("cache:"+id).equals(s))return;
  String key="cache:"+id;
  ArrayList<String> order=new ArrayList<>(Arrays.asList(get("recent").split(",")));
  order.remove(key);order.add(0,key);
  if(order.size()>8)a.prefs.edit().remove(order.remove(order.size()-1)).apply();
  put("recent",String.join(",",order));put(key,s);
 }
 void offline(){
  if(!a.resumed)return;
  if(a.thread.isEmpty()&&a.list.length()==0){a.list=array("cache:");for(int i=0;i<a.list.length();i++)try{a.list.optJSONObject(i).put("activity","unknown");}catch(Exception ignored){}a.renderList();}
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
    prompting=false;locked=false;a.frame.setVisibility(View.VISIBLE);processNotice();
    if(enable){put("lock","1");a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);a.toast("应用锁已开启");}
    if(a.resumed)a.refresh();
   }
  });
 }
}
