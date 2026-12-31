package lan.codex.mobile;

import android.content.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.function.BiConsumer;
import static lan.codex.mobile.Main.*;
import static lan.codex.mobile.Workspace.obj;

final class ConnectionPanel extends CenterPanel {
 static final int HOME=-1,PAIRS=0,STATUS=1,NETWORK=2,DIAG=3,UPDATE=4;
 static final String[] titles={"切换或添加电脑","电脑状态","异地组网","连接诊断","检查更新","本机名称"};
 static final String[] icons={"monitor","tasks","edit","tools","refresh","edit"};
 final boolean pairing;
 int generation;
 ConnectionPanel(Main a){super(a);pairing=a.link==null||"pair".equals(a.screen);}
 static void open(Main a,int start){
  if(a.ws.locked||a.isFinishing()||a.isDestroyed())return;
  a.studio.close();a.hide();
  ConnectionPanel panel=new ConnectionPanel(a);
  a.studio.sheet=panel;
  panel.render(start);
  panel.reveal(panel.box,null);
 }
 @Override public void onBackPressed(){
  if(!wide&&!pairing&&page!=HOME)navigate(HOME,true);else cancel();
 }
 void navigate(int next,boolean back){
  int previous=page;
  draw(next);
  if(previous!=page)transition(back);
 }
 void draw(int next){
  generation++;box.removeAllViews();
  page=wide&&next==HOME?PAIRS:next;
  if(wide||page==HOME){
   LinearLayout nav=pane("电脑与连接",true,false);
   if(!wide&&!pairing)summary(nav);
   if(!pairing)category(nav,5,titles[5],icons[5],page==5);
   for(int i=0;i<(pairing?1:5);i++)category(nav,i,titles[i],icons[i],page==i);
   if(page==HOME)return;
  }
  LinearLayout body=pane(titles[page],false,!wide&&!pairing);
  switch(page){
   case PAIRS:paired(body);break;
   case NETWORK:network(body);break;
   case 5:deviceName(body);break;
   default:report(body);
  }
 }
 void deviceName(LinearLayout body){
  TextView info=text(body,"正在读取设备名称…",GREY);
  request("/device-name",(r,ms)->{
   if(r==null||!r.has("mobileName")){
    info.setText("无法读取，请确认电脑端已更新并在线。");
    action(body,"重试","refresh",()->render(5));return;
   }
   String system=r.optString("systemName"),alias=r.optString("alias"),model=r.optString("model");
   info.setText("设备型号  ·  "+model);
   EditText field=a.input(system);field.setSingleLine();field.setText(r.optString("mobileName"));
   field.setContentDescription("本机名称");field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(40)});
   field.setBackground(a.bg(a.ui.soft,10));a.pad(field,12,10);a.add(body,field,-1,50);
   TextView preview=text(body,"",INK);
   Runnable update=()->{
    String name=field.getText().toString().trim();
    if(name.isEmpty())name=system;
    if(!alias.isEmpty())name=alias;
    preview.setText("列表显示  ·  "+name+(name.equalsIgnoreCase(model)?"":" · "+model));
   };
   field.addTextChangedListener(new android.text.TextWatcher(){
    public void beforeTextChanged(CharSequence s,int start,int count,int after){}
    public void onTextChanged(CharSequence s,int start,int before,int count){update.run();}
    public void afterTextChanged(android.text.Editable s){}
   });update.run();
   text(body,"仅用于当前电脑，留空恢复系统名称。"+(alias.isEmpty()?"":"电脑端已设置备注，清空备注后才会显示本机名称。"),GREY);
   TextView save=a.button("保存名称",INK,WHITE,()->{});a.add(body,save,-1,48);
   Ui.click(save,v->{
    save.setEnabled(false);a.hide();
    w.api("/device-name",obj("name",field.getText().toString().trim()),result->{
     a.toast("已保存 · "+result.optString("display"));
     if(isShowing()&&page==5)render(5);
    },()->save.setEnabled(true));
   });
  });
 }
 TextView text(LinearLayout body,String value,int color){
  TextView t=a.txt(value,14,color,false);a.pad(t,10,7);t.setLineSpacing(a.dp(5),1.08f);
  a.add(body,t,-1,-2);return t;
 }
 void action(LinearLayout body,String title,String icon,Runnable pick){
  TextView t=a.ui.menuRow(title,icon,INK,pick);t.setTextSize(15);a.pad(t,10,8);
  a.ui.lead(t,icon,GREY,18,11);a.add(body,t,-1,-2);
 }
 // Ignore responses for a previous category or computer, including after a retry.
 void request(String path,BiConsumer<JSONObject,Long> done){
  int token=generation;Link link=a.link;
  a.reads.execute(()->{
   long start=SystemClock.elapsedRealtime();
   JSONObject result;
   try{result=link.post(path,obj());}catch(Exception e){result=null;}
   JSONObject data=result;long elapsed=SystemClock.elapsedRealtime()-start;
   a.h.post(()->{
    if(token==generation&&isShowing()&&!closing()&&a.studio.sheet==this&&link==a.link&&!w.locked)
     done.accept(data,elapsed);
   });
  });
 }
 void summary(LinearLayout body){
  LinearLayout card=a.box(true);card.setBackground(a.ui.touch(a.ui.soft,12));a.pad(card,4,6);
  a.add(body,card,-1,-2);a.gap(body,8);
  TextView host=text(card,a.link.base,INK);a.ui.lead(host,"monitor",INK,18,10);
  TextView state=text(card,"正在检查连接…",GREY);
  request("/info",(r,ms)->{
   if(r==null){state.setText("连接失败 · 点按重试");state.setTextColor(a.AMBER);return;}
   host.setText(a.link.base);
   String route=a.link.route;
   if(route.startsWith(a.link.base+" · "))route=route.substring(a.link.base.length()+3);
   state.setText((r.optBoolean("connected")?"已连接":"电脑在线，Codex 不可用")+" · "+route+" · "+ms+" ms");
   state.setTextColor(r.optBoolean("connected")?GREEN:a.AMBER);
  });
  Ui.click(card,v->render(page));
 }
 void paired(LinearLayout body){
  if(!pairing){w.remember(a.link);summary(body);}
  action(body,"扫码添加电脑","plus",()->{if(a.computers.ready()){dismiss();a.save();a.pair();}});
  for(String pin:w.profiles().getAll().keySet()){
   if(pin.equals("active")||!pairing&&pin.equals(a.link.pin))continue;
   try{
    String host=new JSONObject(w.profiles().getString(pin,"")).getString("host");
    if(a.computers.usable(pin))action(body,ComputerPicker.name(a,pin,host),"monitor",()->a.computers.select(pin));
   }catch(JSONException ignored){}
  }
  if(pairing)return;
  a.line(body);
  Switch all=a.ui.toggle();all.setText("同时监听其他已开启通知的电脑");all.setTextColor(INK);
  all.setTextSize(14);a.pad(all,10,10);all.setMinimumHeight(a.dp(54));
  all.setChecked(Watch.allHosts(a,a.prefs));
  all.setOnCheckedChangeListener((v,on)->{
   Ui.tap(v);
   a.getSharedPreferences("alerts-global",0).edit().putBoolean("allHosts",on).apply();
   a.stopService(new Intent(a,Watch.class));Watch.launch(a);
   a.toast(on?"已开启多电脑提醒，请确保各电脑分别开启通知":"只接收当前电脑提醒");
  });
  a.add(body,all,-1,-2);
 }
 void network(LinearLayout body){
  String pin=a.link.pin,mode=Iroh.mode(pin);
  String[] modes={"lan","private","auto"};
  String[] names={"仅局域网或 VPN","允许专用 Iroh","跟随电脑的 Iroh 设置"};
  text(body,"当前电脑的连接方式",INK);
  for(int i=0;i<modes.length;i++){
   String value=modes[i];
   action(body,names[i],mode.equals(value)?"check":"monitor",()->{
    if(mode.equals(value))return;
    if(a.sending){a.toast("请等待发送结束再修改");return;}
    String note="auto".equals(value)?"电脑未设置专用中继时可能使用公共发现及公共中继。":
     "private".equals(value)?"仅允许已配置的专用中继，未配置时仅使用局域网或 VPN。":"下一次连接将不使用 Iroh，异地访问可能中断。";
    new Prompt(a).over(this).setTitle("更改连接方式").setMessage(note+"不改变配对和项目授权。")
     .setPositiveButton("确定",(d,j)->{
      if(a.link==null||!pin.equals(a.link.pin)||a.sending||a.ws.locked)return;
      Iroh.mode(pin,value);LanRoutes.changed();render(NETWORK);
     }).setNegativeButton("取消",null).show();
   });
  }
  a.line(body);
  if(!Iroh.profile(a.link.pin).isEmpty()){
   text(body,"专用 Iroh 中继",INK);
   text(body,"已能连接的设备无需操作。新设备可用管理员发放的一次性邀请码生成申请。",GREY);
   action(body,"使用中继邀请码","plus",this::enroll);
   a.line(body);
  }
  text(body,"异地组网地址",INK);
  EditText field=a.input("例如 100.90.10.2:18773");field.setSingleLine();field.setText(w.get("overlay"));
  field.setBackground(a.bg(a.ui.soft,10));a.pad(field,12,10);a.add(body,field,-1,50);
  text(body,"仅在系统 VPN 生效时使用这台电脑的虚拟 IPv4 和端口。留空时沿用原地址。",GREY);
  action(body,"保存","check",()->{
   String value=field.getText().toString().trim();
   if(!value.isEmpty()&&!RoutePolicy.valid(value,true)){field.setError("请输入私网或 100.64–100.127 地址及端口");return;}
   w.put("overlay",value);LanRoutes.changed();a.toast(value.isEmpty()?"已恢复原地址":"已保存异地组网地址");
   render(HOME);
  });
 }
 void enroll(){
  Link current=a.link;
  EditText field=a.input("一次性邀请码");field.setSingleLine();field.setSaveEnabled(false);
  field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
  field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
  field.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
  a.pad(field,14,12);
  new Prompt(a).over(this).setTitle("申请专用中继")
   .setMessage("将申请串私下交给中继管理员确认。申请只绑定此设备与当前电脑，不会修改项目权限。")
   .setView(field).setPositiveButton("复制申请串",(dialog,index)->{
    if(current!=a.link||a.ws.locked||!a.resumed)return;
    String code=field.getText().toString().trim();field.setText("");
    String endpoint=Iroh.publicEndpoint(current.token);
    if(endpoint.isEmpty()){a.toast("无法读取本设备的中继公钥");return;}
    try{
     String request=ComputerPolicy.request(code,endpoint);
     if(request.isEmpty()){a.toast("邀请码格式不正确");return;}
     ClipData clip=ClipData.newPlainText("中继申请",request);
     android.os.PersistableBundle extra=new android.os.PersistableBundle();
     extra.putBoolean("android.content.extra.IS_SENSITIVE",true);clip.getDescription().setExtras(extra);
     a.getSystemService(ClipboardManager.class).setPrimaryClip(clip);
     a.toast("已复制申请串，待管理员确认");
    }catch(Exception failure){a.toast("无法生成中继申请");}
   }).setNegativeButton("取消",null).show();
 }
 void report(LinearLayout body){
  text(body,"正在检查…",GREY);
  request(page==STATUS?"/machine":"/info",(r,ms)->{
   body.removeAllViews();
   if(r==null){
    text(body,"无法获取电脑信息，请检查网络和配对状态。",a.AMBER);
    text(body,"最近断线  "+a.prefs.getString("lastDisconnect","无记录"),GREY);
    action(body,"重新连接","refresh",()->{a.lastList=0;a.refresh();render(page);});return;
   }
   if(page==UPDATE){
    int code=r.optInt("code");
    text(body,"当前版本  "+w.buildName(),GREY);
    text(body,code==0?"电脑没有可用安装包或校验失败":code>w.buildCode()?"发现新版本 "+r.optString("version"):
      code==w.buildCode()?"与电脑提供的版本一致":"当前版本高于电脑提供的版本",INK);
    if(code>=w.buildCode())action(body,"下载 APK","save",()->{dismiss();a.media.fetch("/apk",obj(),"Codex-LAN.apk",false);});
   }else if(page==STATUS)machine(body,r,ms);
   else diagnostics(body,r,ms);
   action(body,page==UPDATE?"重新检查":"刷新","refresh",()->render(page));
  });
 }
 void diagnostics(LinearLayout body,JSONObject r,long ms){
  JSONArray issues=r.optJSONArray("issues");
  String report="手机 "+w.buildName()+" · 服务 "+r.optString("version")+" · 协议 "+r.optInt("protocol",1)
    +"\nCodex "+r.optString("desktop","未知")+" · "+(r.optBoolean("connected")?"已连接":"不可用")
    +"\n"+(r.optBoolean("admin")?"管理员 · "+(r.optBoolean("readonly")?"桌面只读":"可读写"):"协作者 · 按项目授权 · 无审批权限");
  if(issues!=null)for(int i=0;i<issues.length();i++)report+="\n"+issues.optString(i);
  final String copy=report;
  text(body,a.link.route+"\n证书已核对 · "+ms+" ms",GREY);
  text(body,report,INK);
  action(body,"复制脱敏报告","copy",()->{
   a.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Codex LAN",copy));a.toast("已复制诊断报告");
  });
 }
 String size(long n){return android.text.format.Formatter.formatShortFileSize(a,n);}
 void machine(LinearLayout body,JSONObject r,long ms){
   JSONArray gpu=r.optJSONArray("gpu");
   String report="服务 "+r.optString("version")+" · "+(r.optBoolean("connected")?"Codex 已接入":"Codex 不可用")
     +"\n"+a.link.route+" · "+ms+" ms\n运行 "+r.optLong("uptime")/60+" 分钟"
     +"\n服务接收 "+size(r.optLong("rx"))+"/s · 发送 "+size(r.optLong("tx"))+"/s"
     +"\nCPU  "+(r.isNull("cpu")?"采样中":r.optInt("cpu")+"%")+"\n内存  "+size(r.optLong("total")-r.optLong("available"))+" / "+size(r.optLong("total"))
     +"\n用户目录磁盘可用  "+(r.isNull("free")?"未知":size(r.optLong("free")))
     +"\nGPU  "+(gpu==null?"采样中或不支持":gpu.optInt(0)+"% · 显存 "+gpu.optInt(1)+" / "+gpu.optInt(2)+" MiB")
     +"\n最近断线  "+a.prefs.getString("lastDisconnect","无记录");
   text(body,report,INK);
 }
}
