package lan.codex.mobile;

import java.util.*;
import org.json.*;
import static lan.codex.mobile.Workspace.obj;

final class NativeTools {
 final Main a;
 final Workspace w;
 final String id,turn;
 final int version;
 ContentPane pane;
 NativeTools(Main page){a=page;w=a.ws;id=a.thread;turn=a.turn;version=a.version;}
 boolean live(){
  return a.version==version&&a.resumed&&!w.locked&&!a.mobile.readonly&&id.equals(a.thread)&&turn.equals(a.turn);
 }
 void open(String op){
  boolean plugins=op.equals("plugins"),agents=op.equals("agents");
  String title=plugins?"插件管理":agents?"子代理进度":"本会话自动化";
  pane=new ContentPane(a,title);
  load(op,title);
 }
 void load(String op,String title){
  boolean plugins=op.equals("plugins"),agents=op.equals("agents");
  w.api("/native",obj("id",id,"op",op),data->{
   if(!pane.live())return;
   JSONArray rows=data.optJSONArray("rows");
   if(rows==null){pane.failed();return;}
   int count=rows.length();
   String[] names=new String[count+(agents||plugins?0:1)];
   for(int i=0;i<count;i++){
    JSONObject r=rows.optJSONObject(i);
    String label=r.optString("name","");
    if(label.isEmpty()||label.equals("null"))label=agents?"子代理 "+(i+1):"未命名";
    String detail=plugins?(!r.optBoolean("installed")?"未安装":r.optBoolean("enabled")?"已启用":"已停用")+" · "+r.optString("market"):
     agents?status(r.optString("status"))+" · "+r.optString("role",""):
      status(r.optString("status"))+" · "+r.optString("rrule");
    names[i]=label+"\n"+detail;
   }
   if(names.length>count)names[count]="新建定时任务";
   if(names.length==0){pane.message(agents?"本会话暂无可查看的子代理":"未读取到本机插件");return;}
   pane.rows(title+" · "+count,names,count>6,count,-1,i->{
    if(!live()){a.toast("会话已变化，请重新打开");return;}
    if(i==count){edit(null);return;}
    JSONObject r=rows.optJSONObject(i);
    if(agents){
     String text=r.optString("text");
     a.files.document(names[i],text.isEmpty()?"暂无公开回复":text,false,null);
    }else if(plugins)plugin(r,names[i]);else timer(r);
   });
  },pane::failed);
 }
 String status(String raw){
  switch(raw){
   case "ACTIVE":return "运行中";
   case "PAUSED":return "已暂停";
   case "completed":case "complete":return "已完成";
   case "inProgress":case "active":return "执行中";
   case "paused":return "已暂停";
   case "blocked":return "受阻";
   case "usageLimited":return "用量受限";
   case "budgetLimited":return "预算受限";
   default:return raw;
  }
 }
 void send(String title,JSONObject b,String list){
  w.confirm(title,()->{
   if(!live()){a.toast("轮次已变化，请重新打开");return;}
   try{b.put("id",id).put("turn",turn).put("confirm",true);}catch(JSONException e){return;}
   w.api("/native",b,r->{
    a.toast("桌面已确认");
    if(live()&&pane.live()){
     pane.message("正在加载…");
     load(list,list.equals("plugins")?"插件管理":"本会话自动化");
    }
   });
  });
 }
 void plugin(JSONObject r,String title){
  boolean install=r.optBoolean("install"),toggle=r.optBoolean("toggle"),enabled=r.optBoolean("enabled");
  String action=install?"安装":enabled?"停用":"启用";
  String info=r.optString("description")+"\n"+r.optString("version");
  Prompt p=new Prompt(a).setTitle(title).setNegativeButton("返回",null);
  if(!install&&!toggle)info+="\n安装授权、账号登录或受策略管理的插件请在电脑处理。";
  else p.setPositiveButton(action,(d,i)->send("确认"+action+"插件 "+r.optString("name")+"？将影响这台电脑上的其他项目和会话。",
   obj("op",install?"pluginInstall":"pluginToggle","key",r.optString("id"),"version",r.optString("version"),"enabled",!enabled),"plugins"));
  p.setMessage(info).show();
 }
 void timer(JSONObject r){
  boolean start="PAUSED".equals(r.optString("status"));
  String label=start?"恢复":"暂停";
  String info=r.optString("rrule")+"\n"+r.optString("prompt");
  new Prompt(a).setTitle(r.optString("name")).setMessage(info).setNegativeButton("返回",null)
   .setNeutralButton("编辑",(d,i)->edit(r))
   .setPositiveButton(label,(d,i)->send("确认"+label+"此会话的定时任务？"+(start?"自动执行会消耗额度。":"")+"\n"+info,
     obj("op",start?"timerResume":"timerPause","key",r.optString("id"),"updatedAt",r.optLong("updatedAt")),"timers")).show();
 }
 void edit(JSONObject r){
  if(!live())return;
  String rule=r==null?"":r.optString("rrule");
  String hoursBefore=r==null?"24":rule.matches("FREQ=HOURLY;INTERVAL=[0-9]+")?rule.substring(rule.lastIndexOf('=')+1):"";
  w.input("任务名称",r==null?"":r.optString("name"),name->
   w.input("执行内容",r==null?"":r.optString("prompt"),text->
    w.input("每隔几小时执行（1–168）",hoursBefore,interval->{
     int hours;
     try{hours=Integer.parseInt(interval);if(hours<1||hours>168)throw new NumberFormatException();}
     catch(NumberFormatException e){a.toast("请输入 1 至 168 的整数");return;}
     send(name+"\n"+text+"\n每 "+hours+" 小时一次。保存后暂停，手动恢复才会执行。"+(r==null?"":"这将替换原计划。"),
      obj("op",r==null?"timerCreate":"timerEdit","key",r==null?"":r.optString("id"),"updatedAt",r==null?0:r.optLong("updatedAt"),
       "name",name,"text",text,"hours",hours),"timers");
    })));
 }
 void goal(JSONObject r){
  String state=r.optString("status"),before=r.optString("objective");
  boolean paused="paused".equals(state);
  String[] labels={"修改目标",paused?"恢复目标":"暂停目标","标记完成"};
  w.menu("会话目标 · "+status(state),labels,i->{
   if(i==0)w.input("修改目标",before,value->change(r,"edit",labels[i],value));
   else change(r,i==2?"complete":paused?"active":"paused",labels[i],before);
  });
 }
 void change(JSONObject r,String change,String label,String objective){
  w.confirm(label+"？\n"+objective+"\n修改或恢复可能继续执行并消耗额度。",()->{
   if(!live()){a.toast("轮次已变化，请重新查看");return;}
   w.api("/action",obj("action","manageGoal","id",id,"turn",turn,"request",UUID.randomUUID().toString(),
    "status",r.optString("status"),"before",r.optString("objective"),"updatedAt",r.optLong("updatedAt"),"change",change,"objective",objective),
    result->{a.toast("已更新会话目标");a.refresh();});
  });
 }
}
