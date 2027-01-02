package lan.codex.mobile;
import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.text.*;
import android.text.style.*;
import android.widget.*;
import org.json.*;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.regex.*;

public class Main extends Activity {
 Main host;
 Main windowOwner(){return host==null?this:host;}
 ChatDeck workspaceDeck(){return windowOwner().deck;}
 public boolean hasWindowFocus(){return host==null?super.hasWindowFocus():host.hasWindowFocus()&&frame!=null&&frame.isShown();}
 public View getCurrentFocus(){return host==null?super.getCurrentFocus():frame==null?null:frame.findFocus();}
 final android.util.SparseArray<FullChat.Result> results=new android.util.SparseArray<>();
 int nextResult=1024;
 int registerResult(Main target,int code){
  if(nextResult>=65535)throw new IllegalStateException("Too many result requests");
  results.put(nextResult,new FullChat.Result(target,code));return nextResult++;
 }
 public void startActivityForResult(Intent intent,int code){
  if(host==null){super.startActivityForResult(intent,code);return;}
  host.startActivityForResult(intent,code<0?code:host.registerResult(this,code));
 }
 void permission(String[] names,int code){
  if(host==null)requestPermissions(names,code);
  else host.requestPermissions(names,host.registerResult(this,code));
 }
 final ChatDeck deck=new ChatDeck(this);
 static int INK,GREY,LIGHT,GREEN,WHITE;
 final CompletionBanner banners=new CompletionBanner(this);
 final Ui ui=new Ui(this);
 final SendRecovery delivery=new SendRecovery(this);
 final Handoff handoff=new Handoff(this);
 final Transit transit=new Transit(this);
 final Board board=new Board(this);
 final Library library=new Library(this);
 final Workspace ws=new Workspace(this);
 final ComputerPicker computers=new ComputerPicker(this);
 final Tablet tablet=new Tablet(this);
 final Mobile mobile=new Mobile(this);
 final Studio studio=new Studio(this);
 final FileDesk files=new FileDesk(this);
 final Media media=new Media(this);
 static boolean dark;
 void palette(){
  prefs=Workspace.current(this);studio.init();
  String t=ws.get("theme");dark=t.equals("2")||!t.equals("1")&&(getResources().getConfiguration().uiMode&48)==32;
  setTheme(dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  INK=dark?0xfff3f4f6:0xff191b20;GREY=dark?0xffaaaeb8:0xff686d78;
  LIGHT=dark?0xff292b30:0xfff2f3f6;WHITE=dark?0xff16171a:0xffffffff;
  GREEN=dark?0xff60d5b0:0xff08795e;AMBER=dark?0xffffbd74:0xffa45b0e;BLUE=dark?0xff91b5ff:0xff3368d9;
  ui.theme();
 }
 final Handler h=new Handler(Looper.getMainLooper());
 final ExecutorService io=Executors.newSingleThreadExecutor();
 Dictation dictation;
 Composer composer;
 protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request>=1024){
   FullChat.Result r=results.get(request);results.remove(request);
   if(r!=null&&r.valid(this))r.owner.onActivityResult(r.code,result,data);
   return;
  }
  if(request==88||request==89){media.result(request,result,data);return;}
  if(composer!=null&&result==RESULT_OK&&data!=null&&request>=41&&request<=42)composer.result(request,data);
 }
 Figures figures;
 final Quota quota=new Quota(this);
 Timeline timeline;
 QuestionPanel questions;
 ApprovalPanel approvals;
 SharedPreferences prefs;Link link;
 final java.util.Map<String,Integer> sidePositions=new java.util.HashMap<>();
 LinearLayout frame,column,root,body,bar; SideList sidebar;long lastList;ScrollView scroll;TextView status; ImageView send,directoryButton;EditText editor,eSearch;
 String etag="",screen="",thread="",title="",turn="",phase="",signature="",query="";
 JSONArray list=new JSONArray(),projectRows;
 boolean resumed,busy,sending;
 volatile int version;
 // Keep the new conversation independent of a previous HTTP read and of the command queue.
 final ExecutorService reads=Executors.newFixedThreadPool(2);
 final ExecutorService previews=Executors.newSingleThreadExecutor();
 int dp(int d){return (int)(getResources().getDisplayMetrics().density*d+.5);}
 GradientDrawable bg(int color,int r){GradientDrawable b=new GradientDrawable();b.setColor(color);b.setCornerRadius(dp(r));return b;}
 LinearLayout box(boolean vertical){LinearLayout v=new LinearLayout(this);v.setOrientation(vertical?1:0);v.setGravity(vertical?Gravity.START:Gravity.CENTER_VERTICAL);return v;}
 void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
 void add(ViewGroup v,View child,int w,int ht){v.addView(child,w>0?dp(w):w,ht>0?dp(ht):ht);}
 void fill(LinearLayout v,View c){boolean col=v.getOrientation()==1;v.addView(c,new LinearLayout.LayoutParams(col?-1:0,col?0:-2,1));}
 TextView txt(String s,int size,int color,boolean bold){
  TextView v=new TextView(this);v.setText(s);v.setTextColor(color);v.setTextSize(size);v.setIncludeFontPadding(false);v.setLineSpacing(dp(2),1.05f);
  if(bold)v.setTypeface(Typeface.create("sans-serif-medium",0));return v;
 }
 TextView button(String s,int bg,int color,Runnable r){
  TextView v=txt(s,16,color,true);v.setGravity(17);v.setBackground(ui.touch(bg,24));Ui.click(v,x->ui.from(x,r));return v;
 }
 EditText input(String hint){
  EditText e=new EditText(this);e.setBackground(null);e.setTextColor(INK);e.setHintTextColor(ui.hint);e.setTextSize(16);e.setHint(hint);e.setPadding(0,0,0,0);return e;
 }
 void gap(LinearLayout l,int n){add(l,new Space(this),1,n);}
 void copyText(String s){
  ((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Codex",s));
  if(Build.VERSION.SDK_INT<33)toast("已复制");
 }
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
 void hide(){
  Main window=windowOwner();
  if(window.deck.active()&&window.deck.wide()&&window.getCurrentFocus() instanceof EditText&&!column.hasFocus())return;
  ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(root.getWindowToken(),0);}
 final java.util.Map<String,Composer.Extras> extras=new java.util.HashMap<>();
 void clearExtras(String id,String files,String outgoing,String draft){
  Composer.Extras saved=extras.get(id);
  if(saved!=null&&files.equals(SendRecovery.files(saved.files))&&outgoing.equals(SendRecovery.digest(Studio.quoted(saved.quote,draft)))){
   extras.remove(id);saved.discard();
  }
 }
 void reset(String mode){reset(mode,false);}
 void reset(String mode,boolean retain){
  if(!retain)deck.clear();
  computers.close();computers.heading=null;
  h.removeCallbacks(handoff.saveLater);handoff.resetStatus();messageTag="";expectedRev=0;

  banners.clear();
  drawerGesture.reset();mobile.detach();
  if(composer!=null){composer.mode.remember();composer.mode.leave();column.removeView(composer.surface);composer.stash();}
  tablet.spaceHold.clear();
  if(dictation!=null)dictation.cancel();
  if(timeline!=null){timeline.quoteSwipe.reset();timeline.stop();timeline=null;}
  if(questions!=null)questions.persist();questions=null;
  ws.closeInfo();studio.detach();studio.last=null;ws.target=-1;ws.offset=0;ws.seen="";ws.notice="";ws.expectedNotice="";if(ws.drawer!=null)ws.drawer.dismiss();composer=null;approvals=null;hide();version++;busy=false;media.reset();screen=mode;if(host==null)Watch.visible="";
  if(mode.equals("chat")&&mobile.showLeft()){
   if(sidebar==null){sidebar=new SideList(this);frame.addView(sidebar,0,new LinearLayout.LayoutParams(dp(mobile.leftWidth()),-1));}
  }else if(sidebar!=null){frame.removeView(sidebar);sidebar=null;}
  root.removeAllViews();root.animate().cancel();root.setAlpha(1);root.setTranslationY(0);root.setTranslationX(0);send=null;eSearch=null;library.detach();signature="";etag="";status=null;editor=null;
  bar=box(false);pad(bar,8,2);add(root,bar,-1,64);
  body=box(true);scroll=mode.equals("list")?new RefreshList(this):mode.equals("chat")?new Timeline.ChatScroll(this):new ScrollView(this);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);scroll.addView(body,-1,-2);fill(root,scroll);
 }
 void header(String text,boolean back){
  directoryButton=null;
  if(sidebar!=null&&tablet.split()&&link!=null)computers.attach(sidebar);
  if(back){
   if(sidebar==null&&host==null)add(bar,ui.action("menu","会话抽屉",23,INK,ws::panel),46,48);
   else if(host!=null||tablet.split())space(bar,8);
   else add(bar,ui.action("back","返回项目列表",23,INK,()->{save();home();}),46,48);
  }else{
   space(bar,12);ImageView logo=new ImageView(this);logo.setImageResource(getApplicationInfo().icon);
   logo.setBackground(bg(INK,12));logo.setClipToOutline(true);add(bar,logo,38,38);
  }
  LinearLayout b=box(true);pad(b,back?5:11,0);b.setBackground(ui.touch(0,12));fill(bar,b);
  TextView t=ui.heading(text,back?17:20);one(t);b.addView(t);
  gap(b,2);
  if(status==null){status=txt("正在连接…",12,GREY,false);one(status);}
  else if(status.getParent()!=null)((ViewGroup)status.getParent()).removeView(status);
  if(back){
   LinearLayout details=box(false);
   projectLabel=txt("",13,GREY,true);one(projectLabel);showProject();
   fill(details,projectLabel);fill(details,status);b.addView(details);
   if(tablet.landscape()){
    bar.setVisibility(View.GONE);
    workspaceDeck().bar.update(thread,null);
    return;
   }
  }else b.addView(status);

  if(back){
   boolean draft=thread.startsWith("new:");
   ui.trail(t,"down",GREY,13);
   b.setTooltipText(draft?"选择项目":"查看会话信息");
   b.setOnLongClickListener(v->{
    new Prompt(this).setTitle("会话归属").setMessage(projectLabel.getText()).setPositiveButton("关闭",null).show();
    return true;
   });
   Ui.click(b,v->ui.from(v,()->{if(sending&&!transit.active.isEmpty())transit.show();else if(draft)Composer.pick(this);else ws.conversationInfo();}));
   if(mobile.wide()&&!tablet.split())add(bar,ui.action("columns","调整分栏",23,INK,mobile::layout),46,48);
   if(!draft){
    // The first header is built before the timeline. Resolve the current page on tap.
    directoryButton=ui.action("queue","问题目录",21,INK,()->{if(timeline!=null)timeline.directory.show();});
    directoryButton.setOnLongClickListener(v->{if(timeline!=null)timeline.directory.previous();return true;});
    add(bar,directoryButton,44,48);
    updateDirectory();
   }
   if(!draft&&!mobile.viewOnly)add(bar,mobile.newChat=ui.action("compose","新对话",22,INK,()->Composer.fromConversation(this)),44,48);
  }else{
   if(link!=null){
    computers.heading=t;t.setText(computers.current());ui.trail(t,"down",GREY,14);
    b.setContentDescription("切换电脑");Ui.click(b,v->computers.toggle());
   }else b.setBackground(null);
   add(bar,new QuotaBadge(this,true),-2,48);space(bar,3);
  }
  if(!back||!thread.startsWith("new:"))add(bar,ui.action("more","更多操作",23,INK,ws::options),44,48);
 }
 void updateDirectory(){
  if(directoryButton!=null)directoryButton.setVisibility(mobile.viewOnly||questions!=null&&questions.form!=null?View.GONE:View.VISIBLE);
 }
 void connection(){
  boolean alert=liveKnown&&Watch.warning(this);
  status.setText(alert?"通知异常 · 点此检查":liveKnown?"已连接":"实时状态暂不可用");
  Ui.click(status,alert?v->ws.notifications():null);status.setClickable(alert);
  status.setTextColor(liveKnown&&!alert?GREY:AMBER);
  ui.lead(status,"dot",liveKnown&&!alert?GREY:AMBER,7,5);
 }
 void options(){
  new Prompt(this).setTitle("Codex LAN").setMessage("已配对电脑  "+link.base+"\n仅显示本机对话 · 连接已加密\n运行状态以桌面端为准")
   .setPositiveButton("关闭",null)
   .setNegativeButton("解除配对",(d,i)->{Watch.stop(this);Link old=link;io.execute(()->{try{old.post("/unpair",new JSONObject());}catch(Exception ignored){h.post(()->toast("电脑暂时不可达，请在托盘撤销此设备"));}});ws.profiles().edit().remove(old.pin).apply();DraftFiles.forget(this);prefs.edit().clear().apply();link=null;list=new JSONArray();hasSnapshot=false;pair();}).show();
 }
 // Reuse live draft parts on configuration changes before falling back to disk.
 // A send in flight is owned by the receipt journal.
 public Object onRetainNonConfigurationInstance(){
  if(composer==null||!thread.startsWith("new:")||sending||prefs.contains("check:"+thread)||
     !Workspace.current(this).equals(prefs))return null;
  return new Composer.Extras(composer);
 }
 public void onCreate(Bundle b){
  if(getParent() instanceof Main)host=(Main)getParent();
  palette();super.onCreate(b);tablet.init();
  if(host==null)io.execute(ws::discardLegacyAlerts);
  if(b!=null&&b.containsKey("camera")){media.cameraUri=android.net.Uri.parse(b.getString("camera"));media.cameraThread=b.getString("cameraThread");}getWindow().setStatusBarColor(WHITE);getWindow().setNavigationBarColor(WHITE);getWindow().getDecorView().setSystemUiVisibility(dark?0:8208);figures=new Figures(this);frame=box(false);frame.setBackgroundColor(WHITE);column=new LinearLayout(this){
   protected void onMeasure(int width,int height){
    if(composer!=null){
     height=composer.motion.measure(width,height);
     composer.mode.available=MeasureSpec.getSize(height);
    }
    if(questions!=null&&questions.listening!=null)
     questions.listening.reserve(MeasureSpec.getSize(width),MeasureSpec.getSize(height));
    if("list".equals(screen))library.center(MeasureSpec.getSize(width));
    super.onMeasure(width,height);
   }
  };
  column.setOrientation(LinearLayout.VERTICAL);root=box(true);root.setFocusableInTouchMode(true);fill(column,root);
  LinearLayout.LayoutParams page=new LinearLayout.LayoutParams(0,-1,1);page.gravity=Gravity.TOP;frame.addView(column,page);
  if(host!=null){FullChat.create(this,host);return;}
  ChatHeight.install(this);
  setContentView(frame);if(!ws.get("lock").isEmpty()){ws.locked=true;frame.setVisibility(View.INVISIBLE);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);}
  try{link=new Link(prefs.getString("host",""),prefs.getString("pin",""));link.token=prefs.getString("key","");
   Object retained=getLastNonConfigurationInstance();
   if(retained instanceof Composer.Extras){
    if(b!=null&&link.pin.equals(b.getString("profile"))&&b.getString("last","").startsWith("new:"))
     extras.put(b.getString("last"),(Composer.Extras)retained);
    else ((Composer.Extras)retained).discard();
   }
   if(tablet.split()&&b!=null&&link.pin.equals(b.getString("profile"))&&b.containsKey("last"))
    folded.addAll(prefs.getStringSet("folded",java.util.Collections.emptySet()));
   else home();
   if(b!=null&&link.pin.equals(b.getString("profile"))&&b.containsKey("last")){projectName=b.getString("project","");chat(new JSONObject().put("id",b.getString("last")).put("projectKey",b.getString("projectKey","")).put("title",b.getString("title")));}
   if(b==null){Watch.open(this,getIntent());files.incoming(getIntent());}else if(b.containsKey("pendingNotice")){ws.pendingNotice=b.getParcelable("pendingNotice");ws.processNotice();}else if(getIntent()!=null&&"lan.codex.mobile.NOTICE".equals(getIntent().getAction()))Watch.open(this,getIntent());
   Watch.launch(this);
   if(b!=null&&b.getBoolean("appearance"))frame.post(()->SettingsPanel.open(this,SettingsPanel.LOOK));
  }catch(Exception e){pair();}
 }
 protected void onNewIntent(Intent it){super.onNewIntent(it);Watch.open(this,it);files.incoming(it);if(editor!=null&&files.shared!=null)files.applyShare();}
 void pair(){
  reset("pair");thread="";new Welcome(this).pair();
 }
 void scan(){
  if(checkSelfPermission("android.permission.CAMERA")!=0){requestPermissions(new String[]{"android.permission.CAMERA"},1);return;}
  ScannerView.open(this);
 }
 public void onRequestPermissionsResult(int n,String[] p,int[] g){
  if(n>=1024){
   FullChat.Result r=results.get(n);results.remove(n);
   if(r!=null&&r.valid(this))r.owner.onRequestPermissionsResult(r.code,p,g);
   return;
  }
  if(n==88){if(g.length>0&&g[0]==0)media.camera();return;}if(n==Watch.REQUEST){
   if(g.length>0&&g[0]==0)Watch.start(this);else toast("可在系统设置中允许通知");
   return;
  }
  if(n==Dictation.HOLD_REQUEST){
   toast(g.length>0&&g[0]==0?"请重新长按空格说话":"听写需要麦克风权限");return;
  }
  if(n==Dictation.REQUEST){
   if(g.length>0&&g[0]==0){int rev=version;h.post(()->{if(version==rev&&resumed&&!ws.locked&&editor!=null)Dictation.begin(this);});}else toast("听写需要麦克风权限");
   return;
  }
  if(g.length>0&&g[0]==0)scan();else toast("可在下方粘贴配对串");}
 boolean privateRelay;
 void connect(String raw){
  if(busy||sending)return;busy=true;hide();status.setText("正在核对电脑证书…");
  boolean usePrivate=privateRelay;
  io.execute(()->{
   try{
    String[] a=raw.split("-");if(a.length!=4)throw new Exception();
    Link l=new Link(a[0]+":"+a[1],a[2]);l.token=l.post("/pair",new JSONObject().put("code",a[3]).put("model",Build.MODEL)).getString("token");
    h.post(()->{
     busy=false;
     if(!ws.profiles().contains(l.pin)&&!l.pin.equals(getSharedPreferences("private",0).getString("pin","")))
      Iroh.mode(l.pin,usePrivate?"private":"lan");
     ws.activate(l);
    });
   }catch(Exception e){h.post(()->{busy=false;if(status!=null)status.setText("连接失败，请核对网络、证书与配对码有效期。");});}
  });
 }
 // Project browser. Filters and scroll position survive a round trip into a conversation.
 int AMBER=0xff995300,BLUE=0xff325aa3;
 boolean projectAdmin,restricted;
 void accessState(JSONObject data){
  if(data.has("admin"))computers.rememberRole(data.optBoolean("admin"));
  projectAdmin=data.optBoolean("admin");restricted=data.has("admin")&&!projectAdmin;deck.updateAccess();
  if(!projectAdmin){
   SharedPreferences.Editor edit=prefs.edit().remove("recent");
   for(String key:prefs.getAll().keySet())if(key.startsWith("cache:"))edit.remove(key);
   edit.apply();
  }
 }
 int returnY=0;
 boolean liveKnown,hasSnapshot;
 String activity="",projectName="",conversationProject="";
 final java.util.Set<String> expanded=new java.util.HashSet<>();
 final java.util.Set<String> folded=new java.util.HashSet<>();
 int color(String s){return "approval".equals(s)?AMBER:"running".equals(s)?GREEN:"input".equals(s)?BLUE:GREY;}
 int tint(String s){return ui.shade(color(s));}
 int priority(String s){return "approval".equals(s)?0:"input".equals(s)?1:"running".equals(s)?2:3;}
 String state(JSONObject o){return o.optString("activity","inProgress".equals(o.optString("status"))?"unknown":"idle");}
 String key(JSONObject o){return o.optString("projectKey",o.optString("project"));}
 String caption(String s){return "approval".equals(s)?"待审批":"input".equals(s)?"待回复":"running".equals(s)?"执行中":"状态待确认";}
 void space(LinearLayout v,int w){add(v,new View(this),w,1);}
 void line(LinearLayout v){View l=new View(this);l.setBackgroundColor(ui.line);v.addView(l,-1,Math.max(1,dp(1)/2));}
 void one(TextView t){t.setSingleLine();t.setEllipsize(TextUtils.TruncateAt.END);}
 String time(JSONObject o){
  long stamp=o.optLong("updated")*1000L;
  long mins=(System.currentTimeMillis()-stamp)/60000;
  if(mins<1)return "刚刚";
  if(mins<60)return mins+" 分钟前";
  return new java.text.SimpleDateFormat(android.text.format.DateUtils.isToday(stamp)?"HH:mm":"M月d日",java.util.Locale.CHINA).format(new java.util.Date(stamp));
 }
 void home(){
  if(host!=null){host.deck.close(thread);return;}
  boolean returning=screen.equals("chat");
  if(!returning){query="";projectRows=null;list=new JSONArray();hasSnapshot=false;folded.clear();folded.addAll(prefs.getStringSet("folded",java.util.Collections.emptySet()));}
  if(tablet.split()){tablet.resumeChat();return;}
  reset("list");thread="";header("会话",false);
  library.attach();
  if(hasSnapshot){status.setText("正在同步…");renderList();scroll.post(()->{if(screen.equals("list"))scroll.scrollTo(0,returnY);});}
  else library.loading();
  refresh();
 }
 void saveFold(){prefs.edit().putStringSet("folded",new java.util.HashSet<>(folded)).apply();}
 void toggleAll(){
  boolean open=!Library.hasOpenProject(library.pager.bodies[0]);folded.clear();
  if(!open&&projectRows!=null)for(int i=0;i<projectRows.length();i++)folded.add(key(projectRows.optJSONObject(i)));
  if(!open)for(int i=0;i<list.length();i++)folded.add(key(list.optJSONObject(i)));
  saveFold();Library.animateProjects(library.pager.bodies[0],open);library.updateFoldButton();
 }
 void renderList(){library.render();}
 View badge(String s){
  LinearLayout l=box(false);l.setBackground(bg(tint(s),12));pad(l,8,4);
  if(!s.equals("unknown")){add(l,ui.glyph("dot",color(s),8),8,12);space(l,4);}
  l.addView(txt(caption(s),12,color(s),true));return l;
 }

 int pickerRequest;
 TextView projectLabel;
 void showProject(){
  boolean pending=thread.equals("new:")&&!"none".equals(conversationProject);
  boolean general=!pending&&ProjectGuard.ordinary(thread,conversationProject);
  String label=pending?"选择会话归属":general?"未关联项目":projectName.isEmpty()?"归属待确认":projectName;
  if(link!=null&&(tablet.split()||ws.profiles().getAll().size()>2))label+=" · "+computers.current();
  projectLabel.setText(label);projectLabel.setTextColor(general?AMBER:INK);
  ui.lead(projectLabel,general?"dot":"folder",general?AMBER:GREY,general?10:14,4);
  projectLabel.setContentDescription(label);
 }
 void chat(JSONObject o){
  String next=o.optString("id");
  ChatDeck owner=workspaceDeck();
  if(!thread.isEmpty()&&!next.equals(thread)&&owner.select(next))return;
  boolean retain=host==null&&deck.active()&&deck.wide()&&(deck.rows.size()>1||thread.startsWith("new:"));
  if((host!=null&&!thread.isEmpty())||retain)owner.renamed(this,next,o);
  long opened=SystemClock.elapsedRealtime();
  reset("chat",retain);activity="";thread=o.optString("id");
  conversationProject=thread.startsWith("new:")&&thread.length()>4?thread.substring(4):o.optString("projectKey","");
  if(host==null&&resumed){Watch.visible=thread;banners.poll();}Watch.clearNotice(Watch.manager(this),prefs,thread);if(sidebar!=null){if(thread.startsWith("new:"))sidebar.refreshOnOpen();else sidebar.update();}title=o.optString("title");turn="";phase="";header(title,true);
  if(!thread.startsWith("new:"))timeline=new Timeline(this);
  tablet.remember();mobile.attach(o);
  approvals=new ApprovalPanel(this);questions=new QuestionPanel(this);
  LinearLayout surface=box(true);
  int radius=tablet.tablet?20:26;
  surface.setElevation(dp(tablet.tablet?1:3));pad(surface,tablet.tablet?8:5,tablet.tablet?6:4);
  surface.setBackground(ui.border(ui.panel,ui.line,radius));
  LinearLayout controls=box(false);studio.toolbar(controls);
  editor=media.editor();editor.setMinHeight(dp(44));editor.setInputType(1|131072|524288);pad(editor,12,10);editor.setGravity(Gravity.TOP|Gravity.START);editor.setHorizontallyScrolling(false);editor.setHint("问问 Codex");
  editor.setLineSpacing(dp(2),1.04f);
  editor.setOnFocusChangeListener((v,focus)->{
   if(!focus)tablet.cancelVoice();
   surface.setBackground(ui.border(ui.panel,focus?ui.mix(ui.line,INK,.08f):ui.line,radius));
   if(composer!=null){composer.mode.focusChanged(focus);composer.hint();composer.picker.changed();}
  });
  editor.setText(prefs.getString("draft"+thread,""));editor.setSelection(editor.length());composer=new Composer(this,surface,controls);
  add(surface,composer.mode.entry,-1,-2);add(surface,controls,-1,48);studio.restore();
  send=ui.action("send","发送消息",23,WHITE,studio::send);send.setBackground(ui.touch(INK,24));add(controls,send,40,40);space(controls,4);
  LinearLayout.LayoutParams lp=ui.inset(-2,12,2);lp.bottomMargin=dp(12);column.addView(surface,lp);
  composer.restoreExtras();composer.state();if(files.shared!=null&&!ws.locked)files.applyShare();
  if(thread.startsWith("new:")){
   status.setText("");new Welcome(this).chat();
  }
  composer.layoutDock();tablet.entered();deck.start();
  if(timeline!=null)timeline.opened=opened;ui.intro(root,tablet.split()?8:18,0);
  scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if((timeline==null||timeline.stick)&&ob>b&&body.getHeight()-scroll.getScrollY()-ob+ot<dp(150))bottom();});
  refresh();
  if(!sending&&prefs.contains("check:"+thread))ws.recover(thread);
 }
 void bottom(){if(timeline!=null){timeline.stick=true;timeline.follow();}else scroll.post(()->scroll.scrollTo(0,body.getHeight()));}
 void save(){if(questions!=null)questions.persist();if(timeline!=null&&timeline.scroll==scroll&&screen.equals("chat"))timeline.reading.flush();handoff.persist(false);studio.remember();if(screen.equals("chat")&&editor!=null)prefs.edit().putString("draft"+thread,questions!=null&&questions.draft!=null?questions.draft:editor.getText().toString()).apply();}
 final java.util.Map<String,PendingMessages> outbox=new java.util.HashMap<>();
 PendingMessages pendingFor(String id){
  return outbox.computeIfAbsent(link.pin+":"+id,k->new PendingMessages());
 }
 // Only an explicit pre-dispatch refusal is safe to retry.
 static final class Refused extends java.io.IOException {
  final String reason;
  Refused(JSONObject receipt){super("notSent");reason=receipt.optString("reason");}
 }
 static String refusalMessage(String reason){
  switch(reason){
   case "changed":return "会话已更新，已保留草稿。";
   case "connection":return "暂时无法连接电脑版加载历史。已保留草稿，可稍后重试。";
   case "access":return "请检查电脑端登录账号和设备授权。已保留草稿。";
   case "unavailable":return "电脑版暂时无法在后台加载历史。已保留草稿，可重试或在电脑上打开会话。";
   default:return "电脑暂时无法加载会话，已保留草稿。";
  }
 }
 void submit(){
  if(!ProjectGuard.selected(thread,conversationProject,restricted)){Composer.pick(this);return;}
  if(mobile.readonly){toast("只读模式");return;}
  if(questions.form!=null){if(questions.offline)toast("正在核对问题状态，请稍候");else questions.sendText();return;}
  if("approval".equals(activity)&&approvals.requests.length()>0)return;
  if("approval".equals(activity)||"input".equals(activity)){toast("请先在电脑处理当前请求");return;}
  if(sending||editor.getText().toString().trim().isEmpty()&&composer.files.isEmpty())return;
  if(prefs.contains("check:"+thread)){ws.recover(thread);return;}
  boolean create=thread.startsWith("new:");
  if(!create&&studio.selection!=null&&studio.selection.writing){toast("正在同步模型，请稍候");return;}
  if(!create&&turn.isEmpty()){toast("请先在电脑打开并加载此会话");return;}
  if(studio.text(editor.getText().toString()).length()>32000){toast("单条消息最多 32000 字");return;}
  if(composer.remind(this::submit))return;
  boolean firstPlan=create&&mobile.firstPlan();
  boolean fast=create&&"1".equals(ws.get("fast"+thread));String model=create?ws.get("model"+thread):"",effort=create?ws.get("effort"+thread):"";String s=editor.getText().toString(),id=thread,prev=turn,st=phase;int rev=version;Link l=link;
  SharedPreferences journal=prefs;
  String caption=title;
  String outgoing=studio.text(s);Composer c=composer;java.util.ArrayList<Composer.Part> parts=new java.util.ArrayList<>(c.files);
  long beforeSend=timeline==null||timeline.rows.isEmpty()?-1:timeline.rows.lastKey();
  PendingMessages queue=create?null:pendingFor(id);
  PendingMessages.Entry sent=create?null:queue.add(outgoing,parts.size(),beforeSend);
  sending=true;composer.state();status.setOnClickListener(null);status.setClickable(false);status.setText("正在发送…");save();
  boolean syncSent=handoff.enabled()&&!journal.contains("conflict:"+id)&&s.equals(outgoing)&&!s.isEmpty();
  io.execute(()->{
   String error=null;boolean retryable=false,invalid=false;JSONObject result=null;
   try{
    if(create&&!ProjectPicker.available(l.post("/projects",Workspace.obj()),id.substring(4)))
     throw new java.io.IOException("project");
    JSONArray files=Transfers.upload(this,l,parts,id);
    JSONObject body=new JSONObject().put("id",id).put("model",model).put("effort",effort).put("fast",fast).put("plan",firstPlan).put("project",create?id.substring(4):"").put("turn",prev).put("status",st).put("text",outgoing.trim().isEmpty()?"":outgoing).put("files",files);
    String hash=android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(body.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)),2);
    if(syncSent)body.put("draftRevision",journal.getLong("base:"+id,0));
    String request=journal.getString("receipt"+id,"");
    if(!request.startsWith(hash))request=hash+UUID.randomUUID().toString();
    body.put("request",request.substring(hash.length()));
    String ticket=Workspace.obj("body",body,"request",body.getString("request"),"title",caption,"draftHash",SendRecovery.digest(s),"outgoingHash",SendRecovery.digest(outgoing),"files",SendRecovery.files(parts),"at",System.currentTimeMillis()).toString();
    String key=body.getString("request");
    if(!DeliveryRetry.active.add(key))throw new java.io.IOException("pendingReceipt");
    try{
    synchronized(QuickRecovery.class){
    if(journal.contains("check:"+id))throw new java.io.IOException("pendingReceipt");
    if(!journal.edit().putString("receipt"+id,request).putString("check:"+id,ticket).commit()){
     journal.edit().remove("check:"+id).remove("receipt"+id).apply();
     throw new java.io.IOException("storage");
    }
    }
    if(!parts.isEmpty())l.progress=p->h.post(()->{if(version==rev&&sending)status.setText(p<100?"上传附件 "+p+"%":"等待电脑确认…");});
    try{result=l.post(create?"/create":"/send",body);}
    catch(java.io.IOException transport){
     String reason=transport.getMessage();
     if(reason!=null&&reason.startsWith("HTTP4")){
      if("HTTP409".equals(reason)||"HTTP412".equals(reason)){
       JSONObject check=l.post("/delivery",Workspace.obj("request",body.getString("request")));
       if("notSent".equals(check.optString("state")))throw new Refused(check);
       if("pending".equals(check.optString("state")))throw new java.io.IOException("pendingReceipt");
       if("delivered".equals(check.optString("state")))result=check;
      }
      if(result==null){journal.edit().remove("check:"+id).remove("receipt"+id).apply();throw transport;}
     }else{
     h.post(()->{if(version==rev&&sending)status.setText("正在发送…");});
     result=confirmDelivery(l,body);
     }
    }
    }finally{DeliveryRetry.active.remove(key);}
    if(!(result.opt("turn") instanceof String)||result.getString("turn").isEmpty()||(create&&result.optString("id").isEmpty()))throw new java.io.IOException("no receipt");

   }catch(Exception e){String m=e.getMessage();
    if(e instanceof Refused)journal.edit().remove("check:"+id).remove("receipt"+id).apply();
    invalid="project".equals(m)||"HTTP403".equals(m)||"HTTP400".equals(m);
    switch(m==null?"":m){
     case "project":error="项目不可用，请重新选择。";break;
     case "notSent":
      String reason=e instanceof Refused?((Refused)e).reason:"";
      retryable="unavailable".equals(reason)||"connection".equals(reason);
      error=refusalMessage(reason);break;
     case "cancel":error="上传已取消，消息未发送。";break;
     case "storage":error="无法保存回执，已取消发送。";break;
     case "size":error="附件大小异常，请检查文件或可用空间";break;
     case "empty":error="图片文件为空";break;
     case "HTTP412":error="电脑暂时无法打开会话，已保留草稿。";break;
     case "HTTP409":error="会话已更新，已保留草稿。";break;
     default:error="发送中断，已保留草稿。";
    }
   }
   l.progress=null;JSONObject response=result;
   String msg=error;boolean retry=retryable,reselect=invalid;h.post(()->{sending=false;if(msg==null){
     SharedPreferences.Editor done=journal.edit().remove("check:"+id).remove("receipt"+id);
     if(composer!=c){
      DraftFiles.delivered(this,journal,id,SendRecovery.files(parts));
      clearExtras(id,SendRecovery.files(parts),SendRecovery.digest(outgoing),s);
     }
     SendRecovery.created(journal,done,id,response);
     long cleared=response.optLong("clearedRev",-1);
     if(cleared>journal.getLong("base:"+id,0))done.putLong("base:"+id,cleared);
     if(journal.getString("draft"+id,"").equals(s))done.remove("draft"+id).putBoolean("dirty:"+id,cleared<0);
     done.apply();
    }
    if(sent!=null){
     if(msg==null)sent.delivered=true;else queue.entries.remove(sent);
     if(timeline!=null&&timeline.receipts==queue)timeline.renderReceipts();
    }
    if(msg!=null&&journal.contains("check:"+id)){delivery.scan();QuickRecovery.resume(journal);}
    if(composer!=null)composer.state();if(version!=rev)return;if(msg!=null){
     if(create&&reselect&&!journal.contains("check:"+id)){
      status.setText("请重新选择");toast("会话归属不可用，输入已保留");if(resumed)Composer.pick(this);return;
     }
     status.setTextColor(AMBER);
     if(journal.contains("check:"+id)){
      status.setText("正在发送…");
      refresh();return;
     }
     status.setText("未发送 · 已保留输入");
     Prompt errorBox=new Prompt(this).setTitle("消息未发送").setMessage(msg).setPositiveButton("知道了",null);
     if(!create)refresh();
     if(retry)errorBox.setNeutralButton("重试",(d,i)->{
      if(version!=rev||!id.equals(thread)||composer!=c||!prev.equals(turn)||!st.equals(phase)||
         questions.form!=null||!s.equals(editor.getText().toString())||!outgoing.equals(studio.text(s))||
         !parts.equals(c.files)||create&&(!model.equals(ws.get("model"+id))||!effort.equals(ws.get("effort"+id))||
         fast!="1".equals(ws.get("fast"+id)))||sending||journal.contains("check:"+id)){
       toast("内容或会话已变化，请核对后手动发送");return;
      }
      submit();
     });
     if(resumed)errorBox.show();}else{
       studio.quote("");studio.ack("已送达电脑");for(Composer.Part p:c.files)p.discard();c.files.clear();c.prediction="";c.render();
       if(editor.getText().toString().equals(s)){c.mode.sent();editor.setText("");}
       if(create){
        String key=response.optString("id");ws.put("model"+key,response.optString("model",model));ws.put("effort"+key,response.optString("effort",effort));ws.put("fast"+key,fast?"1":"");ws.put("fast"+id,"");ws.put("model"+id,"");ws.put("effort"+id,"");
        prefs.edit().putString("draft"+key,editor.getText().toString()).apply();
        try{chat(new JSONObject().put("id",key).put("projectKey",id.equals("new:")?"none":id.substring(4)).put("title",s.isEmpty()?"附件":s));timeline.receipts.add(outgoing,parts.size(),-1).delivered=true;timeline.renderReceipts();}catch(Exception ex){home();}
        return;
       }
       etag="";bottom();}refresh();});
  });
 }
 // Fast path queries only. Durable recovery handles confirmed missing requests.
 JSONObject confirmDelivery(Link l,JSONObject body)throws Exception{
  for(int wait:new int[]{200,700,1600}){
   Thread.sleep(wait);
   try{
    JSONObject answer=l.post("/receipt",body);
    if("notSent".equals(answer.optString("state")))throw new Refused(answer);
    if(!answer.optString("turn").isEmpty())return answer;
   }catch(Refused refused){throw refused;}catch(java.io.IOException e){
    if("HTTP404".equals(e.getMessage())||"HTTP400".equals(e.getMessage()))break;
   }
  }
  throw new java.io.IOException("no receipt");
 }
 void refresh(){load(0);}
 boolean changed;
 void signal(){
  if(host==null)for(FullChat child:deck.pages.values())if(child.page.resumed)child.page.signal();
  lastList=0;
  if(busy){changed=true;return;}
  refresh();
 }
 void complete(){
  busy=false;
  if(changed){changed=false;h.post(()->{if(resumed)signal();});}
 }
 boolean foregroundWatch;
 String watchTag="",sideTag="",messageTag="";long expectedRev;
 final ExecutorService events=Executors.newSingleThreadExecutor();
 void watchChanges(){
  if(host!=null)return;
  if(!resumed||ws.locked||link==null||foregroundWatch||isDestroyed()||!hasSnapshot&&thread.isEmpty())return;
  if(prefs.getBoolean(Watch.ENABLED,false)&&System.currentTimeMillis()-prefs.getLong("heartbeat",0)<25000)return;
  foregroundWatch=true;Link l=link;String tag=watchTag;
  events.execute(()->{
   try{
    JSONObject page=l.post("/watch",Workspace.obj("tag",tag));
    h.post(()->{
     foregroundWatch=false;
     if(link!=l||!resumed||ws.locked||isDestroyed())return;
     watchTag=page.optString("tag");
     if(!page.optBoolean("same")){handoff.hint(page.optJSONArray("rows"));signal();}
     h.postDelayed(this::watchChanges,300);
    });
   }catch(Exception e){h.post(()->foregroundWatch=false);}
  });
 }
 void load(long before){
  if(thread.startsWith("new:")){
   if(tablet.split()&&sidebar!=null&&resumed&&!ws.locked&&SystemClock.elapsedRealtime()-lastList>10000)
    sidebar.refreshOnOpen();
   return;
  }
  if(isDestroyed()||!screen.equals("list")&&!screen.equals("chat")||ws.locked||busy||!resumed||link==null)return;busy=true;
  int rev=version;Link l=link;String id=thread,tag=before==0?etag:"";
  boolean firstPage=timeline!=null&&timeline.rows.isEmpty()&&before==0;
  String content=before==0&&!firstPage&&!id.isEmpty()?messageTag:"";
  boolean readPosition=timeline!=null&&!id.isEmpty()&&!timeline.reading.loaded&&prefs.getBoolean("readSync",true)&&before==0;
  String answerKey=questions==null?"":questions.savedKey;
  long anchor=ws.target;
  boolean includeArchive=id.isEmpty()&&"archive".equals(ws.folder);
  boolean updateSide=sidebar!=null&&SystemClock.elapsedRealtime()-lastList>5000;
  if(firstPage&&projectAdmin)timeline.preview(id);
  (id.isEmpty()?io:reads).execute(()->{
   if(rev!=version)return;
   try{
    JSONObject data=l.post(id.isEmpty()?"/list":"/history",new JSONObject().put("id",id).put("before",before).put("etag",tag).put("taskPreview",id.isEmpty()).put("archived",includeArchive).put("reading",readPosition).put("posterAnchor",firstPage?anchor:null).put("messageTag",content).put("answerKey",answerKey));
    if(rev!=version)return;
    boolean metadata=data.optBoolean("metadataOnly");
    String cache=before==0&&!metadata?Workspace.cacheText(id,data):null;
    if(firstPage&&!data.optBoolean("same"))h.post(()->{
     if(rev==version&&resumed&&!ws.locked&&timeline!=null)media.posters.prime(media,data,anchor);
    });
    String[] stamps=id.isEmpty()||metadata||data.optBoolean("same")?null:Timeline.stamps(data);
    h.post(()->{
     if(rev!=version)return;complete();
     if(prefs.contains("offlineSince")){prefs.edit().remove("offlineSince").apply();if(id.isEmpty()&&data.optBoolean("same"))renderList();}
     if(scroll instanceof RefreshList)((RefreshList)scroll).finish(true);if(id.isEmpty()&&!data.optBoolean("same"))accessState(data);if(before==0&&!includeArchive&&projectAdmin)ws.cache(id,cache);if(id.isEmpty()){
      if(data.optBoolean("same")){connection();return;}etag=data.optString("etag");liveKnown=data.optBoolean("live");hasSnapshot=true;
      connection();
      if(!signature.equals(etag)){signature=etag;sideTag="";projectRows=data.optJSONArray("sidebar");list=data.optJSONArray("threads");renderList();}
     }else{
      if(!data.optBoolean("same")){
       if(before==0&&data.has("projectKey")&&(!conversationProject.equals(data.optString("projectKey"))||!projectName.equals(data.optString("project")))){
        conversationProject=data.optString("projectKey");projectName=data.optString("project");
        showProject();tablet.remember();
       }
       turn=data.optString("turn");phase=data.optString("status");activity=state(data);approvals.update(data);questions.update(data);liveKnown=data.optBoolean("live");
       if(before==0){etag=data.optString("etag");messageTag=data.optString("messageTag");expectedRev=data.optLong("handoff");}
      }
      if(readPosition)timeline.reading.restore(data.optJSONObject("reading"));
      if(before==0)handoff.check(expectedRev);
      boolean live="running".equals(activity);
      String hint=data.optBoolean("viewOnly")&&("input".equals(activity)||"approval".equals(activity))?"等待管理员处理":"approval".equals(activity)?"待审批 · 请查看请求":"input".equals(activity)?(questions.form!=null?"待回复 · 请回答问题":"待回复 · 请在电脑查看"):live?"执行中 · "+(ws.followUp()==Workspace.FollowUp.QUEUE?"新消息将排队":ws.followUp()==Workspace.FollowUp.ASK?"发送前询问":"可追加到当前轮次"):!liveKnown?"实时状态暂不可用":turn.isEmpty()?"尚无可用轮次":"已连接";
      if(!sending){
       boolean idle=liveKnown&&"idle".equals(activity)&&!turn.isEmpty();
       status.setOnClickListener(null);status.setClickable(false);
       status.setText(hint);
       status.setTextColor(idle?GREY:color(activity));ui.lead(status,"dot",idle?GREEN:color(activity),9,5);handoff.status(data);
      }
      workspaceDeck().bar.update(id,null);
      composer.refresh(liveKnown&&"idle".equals(activity)&&"completed".equals(phase));if(!metadata&&!data.optBoolean("same"))timeline.receive(data,before,stamps);timeline.connect();studio.update(data);ws.refreshInfo();mobile.update(studio.last);if(!mobile.readonly&&studio.last!=null&&!studio.last.optBoolean("inherited"))ws.read();ws.locate();
      if(updateSide&&sidebar!=null&&rev==version&&SystemClock.elapsedRealtime()-lastList>5000)
       sidebar.refreshOnOpen();
     }
    });
   }catch(Exception e){if(rev!=version)return;if(e instanceof java.net.SocketException||e instanceof java.net.SocketTimeoutException){l.base=prefs.getString("host",l.base);Link.discover(prefs,l);}h.post(()->{if(rev!=version)return;complete();
    if("HTTP403".equals(e.getMessage())||"HTTP401".equals(e.getMessage())){
     accessState(Workspace.obj("admin",false));list=new JSONArray();projectRows=null;hasSnapshot=false;signature=sideTag=etag="";
     if(!id.isEmpty()){
      boolean hasDraft=editor!=null&&editor.length()>0;save();prefs.edit().remove("tablet.last").apply();
      if(host!=null)host.deck.close(id);
      else if(tablet.split()){projectName="";chat(Workspace.obj("id","new:","title","新会话"));}
      else home();
      toast("HTTP401".equals(e.getMessage())?"配对已失效":"管理员已取消访问权限"+(hasDraft?"，草稿保留在本机":""));return;
     }
     renderList();
    }
    if(!prefs.contains("offlineSince"))prefs.edit().putLong("offlineSince",System.currentTimeMillis()).putString("lastDisconnect",new java.text.SimpleDateFormat("MM/dd HH:mm",java.util.Locale.CHINA).format(new java.util.Date())+" · "+e.getClass().getSimpleName()).apply();
    if(scroll instanceof RefreshList)((RefreshList)scroll).finish(false);status.setOnClickListener(null);status.setClickable(false);etag="";ws.offline();if(approvals!=null)approvals.unavailable();if(questions!=null)questions.disconnected();if(composer!=null)composer.state();status.setCompoundDrawables(null,null,null,null);status.setTextColor(AMBER);status.setText("HTTP412".equals(e.getMessage())?"请检查桌面版本与登录账号":"HTTP401".equals(e.getMessage())?"配对已失效，请重新配对":"连接中断 · 点此诊断");Ui.click(status,v->ws.connection());
    workspaceDeck().bar.update(id,null);});}
  });
 }
 int retryStep;
 final Runnable routeRefresh=()->{
  if(!resumed||ws.locked||link==null)return;
  retryStep=0;watchTag="";signal();watchChanges();
 };
 long pollDelay(){
  if(prefs.contains("offlineSince"))return Math.min(12000,1000L<<Math.min(4,retryStep++));
  retryStep=0;
  if(screen.equals("chat")&&handoff.enabled()){
   boolean listening=foregroundWatch||prefs.getBoolean(Watch.ENABLED,false)&&System.currentTimeMillis()-prefs.getLong("heartbeat",0)<25000;
   if(!listening||handoff.failed==version||prefs.getBoolean("dirty:"+thread,false))return 2000;
   return "running".equals(activity)?2300:4500;
  }
  return "running".equals(activity)&&screen.equals("chat")?2300:prefs.getBoolean(Watch.ENABLED,false)?11000:4500;
 }
 final Runnable tick=new Runnable(){public void run(){if(!resumed)return;if(host==null)banners.poll();refresh();watchChanges();h.postDelayed(this,pollDelay());}};
 protected void onSaveInstanceState(Bundle b){
  if(studio.sheet instanceof SettingsPanel&&studio.sheet.isShowing()&&((SettingsPanel)studio.sheet).page==SettingsPanel.LOOK)
   b.putBoolean("appearance",true);
  if(ws.pendingNotice!=null)b.putParcelable("pendingNotice",ws.pendingNotice);
  if(screen.equals("chat")&&Workspace.current(this).equals(prefs)){save();b.putString("profile",link.pin);b.putString("last",thread);b.putString("title",title);b.putString("project",projectName);b.putString("projectKey",conversationProject);}
  if(media.cameraUri!=null){b.putString("camera",media.cameraUri.toString());b.putString("cameraThread",media.cameraThread);}super.onSaveInstanceState(b);
 }
 public void onResume(){super.onResume();resumed=true;
  if(host!=null){tablet.start();studio.tickProgress();tick.run();return;}
  delivery.scan();retryStep=0;tablet.start();studio.tickProgress();h.postDelayed(()->Watch.recover(this),750);Watch.front=this;deck.resume();if(ws.locked)ws.authenticate(false);Watch.visible=thread;if(!thread.isEmpty())Watch.clearNotice(Watch.manager(this),prefs,thread);tick.run();}
 public void onUserInteraction(){
  super.onUserInteraction();
  if(host==null&&deck.touch!=null&&deck.touch.timeline!=null)deck.touch.timeline.readingStarted();
  if(timeline!=null&&tablet.tablet)timeline.readingStarted();
 }
 public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);
  if(timeline!=null&&tablet.tablet){
   if(focus)timeline.readingStarted();else timeline.scrollKeep(false);
  }
  if(!focus){
   tablet.cancelVoice();for(FullChat p:deck.pages.values())p.page.tablet.cancelVoice();
  }
  if(focus&&host==null)h.postDelayed(()->Watch.recover(this),750);}
 public void onPause(){deck.pause();if(composer!=null)composer.mode.remember();handoff.persist(true);tablet.spaceHold.clear();tablet.stop();if(media.previewDialog instanceof ClipPlayer)((ClipPlayer)media.previewDialog).pause();banners.stop();mobile.remember();if(Watch.front==this)Watch.front=null;if(timeline!=null){timeline.quoteSwipe.reset();timeline.stop();}if(host==null)Watch.visible="";if(dictation!=null)dictation.background();resumed=false;studio.stopClock();save();h.removeCallbacks(routeRefresh);h.removeCallbacks(tick);super.onPause();}
 protected void onStop(){super.onStop();if(host==null&&!ws.get("lock").isEmpty()){if(deck.shade!=null)deck.clear();
  for(FullChat p:deck.pages.values()){p.page.studio.close();p.page.media.reset();if(p.page.files.document!=null)p.page.files.document.dismiss();}
  ws.locked=true;frame.setVisibility(View.INVISIBLE);if(ws.drawer!=null)ws.drawer.dismiss();studio.close();if(files.document!=null)files.document.dismiss();media.reset();}}
 public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);tablet.changed();}
 public boolean dispatchKeyEvent(KeyEvent e){
  if(deck.shade!=null)return super.dispatchKeyEvent(e);
  return deck.focused().handleKey(e)||super.dispatchKeyEvent(e);
 }
 boolean handleKey(KeyEvent e){
  if(questions!=null&&questions.listening!=null){
   if(e.getKeyCode()==KeyEvent.KEYCODE_ESCAPE||e.getKeyCode()==KeyEvent.KEYCODE_BACK){
    if(e.getAction()==KeyEvent.ACTION_UP&&!e.isCanceled())questions.listening.session.cancel();
    return true;
   }
   return false;
  }
  return composer!=null&&composer.picker.key(e)||tablet.voiceKey(e)||tablet.dispatch(e);}
 public boolean onKeyShortcut(int key,KeyEvent e){
  if(deck.shade!=null)return super.onKeyShortcut(key,e);
  Main target=deck.focused();if(target!=this)return target.onKeyShortcut(key,e);
  if(questions!=null&&questions.listening!=null)return true;
  if(e.isCtrlPressed()&&screen.equals("chat")&&!ws.locked&&timeline!=null){
   if(key==KeyEvent.KEYCODE_F){ws.search(thread);return true;}
   if(key==KeyEvent.KEYCODE_K){mobile.commands();return true;}
   if(key==KeyEvent.KEYCODE_ENTER){if(!tablet.active&&e.getRepeatCount()==0&&editor.hasFocus())tablet.submit();return true;}
  }return super.onKeyShortcut(key,e);
 }
 final Drawer.Gesture drawerGesture=new Drawer.Gesture();
 public boolean dispatchTouchEvent(MotionEvent e){
  if(deck.shade!=null)return super.dispatchTouchEvent(e);
  if(deck.active()&&deck.wide()){
   if(deck.drag.handle(e))return true;
   if(deck.drawerOpen())return super.dispatchTouchEvent(e);
  }
  return deck.touched(e).handleTouch(e)||super.dispatchTouchEvent(e);
 }
 boolean handleTouch(MotionEvent e){
  computers.outside(e);
  if(composer!=null)composer.mode.chatTouch(e);
  if(questions!=null&&questions.listening!=null){
   VoicePanel voice=questions.listening;
   if(e.getActionMasked()==MotionEvent.ACTION_DOWN&&voice.outside(e)){
    voice.session.cancel();return true;
   }
   return false;
  }
  if(composer!=null&&composer.mode.full)return false;
  QuoteSwipe quote=timeline==null?null:timeline.quoteSwipe;
  if(quote!=null&&quote.dragging&&e.getActionMasked()!=MotionEvent.ACTION_DOWN)return quote.handle(e);
  boolean drawer=drawerGesture.handle(this,e);
  boolean quoting=!drawer&&drawerGesture.tracking&&quote!=null&&quote.handle(e);
  if(!drawer&&!quoting)return false;
  if(quoting)drawerGesture.tracking=false;
  if(quoting||drawerGesture.justStarted){
   MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);
   windowOwner().cancelTouch(cancel);cancel.recycle();
  }
  return true;
 }
 void cancelTouch(MotionEvent e){super.dispatchTouchEvent(e);}
 public void onDestroy(){deck.clear();for(Composer.Extras saved:extras.values())saved.discard();extras.clear();studio.release();version++;media.close();if(figures!=null)figures.shutdown();if(dictation!=null)dictation.cancel();media.posters.pool.shutdownNow();media.worker.shutdownNow();events.shutdownNow();reads.shutdownNow();previews.shutdownNow();io.shutdown();super.onDestroy();}
 public void onBackPressed(){
  Main target=deck.focused();
  if(target!=this){
   if(target.questions!=null&&target.questions.listening!=null){target.questions.listening.session.cancel();return;}
   if(target.composer!=null&&(target.composer.picker.close()||target.composer.mode.back()))return;
  }
  if(deck.shade!=null){deck.back();return;}
  if(computers.close())return;
  if(questions!=null&&questions.listening!=null){questions.listening.session.cancel();return;}
  if(composer!=null&&(composer.picker.close()||composer.mode.back()))return;
  if(deck.back())return;
  if(screen.equals("bench")){home();return;}if(screen.equals("pair")&&link!=null&&!link.token.isEmpty()){home();return;}if(screen.equals("chat")&&tablet.split()){
   if(sidebar!=null&&sidebar.search.length()>0){sidebar.search.setText("");return;}
   if(sidebar!=null&&sidebar.filtered()){sidebar.filter("");return;}
   save();moveTaskToBack(true);return;
  }
  if(screen.equals("chat")){save();home();ui.intro(root,-18,0);}else if(screen.equals("list")&&!query.isEmpty())eSearch.setText("");else super.onBackPressed();}
}




