package lan.codex.mobile;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.net.Uri;
import org.json.*;
import java.util.*;

public final class Watch extends Service {
 public static final class Upgrade extends BroadcastReceiver {
  public void onReceive(Context c,Intent it){
   if(!Intent.ACTION_MY_PACKAGE_REPLACED.equals(it.getAction()))return;
   channels(c);
   SharedPreferences p=Workspace.current(c);
   if(p.getBoolean(ENABLED,false)&&!p.getString("key","").isEmpty()&&manager(c).areNotificationsEnabled()){
    try{c.startForegroundService(new Intent(c,Watch.class));}catch(RuntimeException ignored){/* Relaunch from Main if the system restricts background starts. */}
   }
  }
 }
 static final int REQUEST=81;
 static final String ENABLED="watchEnabled", SNAP="watchSnapshot", SERVICE="lan_connection";
 static final String[] kinds={"done","approval","input"}, labels={"任务已完成","需要审批","需要你回复"};
 static volatile String visible="";
 volatile boolean stopped;
 Thread worker;
 NotificationManager nm;
 SharedPreferences prefs;
 volatile String last="";
 static NotificationManager manager(Context c){return c.getSystemService(NotificationManager.class);}
 static void channels(Context c){
  NotificationManager m=manager(c);
  NotificationChannel low=new NotificationChannel(SERVICE,"局域网连接",NotificationManager.IMPORTANCE_LOW);
  low.setShowBadge(false);m.createNotificationChannel(low);
  for(int i=0;i<kinds.length;i++){
   String kind=kinds[i];
   // Keep the original channel and its user settings. Only retire the extra 1.11.28 channels.
   if(m.getNotificationChannel(kind)==null){
    NotificationChannel ch=new NotificationChannel(kind,labels[i],NotificationManager.IMPORTANCE_HIGH);
    ch.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
    m.createNotificationChannel(ch);
   }
   String obsolete=kind+"_qinglu";
   if(m.getNotificationChannel(obsolete)!=null)m.deleteNotificationChannel(obsolete);
  }
 }
 static void start(Main a){
  channels(a);
  if(!manager(a).areNotificationsEnabled()){
   if(Build.VERSION.SDK_INT>=33)a.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},REQUEST);
   else settings(a);
   return;
  }
  a.prefs.edit().putBoolean(ENABLED,true).apply();
  try{a.startForegroundService(new Intent(a,Watch.class));}
  catch(IllegalStateException denied){if(a.resumed)a.toast("系统暂时限制后台服务，请解锁后重新打开应用");}
 }
 static void recover(Main a){
  if(!a.resumed||a.isFinishing()||a.isDestroyed()||a.link==null||a.prefs!=Workspace.current(a)||!a.prefs.getBoolean(ENABLED,false))return;
  KeyguardManager keyguard=a.getSystemService(KeyguardManager.class);
  if(keyguard!=null&&keyguard.isKeyguardLocked())return;
  NotificationManager m=manager(a);if(!m.areNotificationsEnabled())return;
  for(android.service.notification.StatusBarNotification s:m.getActiveNotifications()){
   if(s.getId()==1&&(s.getNotification().flags&Notification.FLAG_FOREGROUND_SERVICE)!=0)return;
  }
  start(a);
 }
 static void settings(Main a){
  a.startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,a.getPackageName()));
 }
 static void stop(Main a){
  a.prefs.edit().putBoolean(ENABLED,false).remove(SNAP).apply();
  a.stopService(new Intent(a,Watch.class));manager(a).cancelAll();
 }
 static boolean warning(Main a){
  if(!a.prefs.getBoolean(ENABLED,false))return false;
  if(!manager(a).areNotificationsEnabled())return true;
  for(String kind:kinds){
   NotificationChannel ch=manager(a).getNotificationChannel(kind);
   if(ch!=null&&ch.getImportance()==0)return true;
  }
  long beat=a.prefs.getLong("heartbeat",0);
  return beat>0&&System.currentTimeMillis()-beat>35000;
 }
 static String status(Main a){
  long beat=a.prefs.getLong("heartbeat",0);
  boolean on=a.prefs.getBoolean(ENABLED,false),allowed=manager(a).areNotificationsEnabled();
  boolean power=a.getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(a.getPackageName());
  String status="通知权限 · "+(allowed?"已允许":"未允许")+"\n常驻提醒 · "+(on?"已开启":"已关闭")
   +"\n上次心跳 · "+(beat==0?"尚无记录":android.text.format.DateFormat.format("MM-dd HH:mm:ss",beat))
   +"\n后台省电 · "+(power?"已豁免":"可能限制提醒")
   +"\n"+(on&&System.currentTimeMillis()-beat>35000?"连接可能已中断，解锁后将重试。":"审批和问答等待 5 分钟后再提醒一次。");
  for(int i=0;i<kinds.length;i++){
   NotificationChannel ch=manager(a).getNotificationChannel(kinds[i]);
   if(ch!=null&&ch.getImportance()==0)status+="\n"+labels[i]+"频道已关闭";
  }
  return status;
 }
 static void controls(Main a,LinearLayout rows){
  channels(a);
  TextView info=a.txt(status(a),13,a.GREY,false);a.pad(info,10,6);rows.addView(info);
  a.ws.toggleRow(rows,"后台通知",ENABLED,false,()->{
   if(a.prefs.getBoolean(ENABLED,false))stop(a);else start(a);
   info.setText(status(a));
  });
  a.ws.toggleRow(rows,"仅提醒审批和问答","urgentOnly",false,()->
   a.prefs.edit().putBoolean("urgentOnly",!a.prefs.getBoolean("urgentOnly",false)).apply());
  rows.addView(a.ui.menuRow("预览应用内通知 · 清露","volume",a.INK,()->{
   a.studio.close();
   a.banners.preview();
  }));
  rows.addView(a.ui.menuRow("多设备通知优先级","monitor",a.INK,()->priority(a)));
  rows.addView(a.ui.menuRow("系统通知设置","bell",a.INK,()->settings(a)));
 }
 static void priority(Main a){
  android.app.Dialog parent=a.studio.sheet;
  a.ws.api("/alert-primary",Workspace.obj(),r->{
   if(parent==null||!parent.isShowing()||a.studio.sheet!=parent)return;
   boolean mine=r.optBoolean("primary");
   new Prompt(a).over(parent).setTitle("多设备通知优先级").setMessage((mine?"本机优先":r.optBoolean("configured")?"其他设备优先":"自动选择最先响应的设备")+"。同一台电脑的同一提醒只发一次。优先设备没有响应时由其他设备接收。")
    .setPositiveButton(mine?"取消本机优先":"设为优先设备",(d,i)->a.ws.api("/alert-primary",Workspace.obj("enable",!mine),ok->a.toast(mine?"已取消本机优先":"已设为优先设备")))
    .setNegativeButton("返回",null).show();
  });
 }
 static void show(Main a){
  channels(a);
  boolean on=a.prefs.getBoolean(ENABLED,false)&&manager(a).areNotificationsEnabled();
  new Prompt(a).setTitle("后台通知")
   .setMessage("任务完成、需要审批或回复时提醒。点击直达会话。\n\n开启后会显示常驻连接通知。请保持同一局域网。若锁屏后提醒延迟，请检查系统通知和省电限制。")
   .setPositiveButton(on?"关闭提醒":"开启提醒",(d,i)->{if(on)stop(a);else start(a);})
   .setNeutralButton("系统设置",(d,i)->settings(a)).setNegativeButton("返回",null).show();
 }
 static boolean allHosts(Context c,SharedPreferences active){
  return c.getSharedPreferences("alerts-global",0).getBoolean("allHosts",active.getBoolean("allHosts",false));
 }
 static void launch(Main a){
  if(a.link==null)return;
  SharedPreferences global=a.getSharedPreferences("alerts-global",0);
  if(!global.contains("allHosts")&&a.prefs.contains("allHosts"))global.edit().putBoolean("allHosts",a.prefs.getBoolean("allHosts",false)).apply();
  if(a.prefs.getBoolean(ENABLED,false)&&manager(a).areNotificationsEnabled()){start(a);return;}
  channels(a);
  if(!a.prefs.contains(ENABLED)){
   a.frame.post(()->{
    if(!a.resumed||a.ws.locked||a.isFinishing()||a.prefs.contains(ENABLED))return;
    a.prefs.edit().putBoolean(ENABLED,false).apply();show(a);
   });
  }
 }
 static void open(Main a,Intent it){
  if(it==null||!"lan.codex.mobile.NOTICE".equals(it.getAction())||a.link==null)return;
  String id=it.getStringExtra("target");
  String pin=it.getStringExtra("profile");
  if(pin==null||!pin.matches("[a-f0-9]{64}")||id==null||!id.matches("[-a-f0-9]{36}"))return;
  String expected=it.getStringExtra("expected");
  it=new Intent(a,Main.class).setAction("lan.codex.mobile.NOTICE").putExtra("target",id).putExtra("profile",pin).putExtra("expected",expected);
  if(a.ws.locked){a.ws.pendingNotice=it;return;}
  Intent notice=it;
  if(!pin.equals(a.link.pin)&&a.ws.profiles().contains(pin)){
   a.setIntent(new Intent(a,Main.class));a.ws.confirm("切换至另一台已配对电脑查看提醒？",()->{
    if(a.sending){a.toast("请等待发送结束再切换");return;}
    a.save();a.version++;a.stopService(new Intent(a,Watch.class));
    a.ws.profiles().edit().putString("active",pin).apply();a.ws.pendingNotice=notice;a.recreate();
   });return;
  }
  if(!a.link.pin.equals(pin))return;
  a.setIntent(new Intent(a,Main.class));
  try{
   JSONObject cached=new JSONObject(a.prefs.getString(SNAP,"{}")).getJSONObject(id);
   Main owner=a;
   if(a.deck.wide()&&a.deck.active()){
    a.deck.full(cached);
    if(a.deck.page(id)!=null)owner=a.deck.page(id);
    if(!id.equals(owner.thread))return;
   }else{a.save();a.projectName=cached.getString("project");a.chat(cached);}
   owner.ws.notice=id;owner.ws.expectedNotice=expected==null?cached.optString("state"):expected;owner.ws.read();
   clearNotice(manager(a),a.prefs,id);manager(a).cancel(pin+id,3);
  }catch(Exception e){a.toast("会话已不在列表中");}
 }
 PendingIntent action(String id){return action(id,"");}
 PendingIntent action(String id,String expected){
  Intent i=new Intent(this,Main.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
  if(id!=null)i.setAction("lan.codex.mobile.NOTICE").setData(Uri.parse("codexlan://thread/"+id+"/"+Uri.encode(expected))).putExtra("expected",expected).putExtra("target",id).putExtra("profile",prefs.getString("pin",""));
  return PendingIntent.getActivity(this,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
 }
 Notification connection(String text){
  return new Notification.Builder(this,SERVICE).setSmallIcon(getResources().getIdentifier("notice","drawable",getPackageName())).setContentTitle("Codex LAN")
   .setContentText(text).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).setContentIntent(action(null)).build();
 }
 void status(String text){
  if(!stopped&&!last.equals(text)){last=text;nm.notify(1,connection(text));}
 }
 static boolean claim(SharedPreferences prefs,JSONObject o,boolean reminder){
  try{
   Link link=new Link(prefs.getString("host",""),prefs.getString("pin",""));link.token=prefs.getString("key","");
   return claim(link,o,reminder);
  }catch(Exception offline){return true;}
 }
 static boolean claim(Link link,JSONObject o,boolean reminder){
  String state=o.optString("state",Changes.state(o.optString("turn"),o.optString("status"),o.optString("activity")));
  try{
   return link.post("/alert-claim",Workspace.obj("id",o.optString("id"),"state",state,"progressAt",o.optLong("progressAt"),"reminder",reminder)).optBoolean("show",true);
  }catch(Exception offline){return true;} // Prefer a duplicate over a lost approval.
 }
 void post(JSONObject o,String kind,boolean reminder){
  String id=o.optString("id");
  if(id.equals(visible)||prefs.getBoolean("mute:"+o.optString("projectKey"),false)||kind.equals("done")&&prefs.getBoolean("urgentOnly",false))return;
  NotificationChannel channel=nm.getNotificationChannel(kind);
  if(channel!=null&&channel.getImportance()==0)return;
  if(!nm.areNotificationsEnabled()||!claim(prefs,o,reminder)||stopped||id.equals(visible)||prefs!=Workspace.current(this))return;
  String label=labels[Arrays.asList(kinds).indexOf(kind)];
  dispatch(prefs,o,kind,reminder,null,()->!stopped&&prefs==Workspace.current(this)&&!id.equals(visible),
   ()->systemAlert(o,kind,label));
 }
 // Serialize lifecycle checks and delivery, including callbacks arriving after a pause.
 static final Handler ui=new Handler(Looper.getMainLooper());
 static final NoticePolicy policy=new NoticePolicy();
 static void dispatch(SharedPreferences source,JSONObject row,String kind,boolean reminder,Intent peer,
                      java.util.function.BooleanSupplier valid,Runnable background){
  ui.post(()->{
   if(!valid.getAsBoolean())return;
   Main a=front;
   String pin=source.getString("pin","");
   String id=row.optString("id");
   boolean foreground=a!=null&&a.resumed;
   if(foreground&&peer==null&&a.prefs!=source)return;
   NoticePolicy.Route route=policy.route(pin,id,row.optString("turn"),kind,reminder,SystemClock.elapsedRealtime(),
    foreground,peer==null&&id.equals(visible));
   if(route==NoticePolicy.Route.IGNORE)return;
   if(route==NoticePolicy.Route.SYSTEM){background.run();return;}
   NotificationManager m=manager(a);
   if(peer==null){m.cancel(id,2);m.cancel(replyTag(source,id,row.optString("turn")),2);}
   m.cancel(pin+id,3);
   a.banners.offer(row,kind,peer);
  });
 }
 static String replyTag(SharedPreferences p,String id,String turn){
  return "reply:"+p.getString("pin","")+":"+id+":"+turn;
 }
 static void clearNotice(NotificationManager manager,SharedPreferences p,String id){
  manager.cancel(id,2);
  try{
   JSONObject row=new JSONObject(p.getString(SNAP,"{}")).optJSONObject(id);
   if(row!=null)manager.cancel(replyTag(p,id,row.optString("turn")),2);
  }catch(JSONException ignored){}
 }
 static void replyStatus(SharedPreferences p,String id,String turn,boolean done){
  // Android may keep an inline reply spinning after cancel alone.
  NotificationManager m=manager(LanRoutes.app);
  String tag=replyTag(p,id,turn);
  try{
   for(android.service.notification.StatusBarNotification s:m.getActiveNotifications()){
    if(s.getId()!=2||!tag.equals(s.getTag()))continue;
    Notification n=Notification.Builder.recoverBuilder(LanRoutes.app,s.getNotification())
     .setOnlyAlertOnce(true).setRemoteInputHistory(new CharSequence[]{done?"已送达电脑":"正在发送…"})
     .setActions(new Notification.Action[0]).setTimeoutAfter(done?800:30000).build();
    m.notify(tag,2,n);
    if(done)new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->m.cancel(tag,2),450);
    return;
   }
  }catch(RuntimeException ignored){}
  if(done)m.cancel(tag,2);
 }
 void systemAlert(JSONObject o,String kind,String label){
  String id=o.optString("id");
  PendingIntent open=action(id,o.optString("state"));
  Notification pub=new Notification.Builder(this,kind).setSmallIcon(getResources().getIdentifier("notice","drawable",getPackageName())).setContentTitle("Codex LAN").setContentText(label).build();
  Notification.Builder builder=new Notification.Builder(this,kind).setGroup("computer-"+prefs.getString("pin","")).setSmallIcon(getResources().getIdentifier("notice","drawable",getPackageName()))
   .setContentTitle(label+" · "+o.optString("project")).setContentText(o.optString("title"))
   .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(pub).setContentIntent(open)
   .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,kind.equals("approval")?"查看审批":kind.equals("input")?"回答问题":"查看结果",open).build())
   .setAutoCancel(true).setCategory(Notification.CATEGORY_STATUS);
  if(kind.equals("done")&&prefs.getString("lock","").isEmpty()){
   String turn=o.optString("turn");
   Intent reply=new Intent(this,Quick.class).setAction("lan.codex.REPLY").setData(Uri.parse("codexlan://reply/"+id+"/"+turn))
    .putExtra("id",id).putExtra("turn",turn).putExtra("pin",prefs.getString("pin",""));
   PendingIntent pending=PendingIntent.getBroadcast(this,0,reply,PendingIntent.FLAG_ONE_SHOT|PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0));
   Notification.Action.Builder quick=new Notification.Action.Builder((android.graphics.drawable.Icon)null,"直接回复",pending)
    .addRemoteInput(new RemoteInput.Builder("text").setLabel("发送至当前会话").build());
   if(Build.VERSION.SDK_INT>=31)quick.setAuthenticationRequired(true);
   builder.addAction(quick.build());
  }
  nm.notify(kind.equals("done")?replyTag(prefs,id,o.optString("turn")):id,2,builder.build());
 }
 void accept(JSONArray rows)throws Exception{
  String raw=prefs.getString(SNAP,null);
  JSONObject prev=new JSONObject(raw==null?"{}":raw),next=new JSONObject();
  Map<String,String> alerts=new LinkedHashMap<>();
  Set<String> clear=new HashSet<>();
  for(int i=0;i<rows.length();i++){
   JSONObject r=rows.getJSONObject(i);
   String id=r.getString("id");
   JSONObject old=prev.optJSONObject(id);
   String before=old==null?"":old.optString("state");
   String state=Changes.state(r.optString("turn"),r.optString("status"),r.optString("activity"));
   String event=Changes.event(before,state,raw==null);
   if(!before.equals(state)||state.endsWith("|done")&&r.has("unread")&&!r.optBoolean("unread"))clear.add(id);
   if(!event.isEmpty()&&(!event.equals("done")||r.optBoolean("unread",true)))alerts.put(id,event);
   long since=state.equals(before)&&old!=null?old.optLong("since",System.currentTimeMillis()):System.currentTimeMillis();
   boolean reminded=state.equals(before)&&old!=null&&old.optBoolean("reminded");
   next.put(id,new JSONObject().put("since",since).put("reminded",reminded).put("id",id).put("turn",r.optString("turn")).put("project",r.optString("project")).put("title",r.optString("title")).put("state",state)
    .put("progressAt",r.optLong("progressAt")).put("projectKey",r.opt("projectKey")).put("durationMs",r.opt("durationMs")).put("started",r.opt("started")).put("finished",r.opt("finished")));
  }
  for(Iterator<String> it=prev.keys();it.hasNext();){String id=it.next();if(!next.has(id))clear.add(id);}
  if(stopped||prefs!=Workspace.current(this)||!prefs.getBoolean(ENABLED,false))return;
  prefs.edit().putString(SNAP,next.toString()).apply();
  Main current=front;
  if(current!=null&&current.prefs==prefs&&!clear.isEmpty())current.h.post(()->{
   if(front==current)for(String id:clear)current.banners.remove(id);
  });
  for(String id:clear){
   nm.cancel(id,2);nm.cancel(prefs.getString("pin","")+id,3);
   JSONObject old=prev.optJSONObject(id);
   if(old!=null)nm.cancel(replyTag(prefs,id,old.optString("turn")),2);
  }
  for(String id:alerts.keySet())post(next.getJSONObject(id),alerts.get(id),false);
 }
 void reminders()throws Exception{
  long now=System.currentTimeMillis();
  JSONObject data=new JSONObject(prefs.getString(SNAP,"{}"));
  boolean changed=false;
  for(Iterator<String> it=data.keys();it.hasNext();){
   String id=it.next();JSONObject item=data.optJSONObject(id);String state=item.optString("state");
   if(!id.equals(visible)&&Changes.reminder(state,item.optLong("since"),now,item.optBoolean("reminded"))){
    post(item,state.endsWith("|approval")?"approval":"input",true);item.put("reminded",true);changed=true;
   }
  }
  if(changed)prefs.edit().putString(SNAP,data.toString()).apply();
 }
 static volatile Main front;JSONObject events=new JSONObject();
 void delta(JSONObject page)throws Exception{
  if(stopped||!page.has("rows")||prefs!=Workspace.current(this))return;
  if(page.optBoolean("initial"))events=new JSONObject();JSONObject map=events;
  JSONArray changes=page.getJSONArray("rows"),gone=page.getJSONArray("removed");
  for(int n=0;n<gone.length();n++)map.remove(gone.getString(n));
  for(int n=0;n<changes.length();n++){JSONObject item=changes.getJSONObject(n);map.put(item.getString("id"),item);}
  
  JSONArray rows=new JSONArray();for(Iterator<String> it=map.keys();it.hasNext();)rows.put(map.get(it.next()));
  accept(rows);
  Main a=front;
  if(a!=null&&a.prefs==prefs)a.h.post(()->{if(front==a&&a.resumed&&a.prefs==prefs){a.handoff.hint(changes);a.signal();}});
 }
 int failures;
 static volatile Watch runningService;
 final Object retryLock=new Object();
 static void networkAvailable(){
  Watch service=runningService;
  if(service!=null)synchronized(service.retryLock){service.retryLock.notifyAll();}
 }
 final BroadcastReceiver wake=new BroadcastReceiver(){
  public void onReceive(Context c,Intent intent){
   synchronized(retryLock){retryLock.notifyAll();}
  }
 };
 void runWatch(){
  while(!stopped){
   try{
    if(!nm.areNotificationsEnabled()||!prefs.getBoolean(ENABLED,false)){stopSelf();return;}
    Link link=new Link(prefs.getString("host",""),prefs.getString("pin",""));
    link.token=prefs.getString("key","");
    long route=LanRoutes.generation;
    link.request("/events",new JSONObject(),page->{
     if(stopped||prefs!=Workspace.current(this))return false;
     try{
      QuickRecovery.resume(prefs);
      delta(page);
      long now=System.currentTimeMillis();
      if(now-prefs.getLong("heartbeat",0)>=10000||failures>0){
       prefs.edit().putLong("heartbeat",now).apply();reminders();
      }
      failures=0; // A healthy feed may never return from request().
      status("已连接电脑 · 正在接收任务提醒");return true;
     }catch(Exception e){return false;}
    });
    if(stopped||prefs!=Workspace.current(this))return;
    if(route!=LanRoutes.generation)continue;
    throw new java.io.EOFException();
   }catch(Exception e){
    if(stopped)return;
    if("HTTP401".equals(e.getMessage())){
     prefs.edit().remove(SNAP).putBoolean(ENABLED,false).apply();nm.cancelAll();stopSelf();return;
    }
    prefs.edit().remove("heartbeat").apply();
    failures=Math.min(6,failures+1);
    android.util.Log.i("LanWatch","retry "+failures+" "+e.getClass().getSimpleName());
    if(failures>=2){
     if(failures==2)prefs.edit().putString("lastDisconnect",new java.text.SimpleDateFormat("MM/dd HH:mm",Locale.CHINA).format(new Date())+" · "+e.getClass().getSimpleName()).apply();
     status(failures>=6?"电脑已断开 · 请检查网络或托盘":"等待电脑连接 · 自动重试");
     try{Link l=new Link(prefs.getString("host",""),prefs.getString("pin",""));l.token=prefs.getString("key","");Link.discover(prefs,l);}catch(Exception ignored){}
    }
    try{synchronized(retryLock){
     if(!stopped)retryLock.wait(Math.min(30000L,1000L<<(failures-1)));
    }}catch(InterruptedException ex){return;}
   }
  }
 }
 public void onCreate(){
  super.onCreate();nm=manager(this);prefs=Workspace.current(this);channels(this);
  startForeground(1,connection("正在连接电脑…"));
  if(allHosts(this,prefs)){
   for(String pin:getSharedPreferences("computers",0).getAll().keySet())if(pin.matches("[a-f0-9]{64}")&&!pin.equals(prefs.getString("pin",""))){
    PeerAlerts peer=new PeerAlerts(this,pin);new Thread(peer::run,"OtherPC").start();
   }
  }
  registerReceiver(wake,new IntentFilter(Intent.ACTION_USER_PRESENT));
  runningService=this;worker=new Thread(this::runWatch,"LanWatch");worker.start();
 }
 public int onStartCommand(Intent i,int flags,int startId){
  if(startId>1&&prefs==Workspace.current(this)&&prefs.getBoolean(ENABLED,false)){
   startForeground(1,connection(last.isEmpty()?"正在连接电脑…":last));
  }
  return START_STICKY;
 }
 public void onDestroy(){stopped=true;if(runningService==this)runningService=null;unregisterReceiver(wake);if(worker!=null)worker.interrupt();super.onDestroy();}
 public IBinder onBind(Intent intent){return null;}
}
