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
 boolean expanded,readonly;
 String stamp="";
 long changed;
 void detach(){
  remember();branchDraft="";notes="";
  removeRail();summary=null;expanded=readonly=false;stamp="";shownCard="";activityBox=details=null;stepStatus=null;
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
   TextView grip=a.txt("⋮",20,a.GREY,true);divider=grip;grip.setGravity(Gravity.CENTER);grip.setBackground(a.ui.touch(0,8));grip.setContentDescription("左右拖动调整详情宽度，点按选择布局");grip.setOnClickListener(v->layout());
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
       if(!moved)v.performClick();else a.prefs.edit().putInt(layoutKey("railWidth"),Math.round(panel.getLayoutParams().width/a.getResources().getDisplayMetrics().density)).apply();return true;
      case MotionEvent.ACTION_CANCEL:ViewGroup.LayoutParams p=panel.getLayoutParams();p.width=width;panel.setLayoutParams(p);return true;
     }return true;
    }
   });
   a.add(a.frame,grip,28,-1);
   a.frame.addView(panel,new LinearLayout.LayoutParams(a.dp(Math.min(maxRail(),Math.max(220,a.prefs.getInt(layoutKey("railWidth"),Math.min(292,width()/5+8))))),-1));
   LinearLayout heading=a.box(false);a.fill(heading,a.ui.heading("本轮详情",18));
   TextView adjust=a.button("调整",0,a.GREY,this::layout);adjust.setTextSize(14);a.add(heading,adjust,48,44);a.add(panel,heading,-1,48);a.line(panel);
   railHeader=a.txt("",14,a.GREEN,true);a.pad(railHeader,6,16);a.add(panel,railHeader,-1,-2);
   ScrollView sc=new ScrollView(a);rail=a.txt("",14,a.INK,false);rail.setLineSpacing(a.dp(5),1);a.pad(rail,6,8);sc.addView(rail);a.fill(panel,sc);
   a.gap(panel,8);a.line(panel);a.gap(panel,8);
   railAction("clock","执行时间线",()->a.studio.timeline(0));railAction("folder","文件中心",this::files);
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
  readonly=r.optBoolean("readonly");a.composer.state();
  JSONObject card=r.optJSONObject("card");if(card==null){activityBox.setVisibility(View.GONE);return;}
  if(!stamp.equals(card.toString())){changed=System.currentTimeMillis();stamp=card.toString();}
  int files=card.optInt("files"),count=card.optInt("count"),fail=card.optInt("fail");
  boolean run="running".equals(a.activity);
  if(!run&&("completed".equals(r.optString("status"))||r.optBoolean("replyReady")))fail=0;
  String badge=(files>0?files+" 个文件  +"+card.optInt("plus")+"  −"+card.optInt("minus")+"   ":"")+(fail>0?fail+" 步异常   ":"")+(card.optInt("agents")>0?card.optInt("agents")+" 次协作":"");
  String header=archived?"已归档 · 取消归档后可继续对话":readonly?"只读 · 请检查桌面版本":r.optBoolean("inherited")?"分支 · 已继承源会话上下文":run?timedHeader(card):badge.isEmpty()?"本轮动态  ·  "+count+" 步":badge.trim();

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
  summary.setOnClickListener(v->{if(archived)w.mark(a.thread,"folder","");else if(readonly)w.info();
   else if(r.optBoolean("inherited"))branches();

   else{expanded=!expanded;update(r);}});
  a.ui.show(activityBox,readonly||r.optBoolean("inherited")||rail==null&&(fail>0||run));
  boolean special=readonly||r.optBoolean("inherited");
  summary.setMaxLines(2);summary.setEllipsize(TextUtils.TruncateAt.END);
  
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
  w.menu("快捷指令",new String[]{"项目模型偏好","/skills    本机技能","/plugins    插件与启用状态","/plan    计划与默认模式","/review    代码审查 · 提示词","/goal    设置会话目标","/compact    压缩上下文","用量与连接能力","宽屏布局"},i->{
   if(fresh&&i>=5){a.toast("请先创建会话");return;}
   switch(i){
    case 0:models();break;
    case 1:case 2:catalog(i==1);break;
    case 3:if(!fresh){modes();break;}w.insert("请先制定详细计划，列出步骤、风险和验收标准，等我确认后再执行。\n");break;
    case 4:w.insert("请只读审查当前工作区的改动，按严重程度列出问题、文件及行号，并说明测试缺口。");break;
    case 5:
     String current=a.turn;
     w.api("/goal",obj("id",a.thread,"turn",current),r->{
      if(!current.equals(a.turn)){a.toast("轮次已变化，请刷新");return;}
      String status=r.optString("status");
      if(!status.isEmpty()&&!status.equals("completed")&&!status.equals("complete")){
       new Prompt(a).setTitle("已有目标 · "+status).setMessage(r.optString("objective")+"\n\n请先在电脑端管理已有目标。").setPositiveButton("关闭",null).show();return;
      }
      w.input("长期目标","",s->{if(current.equals(a.turn))action("goal",0,s);else a.toast("轮次已变化，请刷新");});
     });break;
    case 6:action("compact",0,"");break;
    case 7:diagnostics();break;
    case 8:layout();
   }
  });
 }
 void models(){
  String id=a.thread;
  w.menu("项目模型偏好",new String[]{"将当前选择设为此项目新会话默认","清除此项目默认"},i->{
   w.api("/projects",obj(),r->{JSONArray rows=r.optJSONArray("projects");String project="";
    for(int k=0;k<rows.length();k++){JSONObject x=rows.optJSONObject(k);if(id.equals("new:"+x.optString("id"))||!id.startsWith("new:")&&a.projectName.equals(x.optString("name"))){if(!project.isEmpty()){a.toast("项目重名，请在新会话中设置");return;}project=x.optString("id");}}
    if(project.isEmpty()){a.toast("无法匹配项目");return;}
    if(i==0&&w.get("model"+id).isEmpty()){a.toast("请先明确选择模型");return;}
    for(String key:new String[]{"model","effort"})w.put("default:"+key+project,i==0?w.get(key+id):"");a.toast("已更新此手机的项目偏好");
   });
  });
 }
 void catalog(boolean skills){
  w.api("/inventory",obj("id",a.thread),r->{
   ArrayList<JSONObject> refs=new ArrayList<>();JSONArray rows=r.optJSONArray("rows");
   for(int i=0;i<rows.length();i++){JSONObject x=rows.optJSONObject(i);if(x.optString("type").equals(skills?"skill":"plugin"))refs.add(x);}
   refs.sort(Comparator.comparing(o->o.optString("name")));
   chooseRef(skills,refs,"",r.optBoolean("native"));
  });
 }
 void chooseRef(boolean skill,ArrayList<JSONObject> refs,String q,boolean live){
  ArrayList<String> labels=new ArrayList<>();ArrayList<JSONObject> matched=new ArrayList<>();labels.add("搜索名称和简介");
  for(JSONObject x:refs){
   String desc=x.optString("description"),name=x.optString("name");if(!(name+" "+desc).toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT)))continue;
   matched.add(x);labels.add(name+(skill?desc.isEmpty()?"":"\n"+desc.substring(0,Math.min(96,desc.length())):!live?" · 缓存":x.optBoolean("enabled")?" · 已启用":" · 未启用"));
  }
  w.menu((live?"桌面可用清单":"本机缓存 · 仅引用名称")+" · "+matched.size()+" 项",labels.toArray(new String[0]),i->{
   if(i==0){w.input("搜索",q,s->chooseRef(skill,refs,s,live));return;}
   JSONObject x=matched.get(i-1);String name=x.optString("name");if(live&&!skill&&!x.optBoolean("enabled")){a.toast("请先在电脑端启用插件");return;}
   w.insert(live?"【"+(skill?"技能":"插件")+"·"+name+"】 ":skill?"$"+name+" ":"请在可用时使用插件 "+name+" ");
  });
 }
 void modes(){
  w.api("/modes",obj("id",a.thread),r->{
   JSONArray modes=r.optJSONArray("modes");if(modes==null||modes.length()==0){a.toast("当前桌面暂不提供会话模式");return;}
   String[] names=new String[modes.length()];for(int i=0;i<names.length;i++)names[i]=modes.optString(i).equals("plan")?"计划模式":"默认模式";
   w.menu("下一轮 · 保持当前模型和推理强度",names,i->action(modes.optString(i),0,""));
  });
 }
 void diagnostics(){
  w.api("/info",obj(),r->w.api("/usage",obj("id",a.thread),u->{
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
  String turn=a.turn,id=a.thread,draft=branchDraft;branchDraft="";int rev=a.version;
  String message=op.equals("plan")||op.equals("default")?"将当前会话的下一轮设置为"+(op.equals("plan")?"计划模式":"默认模式")+"？":op.equals("fork")?"从所选消息所在轮次结束处创建桌面分支？两个会话共用项目文件。不会在新会话自动发送。":op.equals("goal")?"将目标提交到当前会话？可能继续执行并消耗额度。\n"+objective:"由桌面压缩当前会话上下文？可能消耗额度。";
  w.confirm(message,()->{
   if(rev!=a.version||!turn.equals(a.turn))return;
   w.api("/action",obj("action",op,"id",id,"turn",turn,"pos",pos,"objective",objective,"request",UUID.randomUUID().toString()),r->{
    String next=r.optString("id");
    if(next.isEmpty()){a.toast("已提交到桌面");a.refresh();return;}
    JSONArray branches=w.array("branches");branches.put(obj("id",next,"source",id,"title",a.title,"pos",pos));w.put("branches",branches.toString());
    a.toast(r.optBoolean("synced")?"已创建分支":"分支已创建，请核对桌面同步");
    for(String k:new String[]{"model","effort"})w.put(k+next,w.get(k+id));
    if(!draft.isEmpty())w.put("draft"+next,draft);
    w.open(obj("id",next,"project",a.projectName,"title","分支 · "+a.title));
   });
  });
 }
 void branches(){variants(-1);}
 void variants(long pos){
  w.api("/branches",pos<0?obj("id",a.thread):obj("id",a.thread,"pos",pos),r->{
   JSONArray rows=r.optJSONArray("rows");
   if(rows==null||rows.length()==0){if(pos<0)localBranches();else a.toast("请从源会话的原始消息查看");return;}
   String[] names=new String[rows.length()];
   for(int i=0;i<names.length;i++){JSONObject row=rows.optJSONObject(i);String kind=row.optString("kind"),s=row.optString("text").replace('\n',' ');
    names[i]=(kind.equals("source")?"来源":kind.equals("original")?"原回答":"分支首答")+" · "+row.optString("title")+"\n"+(s.isEmpty()?"暂无答复":s.substring(0,Math.min(s.length(),96)));}
   w.menu(pos<0?"会话关系":"原轮次与分支首答 · 内容可能不同",names,i->{
    JSONObject row=rows.optJSONObject(i);
    new Prompt(a).setTitle(row.optString("title")).setMessage(row.optString("text").isEmpty()?"暂无答复":row.optString("text")).setNeutralButton("返回对比",(d,j)->variants(pos)).setPositiveButton("定位会话",(d,j)->{
     if(!a.thread.equals(row.optString("id")))w.open(obj("id",row.optString("id"),"project",a.projectName,"title",row.optString("title")));
     if(row.has("pos")){w.target=row.optLong("pos");a.refresh();}
    }).show();
   });
  });
 }
 void localBranches(){
  JSONArray rows=w.array("branches");ArrayList<String> labels=new ArrayList<>(),ids=new ArrayList<>();
  for(int i=0;i<rows.length();i++){JSONObject x=rows.optJSONObject(i);boolean child=x.optString("source").equals(a.thread);
   if(child||x.optString("id").equals(a.thread)){labels.add((child?"分支  ":"来源  ")+x.optString("title")+" · #"+x.optLong("pos"));ids.add(x.optString(child?"id":"source"));}}
  if(ids.isEmpty()){a.toast("在回复下方的更多菜单中创建分支");return;}
  w.menu("本机创建的会话分支",labels.toArray(new String[0]),i->w.open(obj("id",ids.get(i),"project",a.projectName,"title",labels.get(i))));
 }
 void files(){
  w.menu("文件中心",new String[]{"当前会话","同目录项目 · 最近 80 个会话","下载记录","传输与缓存","项目文件树"},i->{
   if(i==2){a.files.history();return;}if(i==3){a.media.transfers();return;}if(i==4){a.files.browse("tree","","",false,0);return;}
   String[] kinds={"全部文件","图片","视频与音频","文档","代码","压缩包"};
   w.menu("筛选类型",kinds,j->w.menu("日期",new String[]{"所有日期","今天","过去 7 天","过去 30 天"},k->{Calendar cal=Calendar.getInstance();cal.set(Calendar.HOUR_OF_DAY,0);cal.set(Calendar.MINUTE,0);cal.set(Calendar.SECOND,0);cal.set(Calendar.MILLISECOND,0);cal.add(Calendar.DAY_OF_MONTH,k==2?-6:k==3?-29:0);listFiles(i,j,0,"",k==0?0:cal.getTimeInMillis());}));
  });
 }
 void listFiles(int scope,int kind,int offset,String q,long since){
  w.api("/files",obj("id",a.thread,"scope",scope==1?"project":"thread","offset",offset,"since",since),r->{
   JSONArray rows=r.optJSONArray("rows");ArrayList<String> names=new ArrayList<>();ArrayList<JSONObject> refs=new ArrayList<>();
   names.add("搜索文件名  "+q);names.add("批量缓存本页匹配文件");
   String[] patterns={".*","png|jpg|gif|webp|jpeg","mp4|mov|m4v|webm|wav|mp3|m4a","pdf|docx|xlsx|pptx|txt|md|csv","java|py|html|js|ts|json|kt|cs|rs|go|css|xml|mjs|jsx|tsx|vue|swift|cpp|hpp|c|h|sql|yaml|yml|ps1|sh|toml|gradle|dart|bat|cmd","zip|7z"};
   for(int i=0;i<rows.length();i++){JSONObject x=rows.optJSONObject(i);String name=x.optString("name").toLowerCase(Locale.ROOT);
    if(!name.contains(q.toLowerCase(Locale.ROOT))||!name.substring(name.lastIndexOf('.')+1).matches(patterns[kind]))continue;
    names.add(x.optString("name")+"\n"+android.text.format.Formatter.formatShortFileSize(a,x.optLong("size"))+" · "+android.text.format.DateFormat.format("MM-dd HH:mm",x.optLong("time"))+" · "+x.optString("title"));refs.add(x);}
   if(r.optInt("next")>0)names.add("更早的文件");
   w.menu("文件中心 · 本页 "+refs.size()+" 项",names.toArray(new String[0]),i->{
    if(i==0){w.input("文件名",q,s->listFiles(scope,kind,0,s,since));return;}
    if(i==1){a.media.batch(refs);return;}
    if(i>=refs.size()+2){listFiles(scope,kind,r.optInt("next"),q,since);return;}
    JSONObject f=refs.get(i-2);String name=f.optString("name");
    w.menu(name,new String[]{"预览或另存","保存到手机","打开来源会话"},j->{
     if(j==2){w.open(obj("id",f.optString("id"),"title",f.optString("title"),"project",a.projectName));a.timeline.explicitJump=true;w.target=f.optLong("pos");return;}
     a.media.fetch("/media",f,name,j==0);
    });
   });
  });
 }
 String branchDraft="",notes="";
 void annotate(String title,String part,Runnable close){
  if(part.isEmpty()){a.toast("请先选择代码或查找目标行");return;}
  if(part.length()>5000){a.toast("请缩小选区");return;}
  w.input("评注 · "+title,"",s->{notes+="\n"+title+"\n"+part+"\n意见："+s+"\n";
   w.menu("评注已暂存",new String[]{"继续评注","汇总到输入框","放弃本轮评注"},i->{if(i==1){close.run();publish();}if(i==2)notes="";});});
 }
 void publish(){if(notes.isEmpty()){a.toast("暂无评注");return;}w.insert("请逐项核对以下代码评注。"+notes);notes="";}
 void git(){
  w.api("/review",obj("id",a.thread,"op","git"),r->a.files.document("Git · "+r.optString("branch"),"分支\n"+r.optString("refs")+"\n工作树\n"+r.optString("trees")+"\n\n最近提交\n"+r.optString("log"),false,null));
 }
}
