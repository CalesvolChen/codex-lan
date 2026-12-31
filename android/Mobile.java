package lan.codex.mobile;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import android.text.*;
import org.json.*;
import java.util.*;
import static lan.codex.mobile.Workspace.obj;

final class Mobile {
 final Main a;final Workspace w;
 Mobile(Main owner){a=owner;w=a.ws;}
 LinearLayout activityBox,details;
 TextView stepStatus;
 String shownCard="";
 View divider;LinearLayout panel;TextView summary,rail,railHeader;
 View newChat;
 boolean expanded,readonly,viewOnly;
 String stamp="";
 long changed;
 Continuity continuity;
 void detach(){
  newChat=null;continuity=null;
  remember();
  removeRail();summary=null;expanded=readonly=viewOnly=false;stamp="";shownCard="";activityBox=details=null;stepStatus=null;
 }
 void removeRail(){
  if(divider!=null){a.frame.removeView(divider);divider=null;}
  if(panel!=null){a.frame.removeView(panel);panel=null;}
  rail=railHeader=null;
 }
 void remember(){
  if(!a.screen.equals("chat")||a.timeline==null||a.timeline.rows.isEmpty())return;
  Timeline t=a.timeline;String key="reading:"+a.thread;
  if(t.distance()<a.dp(70)){w.put(key,"");return;}
  for(Map.Entry<Long,View> e:t.rows.entrySet())if(e.getValue().getBottom()>t.scroll.getScrollY()){
   w.put(key,e.getKey()+":"+(t.scroll.getScrollY()-e.getValue().getTop()));return;
  }
 }
 void attach(JSONObject row){
  if(a.timeline==null)return;
  String[] anchor=w.get("reading:"+a.thread).split(":");
  if(anchor.length==2)try{w.target=Long.parseLong(anchor[0]);w.offset=Integer.parseInt(anchor[1]);a.timeline.stick=false;}catch(Exception ignored){}
  activityBox=a.box(true);activityBox.setBackground(a.bg(a.ui.soft,a.tablet.tablet?14:19));
  details=a.box(true);a.pad(details,14,0);
  summary=a.button("",0,a.INK,()->{expanded=!expanded;update(a.studio.last);});
  summary.setOnLongClickListener(v->{a.studio.timeline(0);return true;});
  summary.setTextSize(13);summary.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);a.pad(summary,16,a.tablet.tablet?6:9);
  summary.setMinimumHeight(a.dp(a.tablet.tablet?40:44));activityBox.addView(summary,-1,-2);activityBox.addView(details);
  activityBox.setVisibility(View.GONE);a.root.addView(activityBox,a.ui.inset(-2,a.tablet.tablet?12:14,a.tablet.tablet?4:2));
  continuity=new Continuity(a);
  addRail();
 }
 int width(){return a.getResources().getConfiguration().screenWidthDp;}
 boolean wide(){return width()>=760;}
 int leftWidth(){return Math.min(315,Math.max(280,width()/4));}
 String layoutKey(String key){return a.tablet.desktop()?"keyboard."+key:key;}
 String leftKey(){return width()<840?"portraitLeft":layoutKey("hideLeft");}
 boolean showRail(){
  String value=w.get(layoutKey("rail"));
  if(value.isEmpty())return !a.tablet.split();
  return value.equals("on");
 }
 boolean showLeft(){return a.tablet.split()||wide()&&(width()<840?w.get(leftKey()).equals("on"):w.get(leftKey()).isEmpty());}
 int maxRail(){return Math.min(400,width()-(a.sidebar==null?0:leftWidth())-28-560);}
 boolean fitsRail(){return width()>=1080&&maxRail()>=220&&a.timeline!=null;}
 void addRail(){
  if(fitsRail()&&showRail()){
   panel=a.box(true);panel.setBackgroundColor(a.ui.soft);a.pad(panel,16,14);
   TextView grip=a.txt("⋮",20,a.GREY,true);divider=grip;grip.setGravity(Gravity.CENTER);grip.setBackground(a.ui.touch(0,8));grip.setContentDescription("左右拖动调整详情宽度");
   grip.setPointerIcon(PointerIcon.getSystemIcon(a,PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW));
   grip.setOnTouchListener(new View.OnTouchListener(){
    float start;int width;boolean moved;
    public boolean onTouch(View v,MotionEvent e){
     if(panel==null)return false;
     switch(e.getActionMasked()){
      case MotionEvent.ACTION_DOWN:start=e.getRawX();width=panel.getWidth();moved=false;return true;
      case MotionEvent.ACTION_MOVE:
       if(!moved&&Math.abs(start-e.getRawX())<a.dp(5))return true;
       moved=true;ViewGroup.LayoutParams lp=panel.getLayoutParams();lp.width=Math.max(a.dp(220),Math.min(a.dp(maxRail()),width+Math.round(start-e.getRawX())));panel.setLayoutParams(lp);return true;
      case MotionEvent.ACTION_UP:
       if(moved)a.prefs.edit().putInt(layoutKey("railWidth"),Math.round(panel.getLayoutParams().width/a.getResources().getDisplayMetrics().density)).apply();return true;
      case MotionEvent.ACTION_CANCEL:ViewGroup.LayoutParams p=panel.getLayoutParams();p.width=width;panel.setLayoutParams(p);return true;
     }return true;
    }
   });
   a.add(a.frame,grip,28,-1);
   a.frame.addView(panel,new LinearLayout.LayoutParams(a.dp(Math.min(maxRail(),Math.max(220,a.prefs.getInt(layoutKey("railWidth"),Math.min(292,width()/5+8))))),-1));
   LinearLayout heading=a.box(false);a.fill(heading,a.ui.heading("本轮详情",18));
   a.add(panel,heading,-1,48);a.line(panel);
   railHeader=a.txt("",14,a.GREEN,true);a.pad(railHeader,6,16);a.add(panel,railHeader,-1,-2);
   ScrollView sc=new ScrollView(a);rail=a.txt("",14,a.INK,false);rail.setLineSpacing(a.dp(5),1);a.pad(rail,6,8);sc.addView(rail);a.fill(panel,sc);
   a.gap(panel,8);a.line(panel);a.gap(panel,8);
   railAction("clock","执行时间线",()->a.studio.timeline(0));if(!a.restricted)railAction("image","会话媒体",this::files);
  }
 }
 void railAction(String icon,String name,Runnable action){
  TextView v=a.button(name,0,a.INK,action);v.setTextSize(15);a.ui.lead(v,icon,icon.equals("folder")?a.BLUE:a.GREY,20,12);
  v.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);a.pad(v,8,0);a.add(panel,v,-1,48);
 }
 void layout(){
  if(!wide()){a.toast("窗口宽度达到 760 dp 后可使用分栏");return;}
  boolean left=a.sidebar!=null;
  ArrayList<String> names=new ArrayList<>();
  if(!a.tablet.split())names.add(left?"收起会话栏":"显示会话栏");
  if(fitsRail()){
   names.add(panel==null?"显示本轮详情":"收起本轮详情");
   names.add("紧凑详情");
   names.add("标准详情");
   if(maxRail()>=360)names.add("宽详情");
  }
  names.add("恢复自动布局");
  w.menu(a.tablet.split()?"本轮详情栏":"宽屏布局",names.toArray(new String[0]),index->{
   int i=index+(a.tablet.split()?1:0);
   if(index==names.size()-1){
    a.prefs.edit().remove(leftKey()).remove(layoutKey("rail")).remove(layoutKey("railWidth")).apply();
   }else if(i==0)w.put(leftKey(),width()<840?(left?"":"on"):(left?"yes":""));
   else{
    w.put(layoutKey("rail"),i==1&&panel!=null?"off":"on");
    if(i>1)a.prefs.edit().putInt(layoutKey("railWidth"),new int[]{0,0,240,292,360}[i]).apply();
   }
   applyLayout();
  });
 }
 void toggle(boolean right){
  if(!wide()||right&&!fitsRail()){a.toast(right?"此处无法显示本轮详情":"窗口较窄，请使用会话抽屉");return;}
  if(right)w.put(layoutKey("rail"),panel==null?"on":"off");
  else w.put(leftKey(),width()<840?(a.sidebar==null?"on":""):(a.sidebar==null?"":"yes"));
  applyLayout();
 }
 void applyLayout(){
   boolean left=a.sidebar!=null;
   Timeline t=a.timeline;
   View anchor=null;int offset=0;
   if(t!=null&&!t.stick){
    for(View row:t.rows.values())if(row.getBottom()>t.scroll.getScrollY()){
     anchor=row;offset=t.scroll.getScrollY()-row.getTop();break;
    }
   }
   removeRail();
   if(left!=showLeft()){
    if(left){a.frame.removeView(a.sidebar);a.sidebar=null;}
    else{
     a.sidebar=new SideList(a);
     a.frame.addView(a.sidebar,0,new LinearLayout.LayoutParams(a.dp(leftWidth()),-1));
     a.sidebar.refreshOnOpen();
    }
    a.bar.removeAllViews();a.header(a.title,true);
   }
   addRail();update(a.studio.last);
   if(a.composer!=null)a.composer.layoutDock();
   if(t==null)return;
   View row=anchor;int delta=offset;
   t.scroll.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
    public boolean onPreDraw(){
     t.scroll.getViewTreeObserver().removeOnPreDrawListener(this);
     if(a.timeline!=t||t.dragging)return true;
     if(row!=null&&row.isAttachedToWindow())t.scroll.scrollTo(0,row.getTop()+Math.min(delta,row.getHeight()-1));
     else if(t.stick)t.scroll.scrollTo(0,t.body.getHeight());
     return true;
    }
   });
 }
 void counts(LinearLayout line,JSONObject data){
  TextView add=a.txt("+"+data.optInt("plus"),13,a.GREEN,true),del=a.txt("−"+data.optInt("minus"),13,a.ui.danger,true);
  line.addView(add);a.space(line,10);line.addView(del);
 }
 void renderSteps(JSONObject card,int files){
  details.removeAllViews();a.line(details);
  LinearLayout info=a.box(false);a.pad(info,2,0);
  stepStatus=a.txt("",12,a.GREY,false);a.one(stepStatus);a.fill(info,stepStatus);
  if(files>0)counts(info,card);
  a.add(details,info,-1,36);
  JSONArray changes=card.optJSONArray("changes");
  if(changes!=null&&changes.length()>0){
   ScrollView sc=new ScrollView(a);LinearLayout rows=a.box(true);sc.addView(rows);
   for(int i=0;i<changes.length();i++){
    JSONObject f=changes.optJSONObject(i);LinearLayout row=a.box(false);a.pad(row,2,0);
    TextView name=a.txt(f.optString("name"),14,a.INK,false);a.one(name);name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
    a.ui.lead(name,"file",a.GREY,16,8);a.fill(row,name);a.space(row,8);counts(row,f);
    a.add(rows,row,-1,34);
   }
   details.addView(sc,-1,Math.min(a.dp(34*changes.length()),Math.min(a.dp(136),a.frame.getHeight()/6)));
  }else if(!card.optString("plan").isEmpty()){
   TextView plan=a.txt(card.optString("plan"),14,a.INK,false);plan.setMaxLines(2);plan.setEllipsize(TextUtils.TruncateAt.END);details.addView(plan);
  }
  a.gap(details,4);a.line(details);
  TextView more=a.button("执行时间线",0,a.GREY,()->a.studio.timeline(0));more.setTextSize(13);
  more.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);a.ui.trail(more,"right",a.GREY,15);a.add(details,more,-1,42);
 }
 String timedHeader(JSONObject card){
  int count=card.optInt("count");
  String text=a.studio.progress.getText().toString();
  if(card.optInt("files")>0)text+="  ·  "+card.optInt("files")+" 个文件";
  if(count>0&&card.optInt("files")==0)text+="   ·   "+count+" 步";
  if(System.currentTimeMillis()-changed>180000)text+=" · 3 分钟未记录新步骤";
  return text;
 }
 void refreshTime(JSONObject data){
  JSONObject card=data.optJSONObject("card");
  if(summary==null||card==null||readonly||data.optBoolean("inherited"))return;
  TextView label=rail!=null?railHeader:summary;
  if(label!=null)label.setText(timedHeader(card));
 }
 void update(JSONObject r){
  if(r==null||summary==null)return;
  boolean archived=r.optBoolean("archived");
  if(r.has("archived"))try{
   JSONObject row=w.row(a.thread);
   if(row.optBoolean("archived")!=archived)row.put("archived",archived).put("folder",archived?"archive":"");
  }catch(JSONException ignored){}
  if(!viewOnly&&r.optBoolean("viewOnly")){
   a.save();a.studio.close();if(a.editor!=null&&a.editor.length()>0)a.toast("项目权限为仅查看，草稿保留在本机");else a.toast("项目权限为仅查看");
  }
  viewOnly=r.optBoolean("viewOnly");readonly=r.optBoolean("readonly");
  if(newChat!=null)newChat.setVisibility(viewOnly?View.GONE:View.VISIBLE);
  if(viewOnly){
   String state="running".equals(a.activity)?"执行中 · 仅查看":"仅查看";
   a.status.setText(state+(a.projectName.isEmpty()?"":" · "+a.projectName));
  }
  a.composer.state();
  if(continuity!=null)continuity.update();
  JSONObject card=r.optJSONObject("card");if(card==null){activityBox.setVisibility(View.GONE);return;}
  if(!stamp.equals(card.toString())){changed=System.currentTimeMillis();stamp=card.toString();}
  int files=card.optInt("files"),count=card.optInt("count"),fail=card.optInt("fail");
  boolean run="running".equals(a.activity);
  if(!run&&("completed".equals(r.optString("status"))||r.optBoolean("replyReady")))fail=0;
  String badge=(files>0?files+" 个文件  +"+card.optInt("plus")+"  −"+card.optInt("minus")+"   ":"")+(fail>0?fail+" 步异常   ":"")+(card.optInt("agents")>0?card.optInt("agents")+" 次协作":"");
  String header=archived?"已归档 · 取消归档后可继续对话":r.optBoolean("viewOnly")?"仅查看 · 问题目录":readonly?"只读 · 请检查桌面版本":r.optBoolean("inherited")?"分支 · 已继承源会话上下文":run?timedHeader(card):badge.isEmpty()?"本轮动态  ·  "+count+" 步":badge.trim();

  if(rail!=null){
   railHeader.setText(header);railHeader.setTextColor(run?a.GREEN:a.GREY);a.ui.lead(railHeader,run?"running":"tasks",run?a.GREEN:a.GREY,18,8);
   StringBuilder b=new StringBuilder(header.equals(badge.trim())?"":badge.trim());
   JSONArray changes=card.optJSONArray("changes");
   for(int i=0;changes!=null&&i<changes.length();i++){
    JSONObject f=changes.optJSONObject(i);b.append("\n").append(f.optString("name")).append("   +").append(f.optInt("plus")).append("   −").append(f.optInt("minus"));
   }
   if(!card.optString("plan").isEmpty())b.append("\n\n").append(card.optString("plan"));
   rail.setText(b.toString().trim());
  }
  summary.setOnClickListener(v->{if(viewOnly&&a.timeline!=null)a.timeline.directory.show();else if(archived)w.mark(a.thread,"folder","");else if(readonly)w.info();
   else{expanded=!expanded;update(r);}});
  a.ui.show(activityBox,readonly||r.optBoolean("inherited")||rail==null&&(fail>0||run));
  boolean special=readonly;
  summary.setMaxLines(expanded?2:1);summary.setEllipsize(TextUtils.TruncateAt.END);
  
  if(run&&!special&&!archived){
   summary.setCompoundDrawablesRelativeWithIntrinsicBounds(a.ui.icon("running",a.GREEN,16),null,
    a.ui.icon(expanded?"up":"down",a.GREY,16),null);
   summary.setCompoundDrawablePadding(a.dp(8));
  }else a.ui.trail(summary,special?"right":expanded?"up":"down",a.GREY,16);
  summary.setText(!special&&!run&&files>0?"文件变更  ·  "+files+" 个文件"+(fail>0?"  ·  "+fail+" 步异常":run?"  ·  "+count+" 步":""):header);
  summary.setTextColor(readonly||!run&&fail>0&&!special?a.AMBER:run&&!special?a.GREY:a.INK);
  if(expanded&&!special&&rail==null&&!shownCard.equals(stamp)){
   shownCard=stamp;renderSteps(card,files);
  }
  if(stepStatus!=null&&expanded)stepStatus.setText(fail>0?fail+" 步异常":"本轮执行记录");
  a.ui.show(details,expanded&&!special&&rail==null);
 }
 void commands(){
  boolean fresh=a.thread.startsWith("new:");
  if(a.restricted&&!fresh){a.toast("协作设备不支持会话指令");return;}
  Studio.Menu actions=new Studio.Menu(a.studio,"快捷指令");
  if(!a.restricted)actions.add("tools>","/skills    本机技能",()->catalog(true))
   .add("tools>","/plugins    插件",()->catalog(false));
  actions.add(fresh?"tasks":"tasks>",fresh?"/plan    插入计划提示词":"/plan    下一轮模式",()->{
    if(fresh)w.insert("请先制定详细计划，列出步骤、风险和验收标准，等我确认后再执行。\n");
    else modes();
   });
  if(!fresh)actions.add("|tasks","/goal    会话目标",this::goal)
   .add("select","/compact    压缩上下文",()->action("compact",0,""));
  actions.show();
 }
 void goal(){
  java.util.function.BooleanSupplier target=a.studio.dialogTarget();
     String current=a.turn;
     w.api("/goal",obj("id",a.thread,"turn",current),r->{
   if(!target.getAsBoolean())return;
      if(!current.equals(a.turn)){a.toast("轮次已变化，请刷新");return;}
      String status=r.optString("status");
      if(!status.isEmpty()&&!status.equals("completed")&&!status.equals("complete")){
       new Prompt(a).setTitle("已有目标 · "+status).setMessage(r.optString("objective")+"\n\n请先在电脑端管理已有目标。").setPositiveButton("关闭",null).show();return;
      }
      w.input("长期目标","",s->{if(current.equals(a.turn))action("goal",0,s);else a.toast("轮次已变化，请刷新");});
     });
 }
 void catalog(boolean skills){
  if("new:".equals(a.thread)){
   new Prompt(a).setTitle("请先选择项目").setMessage("选择项目后才能读取本机技能和插件。")
    .setPositiveButton("选择项目",(d,i)->{a.studio.close();Composer.pick(a);}).setNegativeButton("返回",null).show();
   return;
  }
  ContentPane pane=new ContentPane(a,skills?"技能":"插件");
  w.api("/inventory",obj("id",a.thread),r->{
   ArrayList<JSONObject> refs=new ArrayList<>();JSONArray rows=r.optJSONArray("rows");
   for(int i=0;i<rows.length();i++){JSONObject x=rows.optJSONObject(i);if(x.optString("type").equals(skills?"skill":"plugin"))refs.add(x);}
   refs.sort(Comparator.comparing(o->o.optString("name")));
   boolean live=r.optBoolean("native");
   String[] labels=new String[refs.size()];
   for(int i=0;i<refs.size();i++){
    JSONObject x=refs.get(i);String desc=x.optString("description");
    String detail=skills?desc:!live?"缓存":x.optBoolean("enabled")?"已启用":"未启用";
    labels[i]=x.optString("name")+(detail.isEmpty()?"":"\n"+detail);
   }
   pane.rows((skills?"技能":"插件")+(live?"":" · 本机缓存，仅引用名称")+" · "+refs.size()+" 项",labels,true,i->{
    JSONObject x=refs.get(i);String name=x.optString("name");
    if(live&&!skills&&!x.optBoolean("enabled")){a.toast("请先在电脑端启用插件");return;}
    if(live&&skills&&a.composer!=null)a.composer.picker.rememberLabel(x);
    pane.win.dismiss();w.insert(live?"【"+(skills?"技能":"插件")+"·"+name+"】 ":skills?"$"+name+" ":"请在可用时使用插件 "+name+" ");
   });
  },pane::failed);
 }
 void modes(){
  ContentPane pane=new ContentPane(a,"下一轮模式");
  w.api("/modes",obj("id",a.thread),r->{
   JSONArray modes=r.optJSONArray("modes");if(modes==null||modes.length()==0){pane.message("当前桌面暂不提供会话模式");return;}
   String[] names=new String[modes.length()];for(int i=0;i<names.length;i++)names[i]=modes.optString(i).equals("plan")?"计划模式":"默认模式";
   pane.rows("下一轮 · 保持模型和推理强度",names,false,i->{pane.win.dismiss();action(modes.optString(i),0,"");});
  },pane::failed);
 }
 void diagnostics(){
  java.util.function.BooleanSupplier target=a.studio.dialogTarget();
  w.api("/info",obj(),r->w.api("/usage",obj("id",a.thread),u->{
   if(!target.getAsBoolean())return;
   JSONObject d=a.studio.last;if(d==null)return;
   String use=u.optLong("window")>0?"上一次请求 "+u.optLong("used")+" / "+u.optLong("window")+" tokens\n输入 "+u.optLong("input")+" · 输出 "+u.optLong("output"):"当前无可核实的上下文数据";
   new Prompt(a).setTitle("会话诊断").setMessage("实际模型 "+d.optString("model")+" · "+d.optString("effort")+"\n"+use+"\n累计 "+d.optLong("tokens")+" tokens（不是剩余额度）\n服务 "+r.optString("version")+"\n"+(r.optBoolean("readonly")?"只读":"桌面已连接")+"\n模块 "+r.optString("features")).setPositiveButton("关闭",null).show();
  }));
 }
 void action(String op,long pos,String objective){
  if("fork".equals(op)&&a.timeline!=null&&a.timeline.rows.get(pos)!=null){
   try{if(new JSONObject((String)a.timeline.rows.get(pos).getTag()).optBoolean("inherited")){a.toast("请先回到源会话，从原始消息创建分支");return;}}catch(Exception ignored){}
  }
  if(a.sending||!"completed".equals(a.phase)||!"idle".equals(a.activity)){a.toast("请等待本轮正常结束");return;}
  String turn=a.turn,id=a.thread;int rev=a.version;
  String message=op.equals("plan")||op.equals("default")?"将当前会话的下一轮设置为"+(op.equals("plan")?"计划模式":"默认模式")+"？":op.equals("fork")?"从所选消息所在轮次结束处创建桌面分支？两个会话共用项目文件。不会在新会话自动发送。":op.equals("goal")?"将目标提交到当前会话？可能继续执行并消耗额度。\n"+objective:"由桌面压缩当前会话上下文？可能消耗额度。";
  w.confirm(message,()->{
   if(rev!=a.version||!turn.equals(a.turn))return;
   w.api("/action",obj("action",op,"id",id,"turn",turn,"pos",pos,"objective",objective,"request",UUID.randomUUID().toString()),r->{
    String next=r.optString("id");
    if(next.isEmpty()){a.toast("已提交到桌面");a.refresh();return;}
    a.toast(r.optBoolean("synced")?"已创建分支":"分支已创建，请核对桌面同步");
    for(String k:new String[]{"model","effort"})w.put(k+next,w.get(k+id));
    w.open(obj("id",next,"project",a.projectName,"title","分支 · "+a.title));
   });
  });
 }
 void files(){new Album(a);}
}
