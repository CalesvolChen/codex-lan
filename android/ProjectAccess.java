package lan.codex.mobile;

import android.graphics.Bitmap;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.Arrays;
import static lan.codex.mobile.Main.*;
import static lan.codex.mobile.Workspace.obj;

/** Both views edit the same device/project pairs. Only send changed cells. */
final class ProjectAccess extends CenterPanel {
 final JSONObject data;
 final JSONArray projects,devices;
 final String[] roles={"无权限","仅查看","可协作"};
 final int[] levels;
 int selected=-1;
 boolean saving;
 TextView apply,clear;
 static boolean canCreate(Main a){
  if(!a.restricted)return true;
  for(int j=0;a.projectRows!=null&&j<a.projectRows.length();j++){
   JSONObject p=a.projectRows.optJSONObject(j);
   if(p!=null&&!p.optBoolean("viewOnly",true))return true;
  }
  return false;
 }
 boolean dirty(){
  if(selected>=0)for(int i=0;i<count();i++)if(levels[i]!=level(i))return true;
  return false;
 }
 void leave(Runnable next){
  if(saving){a.toast("正在保存权限");return;}
  if(!dirty()){next.run();return;}
  Panel confirm=new Panel(a,"权限尚未保存");
  note(confirm.box,"离开会放弃这次修改。");
  a.add(confirm.box,a.button("保存权限",INK,WHITE,()->{confirm.dismiss();save();}),-1,48);
  a.add(confirm.box,a.button("继续编辑",0,INK,confirm::dismiss),-1,48);
  a.add(confirm.box,a.button("放弃修改",0,a.AMBER,()->{confirm.dismiss();next.run();}),-1,48);
  confirm.showList();
 }
 void refreshActions(){
  if(apply==null)return;
  boolean changed=dirty();
  apply.setEnabled(changed&&!saving);apply.setAlpha(changed&&!saving?1f:.45f);
  apply.setText(saving?"正在处理…":changed?"保存权限":"权限未变化");
  boolean any=false;
  for(int i=0;i<count();i++)if(levels[i]!=0)any=true;
  clear.setVisibility(any?View.VISIBLE:View.GONE);
 }
 static void open(Main a,String project){
  a.hide();
  a.ws.api("/access",obj(),r->{
   a.studio.close();
   ProjectAccess panel=new ProjectAccess(a,r);
   a.studio.sheet=panel;
   int index=":devices".equals(project)?-2:-1;
   for(int i=0;i<panel.projects.length();i++)if(panel.project(i).equals(project))index=i;
   if(index==-2){panel.page=1;index=-1;}
   panel.select(index);
   panel.reveal(panel.box,null);
  });
 }
 ProjectAccess(Main a,JSONObject data){
  super(a);this.data=data;
  devices=data.optJSONArray("devices");projects=data.optJSONArray("projects");
  levels=new int[Math.max(projects.length(),devices.length())];
 }
 String project(int index){return projects.optJSONObject(index).optString("id");}
 String label(boolean device,int index){
  JSONObject item=(device?devices:projects).optJSONObject(index);
  return item.optString("name");
 }
 int existing(int p,int d){
  JSONArray grants=devices.optJSONObject(d).optJSONArray("grants");
  for(int j=0;j<grants.length();j++)if(project(p).equals(grants.optJSONObject(j).optString("project")))return grants.optJSONObject(j).optInt("level");
  return 0;
 }
 int count(){return page==0?devices.length():projects.length();}
 int level(int i){return page==0?existing(selected,i):existing(i,selected);}
 void select(int index){
  selected=index;
  if(index>=0)for(int j=0;j<count();j++)levels[j]=level(j);
  draw();transition(index<0);
 }
 @Override public void onBackPressed(){if(selected>=0)leave(()->select(-1));else cancel();}
 @Override public void cancel(){leave(this::dismiss);}
 void note(LinearLayout rows,String text){
  TextView info=a.txt(text,13,GREY,false);a.pad(info,10,9);a.add(rows,info,-1,-2);
 }
 void navigate(int next,boolean back){
  leave(()->{
   boolean changed=selected>=0||page!=next;
   selected=-1;page=next;draw();
   if(changed)transition(back);
  });
 }
 void draw(){
  apply=clear=null;box.removeAllViews();
  if(wide||selected<0){
   LinearLayout nav=pane("项目共享",true,false);
   category(nav,0,"按项目","folder",page==0);
   category(nav,1,"按设备","monitor",page==1);
   a.gap(nav,8);a.line(nav);
   a.add(nav,a.button("添加协作者",0,a.BLUE,()->leave(this::invite)),-1,48);
   if(!wide)a.line(nav);
   if(selected<0)catalog(wide?pane(page==0?"选择项目":"选择协作设备",false,false):nav);
  }
  if(selected<0)return;
  LinearLayout rows=pane(page==0?"项目权限":"设备权限",false,true);
  TextView name=a.ui.heading(label(page==1,selected),16);a.pad(name,10,4);rows.addView(name);
  note(rows,"仅查看可阅读已有和新增会话。仅查看可浏览和下载项目成果。可协作还能开发、审批、管理会话和队列。电脑任务沿用主机权限，仅授权可信设备。");
  if(count()==0)note(rows,page==0?"暂无协作者，请先添加设备。":"暂无本地项目");
  for(int i=0;i<count();i++){
   int index=i;
   LinearLayout row=a.box(false);a.pad(row,10,0);row.setMinimumHeight(a.dp(54));
   TextView title=a.txt(label(page==0,i),15,INK,false);a.fill(row,title);
   TextView value=a.button(roles[levels[i]],0,levels[i]==0?GREY:a.BLUE,()->{
    if(saving)return;
    Panel choices=new Panel(a,label(page==0,index));
    for(int k=0;k<roles.length;k++){
     int choice=k;
     a.add(choices.box,a.button(roles[k]+(levels[index]==k?"  ✓":""),0,k==levels[index]?a.BLUE:INK,()->{
      levels[index]=choice;choices.dismiss();
      TextView v=(TextView)row.getChildAt(1);v.setText(roles[choice]);v.setTextColor(choice==0?GREY:a.BLUE);refreshActions();
     }),-1,50);
    }
    choices.showList();
   });
   a.ui.trail(value,"down",GREY,14);a.add(row,value,104,48);
   row.setBackground(a.ui.touch(0,12));row.setOnClickListener(v->value.performClick());rows.addView(row);a.line(rows);
  }
  if(count()>0){
   clear=a.button(page==0?"全部设为无权限":"清空项目权限",0,GREY,()->{if(!saving){Arrays.fill(levels,0);draw();a.toast("保存后生效");}});
   a.add(rows,clear,-1,48);
   LinearLayout col=(LinearLayout)rows.getParent().getParent();
   apply=a.button("保存权限",INK,WHITE,this::save);
   a.gap(col,8);a.add(col,apply,-1,46);refreshActions();
  }
  if(page==1)a.add(rows,a.button("移除此设备",0,a.AMBER,()->leave(()->{ Panel remove=new Panel(a,"移除协作者"); note(remove.box,label(true,selected)+" 将断开连接，再次使用需要重新配对。");
   a.add(remove.box,a.button("移除",0,a.AMBER,()->{remove.dismiss();submit("remove",devices.optJSONObject(selected).optString("id"),null);}),-1,48);
   a.add(remove.box,a.button("取消",0,INK,remove::dismiss),-1,48);remove.showList();
  })),-1,48);
 }
 void catalog(LinearLayout rows){
  if(page==1&&devices.length()==0)note(rows,"暂无协作设备。管理员身份只能在电脑托盘修改。");
  for(int i=0;i<(page==0?projects:devices).length();i++){
   int index=i,n=0;
   for(int j=0;j<count();j++)if((page==0?existing(i,j):existing(j,i))>0)n++;
   LinearLayout line=a.box(false);a.pad(line,10,8);line.setMinimumHeight(a.dp(58));
   TextView title=a.txt(label(page==1,i),15,INK,false);a.fill(line,title);
   String summary=page==0?(n==0?"未共享":n+" 台设备"):n+" 个项目";
   TextView sub=a.txt(summary,13,n==0?GREY:a.BLUE,false);a.ui.trail(sub,"right",GREY,14);line.addView(sub);
   line.setBackground(a.ui.touch(0,12));line.setFocusable(true);Ui.click(line,v->select(index));rows.addView(line);a.line(rows);
  }
 }
 void save(){
  JSONArray changes=new JSONArray();
  for(int j=0;j<count();j++)if(levels[j]!=level(j))changes.put(obj("project",project(page==0?selected:j),
   "device",devices.optJSONObject(page==0?j:selected).optString("id"),"level",levels[j]));
  if(changes.length()==0){a.toast("权限未变化");return;}
  boolean reducing=false;
  for(int j=0;j<count();j++)if(levels[j]<level(j))reducing=true;
  if(reducing)submit("save","",changes);else applyChanges("save","",changes,"",false);
 }
 void submit(String action,String id,JSONArray changes){
  if(saving||!isShowing())return;saving=true;refreshActions();
  w.api("/access",obj("action","preview","remove",changes==null,"device",id,"revision",data.optString("revision"),"changes",changes),r->{
   saving=false;refreshActions();
   if(!isShowing())return;
   String token=r.optString("token");
   if(token.isEmpty()){a.toast("请先更新电脑服务，或在托盘撤权");return;}
   int queued=r.optInt("queued"),running=r.optInt("running"),input=r.optInt("input"),approval=r.optInt("approval");
   boolean uncertain=r.optBoolean("uncertain");
   if(queued+running+input+approval==0&&!uncertain){applyChanges(action,id,changes,token,false);return;}
   Panel panel=new Panel(a,changes==null?"移除设备并交接任务":"调整权限并交接任务");
   LinearLayout body=a.box(true);
   String target=label(page==1,selected);
   if(page==0&&changes!=null){
    java.util.ArrayList<String> losing=new java.util.ArrayList<>();
    for(int j=0;j<count();j++)if(levels[j]<level(j))losing.add(label(true,j));
    target+=" · "+String.join("、",losing);
   }
   note(body,target);
   if(running>0)note(body,"执行中 "+running+" 个");
   if(queued>0)note(body,"排队消息 "+queued+" 条");
   if(approval+input>0)note(body,"待审批 "+approval+" 个 · 待回答 "+input+" 个");
   if(uncertain)note(body,"部分任务状态或送达结果未确认，请核对电脑端。");
   note(body,"默认保留执行中的任务，暂停相关排队消息。管理员可在「任务」中接管。");
   a.add(body,a.button(changes==null?"移除并保留任务":"仅调整权限",INK,WHITE,()->{
    panel.dismiss();applyChanges(action,id,changes,token,false);
   }),-1,48);
   note(body,"停止会取消受影响的未发送消息，尝试中断对应轮次，不回滚代码。");
   a.add(body,a.button(changes==null?"移除并尝试停止任务":"调整权限并尝试停止任务",0,a.ui.danger,()->{
    panel.dismiss();applyChanges(action,id,changes,token,true);
   }),-1,48);
   a.add(body,a.button("取消",0,GREY,panel::dismiss),-1,48);
   panel.showBody(body,true);
  },()->{saving=false;refreshActions();});
 }
 void applyChanges(String action,String id,JSONArray changes,String token,boolean stop){
  if(saving||!isShowing())return;saving=true;refreshActions();
  w.api("/access",obj("action",action,"device",id,"revision",data.optString("revision"),"changes",changes,"confirm",token,"stop",stop),r->{
   dismiss();
   String result=changes==null?"已移除设备":"权限已保存";
   if(r.optInt("unconfirmed")>0||r.optBoolean("uncertain"))result+=" · 部分任务请在电脑核对";
   else if(stop)result+=" · 已处理队列，已请求停止 "+r.optInt("requested")+" 个任务";
   a.toast(result);a.etag=a.sideTag="";a.refresh();
   if(a.sidebar!=null)a.sidebar.refreshOnOpen();
  },()->{saving=false;refreshActions();});
 }
 void invite(){
  if(saving)return;saving=true;
  w.api("/access",obj("action","invite"),r->{
   saving=false;String raw=r.optString("invite");
   if(!isShowing())return;
   try{
    int size=a.dp(228);
    com.google.zxing.common.BitMatrix m=new com.google.zxing.qrcode.QRCodeWriter().encode(raw,com.google.zxing.BarcodeFormat.QR_CODE,size,size);
    Bitmap bitmap=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
    int[] pixels=new int[size*size];
    for(int y=0;y<size;y++)for(int x=0;x<size;x++)pixels[y*size+x]=m.get(x,y)?0xff000000:0xffffffff;
    bitmap.setPixels(pixels,0,size,0,0,size,size);
    Panel prompt=new Panel(a,"添加协作者");prompt.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    LinearLayout body=a.box(true);ImageView code=new ImageView(a);code.setImageBitmap(bitmap);a.add(body,code,-1,228);
    note(body,"同一局域网扫码，5 分钟内有效。新设备默认无权限，配对后请分配项目。");
    a.add(body,a.button("完成并刷新",INK,WHITE,prompt::dismiss),-1,46);
    prompt.setOnDismissListener(d->{
     w.api("/access",obj("action","cancel","invite",raw),result->{if(isShowing()){dismiss();open(a,null);}});
    });
    prompt.showBody(body,true);prompt.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
   }catch(Exception e){a.toast("无法显示配对码");}
  },()->saving=false);
 }
}
