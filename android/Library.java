package lan.codex.mobile;

import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.*;
import org.json.*;
import static lan.codex.mobile.Main.*;

final class Library {
 final Main a;
 final Creators creators=new Creators();
 final Ui ui;
 LinearLayout tabs,pinned;
 TextView fold,newChat;
 int page;boolean canFold;
 HomePager pager;
 final Set<String> searchFolds=new HashSet<>();
 Library(Main owner){a=owner;ui=a.ui;}
 void detach(){a.root.setPadding(0,0,0,0);tabs=pinned=null;fold=null;pager=null;canFold=false;}
 void attach(){
  page=a.ws.folder.isEmpty()&&"tasks".equals(a.ws.get("orderList"))?2:"recent".equals(a.ws.get("orderList"))?1:0;
  LinearLayout controls=a.box(true);a.pad(controls,18,0);a.root.addView(controls,1,new LinearLayout.LayoutParams(-1,-2));a.gap(controls,9);
  EditText e=a.eSearch=a.input("搜索项目或会话");e.setText(a.query);e.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
  e.setOnEditorActionListener((v,i,k)->{a.hide();if(!a.query.trim().isEmpty())a.ws.find(Workspace.obj("query",a.query));return true;});
  boolean wide=a.tablet.landscape()&&a.getResources().getConfiguration().fontScale<=1.2f;
  LinearLayout search=ui.search(e,()->{e.setText("");a.hide();});
  if(!wide){a.add(controls,search,-1,46);a.gap(controls,7);}
  LinearLayout section=a.box(false);TabSwipe strip=new TabSwipe(a);tabs=strip;
  strip.pages(3,()->pager!=null&&pager.animation==null&&a.ws.folder.isEmpty()?page:-1,i->pager.settle(i),null);
  section.addView(tabs);a.fill(section,new Space(a));
  fold=a.button("",0,GREY,a::toggleAll);fold.setTextSize(13);a.add(section,fold,-2,44);
  TextView create=newChat=a.button("新对话",INK,WHITE,()->Composer.projects(a));
  ui.lead(create,"compose",WHITE,20,8);create.setTextSize(15);a.pad(create,wide?18:24,0);a.one(create);
  if(wide){
   LinearLayout line=a.box(false);a.add(line,section,304,46);a.space(line,12);
   line.addView(search,new LinearLayout.LayoutParams(0,a.dp(46),1));a.space(line,16);a.add(line,create,-2,46);
   a.add(controls,line,-1,46);a.gap(controls,11);
  }else a.add(controls,section,-1,46);
  a.line(controls);filters();keyHints();
  pinned=a.box(true);a.pad(pinned,12,0);
  e.addTextChangedListener(new TextWatcher(){
   public void beforeTextChanged(CharSequence s,int p,int b,int c){}
   public void onTextChanged(CharSequence s,int p,int b,int c){}
   public void afterTextChanged(Editable s){searchFolds.clear();a.query=s.toString();for(ScrollView list:pager.lists)list.scrollTo(0,0);render();}
  });
  // Only the new chat button intercepts touches above the list.
  FrameLayout viewport=new FrameLayout(a);
  int index=a.root.indexOfChild(a.scroll);
  ViewGroup.LayoutParams slot=a.scroll.getLayoutParams();
  a.root.removeView(a.scroll);
  a.root.addView(viewport,index,slot);
  pager=new HomePager(this);viewport.addView(pager,new FrameLayout.LayoutParams(-1,-1));
  if(!wide){
   create.setElevation(a.dp(2));
   FrameLayout.LayoutParams button=new FrameLayout.LayoutParams(-2,a.dp(48),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
   button.bottomMargin=a.dp(11);
   a.one(create);viewport.addView(create,button);
   viewport.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
    if(a.eSearch!=e)return;
    boolean compact=a.root.getHeight()<a.dp(465);
    create.setVisibility(!ProjectAccess.canCreate(a)||compact&&e.hasFocus()?View.GONE:View.VISIBLE);
    section.setVisibility(compact&&e.hasFocus()?View.GONE:View.VISIBLE);
   });
  }
  ui.intro(a.scroll,0,5);
 }
 void keyHints(){
  if(a.eSearch!=null&&a.tablet.landscape())a.eSearch.setHint(a.tablet.active?"搜索项目或会话    Ctrl + F":"搜索项目或会话");
 }
 // Keep wide home screens readable. Chat uses the same root with independent side panes.
 void center(int width){
  int pad=Math.max(0,(width-a.dp(a.tablet.landscape()?920:780))/2);
  if(a.root.getPaddingLeft()!=pad)a.root.setPadding(pad,0,pad,0);
 }
 String collection(){
  switch(a.ws.folder){
   case "unread":return "未读";case "archive":return "已归档";
   default:return "";
  }
 }
 void loading(){
  fold.setVisibility(View.GONE);
  a.gap(a.body,48);a.add(a.body,ui.center("正在读取电脑上的会话",14,GREY),-1,46);
 }
 void filters(){
  tabs.removeAllViews();
  for(int n=0;n<3;n++){
   int target=n;boolean on=n==page&&a.ws.folder.isEmpty();
   LinearLayout tab=a.box(true);tab.setGravity(Gravity.CENTER_HORIZONTAL);tab.setClipChildren(false);
   TextView title=a.txt(n==2?"任务":n==1?"最近":"全部",16,on?INK:GREY,on);
   title.setGravity(Gravity.CENTER);a.add(tab,title,64,43);
   View marker=new View(a);a.add(tab,marker,26,3);
   tab.setFocusable(true);a.ui.paintUnderline(tab,title,marker,on);tab.setBackground(ui.touch(0,12));
   Ui.click(tab,v->{
    a.hide();
    if(pager.dragging)return;
    if(!a.ws.folder.isEmpty()){
     a.ws.folder="";pager.select(target);a.scroll.scrollTo(0,0);render();a.etag="";a.refresh();
    }else if(on&&pager.animation==null)a.scroll.smoothScrollTo(0,0);
    else pager.settle(target);
   });
   a.add(tabs,tab,64,46);
  }
  if(!a.ws.folder.isEmpty())tabs.addView(a.txt(collection(),13,a.BLUE,true));
 }
 void indicate(float position){
  if(tabs==null||tabs.getChildCount()<3)return;
  boolean normal=a.ws.folder.isEmpty();
  if(normal)for(int i=0;i<3;i++){
   LinearLayout tab=(LinearLayout)tabs.getChildAt(i);
   ((TextView)tab.getChildAt(0)).setTextColor(ui.mix(INK,GREY,Math.min(1,Math.abs(position-i))));
   if(tab.isSelected())tab.getChildAt(1).setTranslationX((position-i)*a.dp(64));
  }
  fold.setVisibility(canFold&&position<1?View.VISIBLE:View.GONE);
  fold.setAlpha(Math.max(0,1-position));fold.setEnabled(position==0);
 }
 void updateFoldButton(){
  foldLabel(a,fold,!hasOpenProject(pager.bodies[0]));
 }
 static void foldLabel(Main a,TextView button,boolean closed){
  button.setText(closed?"全部展开":"全部折叠");
  a.ui.lead(button,closed?"expand":"collapse",GREY,15,4);
 }
 // Do not descend into a project's older conversations.
 static boolean hasOpenProject(LinearLayout rows){
  for(int i=0;i<rows.getChildCount();i++){
   View child=rows.getChildAt(i);
   if(!(child instanceof ProjectFold))continue;
   ProjectFold group=(ProjectFold)child;
   if(group.open&&(group.sectionChanged==null||hasOpenProject(group)))return true;
  }
  return false;
 }
 static void animateProjects(LinearLayout rows,boolean expand){
  for(int i=0;i<rows.getChildCount();i++){
   View child=rows.getChildAt(i);
   if(!(child instanceof ProjectFold))continue;
   ProjectFold group=(ProjectFold)child;
   if(group.sectionChanged!=null){
    if(expand&&!group.open)group.toggle(true);
    if(group.open)animateProjects(group,expand);
   }else if(group.open!=expand)group.showRows(expand,true);
  }
 }
 void render(){
  if(tabs==null)return;
  if(newChat!=null)newChat.setVisibility(ProjectAccess.canCreate(a)&&!(a.root.getHeight()<a.dp(465)&&a.eSearch.hasFocus())?View.VISIBLE:View.GONE);
  renderPage(pager.bodies[0],false);
  renderPage(pager.bodies[1],true);
  if(a.ws.folder.isEmpty())a.board.render(pager.bodies[2],a.query,false);
  indicate(pager.position);
 }
 void renderPage(LinearLayout body,boolean recent){
  body.removeAllViews();a.pad(body,12,0);
  boolean filtered=!a.query.trim().isEmpty();
  String prefix=collection();
  creators.filter(a,body,this::render);
  if(filtered)a.add(body,a.button("在消息正文中搜索",0,a.BLUE,()->a.ws.search("")),-1,46);

  Map<String,List<JSONObject>> map=new LinkedHashMap<>();
  String query=a.query.trim().toLowerCase(Locale.ROOT);
  List<JSONObject> flat=new ArrayList<>();
  for(int i=0;i<a.list.length();i++){
   JSONObject o=a.list.optJSONObject(i);
   if(!creators.matches(o)||!a.ws.show(o)||!(o.optString("title")+" "+o.optString("project")+" "+o.optString("creator")).toLowerCase(Locale.ROOT).contains(query))continue;
   if(recent)flat.add(o);else map.computeIfAbsent(a.key(o),k->new ArrayList<>()).add(o);
  }
  if(!recent){
  int left=pinned.getChildCount()>1?pinned.getChildAt(1).getScrollX():0;
  pinned.removeAllViews();
  if(!recent&&!filtered&&prefix.isEmpty()){
   extras(a,pinned,map,creators);
   if(pinned.getChildCount()>1){
    View strip=pinned.getChildAt(1);strip.post(()->strip.scrollTo(left,0));a.line(pinned);
   }
  }
  canFold=!filtered&&!map.isEmpty();
  }
  if(recent){
   flat.sort(RECENT_ORDER);
   for(JSONObject o:flat)addThread(body,o,true);
  }else{
   List<List<JSONObject>> groups=new ArrayList<>(map.values());
   for(List<JSONObject> g:groups)g.sort(threadOrder(a));
   order(groups);
   sections(a,body,groups,!filtered&&prefix.isEmpty(),this::updateFoldButton,
     (parent,g)->group(parent,g,filtered));
   updateFoldButton();
  }
  if(!filtered&&!recent&&prefix.isEmpty()&&(!a.restricted||a.list.length()>0))a.add(body,a.button("已归档",0,a.GREY,()->a.ws.filter("archive")),-1,46);
  if(flat.isEmpty()&&map.isEmpty()){
   a.gap(body,60);
   a.add(body,ui.glyph(query.isEmpty()?"chat":"search",ui.hint,32),-1,48);
   String label=!query.isEmpty()?"没有匹配的会话":a.restricted&&a.list.length()==0&&(a.projectRows==null||a.projectRows.length()==0)?"暂无授权项目，请联系管理员":"暂无会话";
   a.add(body,ui.center(label,16,GREY),-1,42);
   if(!filtered&&!prefix.isEmpty())a.add(body,a.button("查看全部会话",0,a.BLUE,()->{a.ws.folder="";filters();render();}),-1,46);
  }
  a.gap(body,76); // Scroll the last row fully above the floating button.
 }
 static final Comparator<JSONObject> RECENT_ORDER=TaskFeed.RECENT_ORDER;
 // Project ordering and activity use the original head. Unread spans the entire group.
 static List<JSONObject> projectThreads(List<JSONObject> group){
  List<JSONObject> rows=new ArrayList<>(group);
  rows.sort(RECENT_ORDER);
  return rows;
 }
 static Comparator<JSONObject> threadOrder(Main a){
  return Comparator.comparingInt((JSONObject o)->o.optBoolean("pin")?o.optInt("threadPinOrder",-1):Integer.MAX_VALUE)
   .thenComparingInt(o->a.priority(a.state(o)));
 }
 static void extras(Main a,LinearLayout parent,Map<String,List<JSONObject>> map,Creators creators){
  ArrayList<JSONObject> pins=new ArrayList<>();
  for(List<JSONObject> group:map.values())for(JSONObject row:group)
   if(row.has("id")&&row.optBoolean("pin"))pins.add(row);
  for(int i=0;a.projectRows!=null&&i<a.projectRows.length();i++){
   JSONObject p=a.projectRows.optJSONObject(i);String id=a.key(p);
   if(!creators.matches(p)&&!map.containsKey(id))continue;
   if(p.has("pinOrder"))pins.add(p);
   if(!map.containsKey(id))map.put(id,new ArrayList<>(Collections.singletonList(p)));
  }
  if(pins.isEmpty())return;
  pins.sort(Comparator.comparingInt(p->p.has("id")?p.optInt("threadPinOrder",-1):p.optInt("pinOrder")));
  section(a,parent,"置顶");
  HorizontalScrollView strip=new HorizontalScrollView(a);strip.setHorizontalScrollBarEnabled(false);
  LinearLayout rail=a.box(false);strip.addView(rail);a.space(rail,6);
  for(JSONObject p:pins){
   boolean chat=p.has("id");
   String id=a.key(p),name=p.optString(chat?"title":"project");
   TextView chip=a.button(name,LIGHT,INK,()->{
    if(chat)a.ws.open(p);else pinnedProject(a,p,map.get(id));
   });
   if(chat){
    if(DraftFiles.marked(a,p.optString("id"))){name="草稿 · "+name;chip.setText(name);}
    a.ui.lead(chip,"chat",INK,17,7);
    chip.setContentDescription("置顶会话 "+name);
    chip.setOnLongClickListener(v->{a.ui.from(v,()->a.ws.longPress(p));return true;});
   }else chip.setCompoundDrawablesRelativeWithIntrinsicBounds(a.ui.projectIcon(id.hashCode(),17),null,null,null);
   chip.setCompoundDrawablePadding(a.dp(7));chip.setTextSize(14);a.one(chip);chip.setMaxWidth(a.dp(172));a.pad(chip,14,0);
   a.add(rail,chip,-2,42);a.space(rail,8);
  }
  a.add(parent,strip,-1,48);a.gap(parent,6);
 }
 static void pinnedProject(Main a,JSONObject project,List<JSONObject> items){
  String name=project.optString("project"),id=a.key(project);
  Panel sheet=new Panel(a,name);sheet.verticalOnly=true;
  TextView title=(TextView)sheet.header.getChildAt(1);a.one(title);
  title.setCompoundDrawablesRelativeWithIntrinsicBounds(a.ui.projectIcon(id.hashCode(),21),null,null,null);
  title.setCompoundDrawablePadding(a.dp(9));
  TextView create=a.button("新对话",LIGHT,INK,()->{
   sheet.dismiss();if(a.ws.drawer!=null)a.ws.drawer.dismiss();Composer.destination(a,id,name);
  });
  if(project.optBoolean("viewOnly")){create.setText("项目文件");Ui.click(create,v->{sheet.dismiss();new FileBrowser(a,"project:"+id);});}
  create.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);a.pad(create,14,0);a.ui.lead(create,"plus",INK,19,9);create.setTextSize(15);a.add(sheet.box,create,-1,46);a.gap(sheet.box,10);
  LinearLayout list=a.box(true);
  for(JSONObject item:projectThreads(items)){
   if(!item.has("id"))continue;
   LinearLayout line=a.box(false);a.pad(line,12,0);line.setBackground(a.ui.touch(0,14));
   TextView label=a.txt(item.optString("title").replaceAll("\\s+"," ").trim(),15,INK,false);
   markers(a,line,item,true);
   a.one(label);a.fill(line,label);a.space(line,10);
   String status=a.state(item);
   if(!status.equals("idle"))line.addView(a.badge(status));else line.addView(a.txt(a.time(item),12,GREY,false));
   Ui.click(line,v->{sheet.dismiss();a.ws.open(item);});a.add(list,line,-1,52);
  }
  if(list.getChildCount()==0)a.add(list,a.ui.center("还没有对话",14,GREY),-1,70);
  ScrollView sc=new ScrollView(a);sc.addView(list);a.add(sheet.box,sc,-1,-2);
  ActionSheet.present(a,sheet,sheet.box,sheet.top,.68f,false,true);
 }
 static void order(List<List<JSONObject>> groups){
  groups.sort(Comparator.comparingInt((List<JSONObject> g)->g.get(0).optInt("sectionOrder",10000))
    .thenComparingInt(g->g.get(0).optInt("order",999)));
 }
 static void section(Main a,LinearLayout parent,String name){
  TextView h=a.txt(name,13,GREY,true);h.setGravity(Gravity.CENTER_VERTICAL);a.pad(h,10,0);
  if(name.equals("置顶"))a.ui.lead(h,"pin",GREY,14,5);
  a.add(parent,h,-1,38);
 }
 static void sections(Main a,LinearLayout rows,List<List<JSONObject>> ordered,boolean collapsible,
                      Runnable changed,java.util.function.BiConsumer<LinearLayout,List<JSONObject>> project){
  Map<String,List<List<JSONObject>>> sections=new LinkedHashMap<>();
  for(List<JSONObject> g:ordered){
   // Keep the group for the pin popover and search, without a second row.
   if(collapsible&&g.get(0).optBoolean("pinOnly"))continue;
   sections.computeIfAbsent(g.get(0).optString("section"),k->new ArrayList<>()).add(g);
  }
  sections.forEach((name,groups)->{
   if(name.isEmpty()||!collapsible){
    if(!name.isEmpty())section(a,rows,name);
    for(List<JSONObject> g:groups)project.accept(rows,g);
    return;
   }
   String pref="collapsedSection:"+name;
   LinearLayout bar=a.box(false);bar.setGravity(Gravity.CENTER_VERTICAL);a.pad(bar,10,0);
   bar.setBackground(a.ui.touch(0,12));bar.setFocusable(true);
   TextView title=a.txt(name,13,GREY,true);a.one(title);a.fill(bar,title);
   ImageView arrow=a.ui.glyph("right",GREY,15);a.add(bar,arrow,24,32);
   ProjectFold content=new ProjectFold(a,null,arrow,bar,null,name+"分区",box->{
    for(List<JSONObject> g:groups)project.accept(box,g);
   });
   content.sectionChanged=open->a.prefs.edit().putBoolean(pref,!open).apply();
   Ui.click(bar,v->{
    content.toggle(!content.open);changed.run();
   });
   a.add(rows,bar,-1,44);a.add(rows,content,-1,-2);
   content.showRows(!a.prefs.getBoolean(pref,false),false);
  });
 }
 // The disclosure and the add action have disjoint touch targets.
 static void projectRow(Main a,LinearLayout parent,List<JSONObject> items,boolean compact,
                           Set<String> folds,Runnable changed,java.util.function.Consumer<LinearLayout> populate){
  JSONObject head=items.get(0);
  String id=a.key(head),name=head.optString("project");
  boolean closed=folds.contains(id);
  int count=head.has("id")?items.size():0;
  LinearLayout group=a.box(false),toggle=a.box(false);
  a.fill(group,toggle);toggle.setMinimumHeight(a.dp(48));toggle.setBackground(a.ui.touch(0,13));
  ImageView arrow=a.ui.glyph("right",GREY,15);a.add(toggle,arrow,24,32);
  FrameLayout icon=new FrameLayout(a);
  icon.addView(a.ui.folder(id,compact?18:21),-1,-1);
  a.add(toggle,icon,24,32);a.space(toggle,8);
  TextView title=a.ui.heading(name,compact?15:17);a.one(title);a.fill(toggle,title);
  FrameLayout badge=null;
  String state=count>0?a.state(head):"idle";
  String description=name+"，"+count+" 个对话";
  boolean unread=count>0&&items.stream().anyMatch(TaskScope::unread);
  if(unread||a.priority(state)<3){
   badge=new FrameLayout(a);icon.addView(badge,-1,-1);
  }
  if(unread){
   View dot=new View(a);
   android.graphics.drawable.GradientDrawable circle=a.bg(a.BLUE,10);
   circle.setStroke(a.dp(1),WHITE);dot.setBackground(circle);
   FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(a.dp(10),a.dp(10),Gravity.TOP|Gravity.END);
   pos.topMargin=a.dp(2);badge.addView(dot,pos);
   description+="，有未读会话";
  }
  if(a.priority(state)<3){
   boolean running="running".equals(state);
   TextView mark=a.txt(running?"":"approval".equals(state)?"!":"?",10,WHITE,true);
   mark.setGravity(Gravity.CENTER);mark.setIncludeFontPadding(false);
   mark.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,10);
   android.graphics.drawable.GradientDrawable circle=a.bg(a.color(state),10);
   circle.setStroke(a.dp(1),WHITE);mark.setBackground(circle);
   int size=a.dp(running?10:14);
   FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(size,size,Gravity.BOTTOM|Gravity.END);
   pos.bottomMargin=a.dp(2);badge.addView(mark,pos);
   if(running){
    android.animation.ObjectAnimator pulse=android.animation.ObjectAnimator.ofFloat(mark,"alpha",1f,.55f);
    pulse.setDuration(1050);pulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
    pulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
    mark.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
     public void onViewAttachedToWindow(View v){pulse.start();}
     public void onViewDetachedFromWindow(View v){pulse.cancel();}
    });
   }
   description+="，"+a.caption(state);
  }
  if(count>0){
   a.space(toggle,6);
   TextView total=a.txt(String.valueOf(count),12,GREY,false);
   total.setAlpha(.9f);toggle.addView(total);
  }
  a.space(toggle,8);
  ProjectFold content=new ProjectFold(a,id,arrow,toggle,badge,description,box->{
   if(count>0){populate.accept(box);return;}
   TextView empty=a.txt("暂无对话",13,GREY,false);empty.setGravity(Gravity.CENTER_VERTICAL);
   a.pad(empty,compact?34:42,0);a.add(box,empty,-1,36);
  });
  Ui.click(toggle,v->{
   boolean expand=folds.remove(id);
   if(!expand)folds.add(id);
   if(folds==a.folded)a.saveFold();
   content.showRows(expand,true);changed.run();
  });
  if(!id.isEmpty()&&!id.equals("none")){
   if(head.optBoolean("admin"))a.add(group,a.ui.action("more","管理 "+name+" 的共享权限",18,GREY,
    ()->a.ws.menu(name,new String[]{head.optBoolean("shared")?"管理共享权限":"设为共享项目","按设备管理权限"},k->ProjectAccess.open(a,k==0?id:":devices"))),44,48);
   if(head.optBoolean("viewOnly")){
    a.add(group,a.ui.action("folder","只读查看 "+name+" 的项目文件",20,GREY,()->new FileBrowser(a,"project:"+id)),46,48);
   }else{
   ImageView add=a.ui.action("plus","在 "+name+" 新建对话",20,INK,()->{
    if(a.sending)return;
    if(a.ws.drawer!=null)a.ws.drawer.dismiss();
    if(a.screen.equals("list"))a.returnY=a.scroll.getScrollY();
    Composer.destination(a,id,name);
   });
   a.add(group,add,46,48);
   }
  }
  a.add(parent,group,-1,-2);
  a.add(parent,content,-1,-2);content.showRows(!closed,false);
 }
 void group(LinearLayout body,List<JSONObject> g,boolean filtered){
  String id=a.key(g.get(0));
  projectRow(a,body,g,false,filtered?searchFolds:a.folded,this::updateFoldButton,
    box->threads(box,a.ws.folder.isEmpty()?projectThreads(g):g,filtered,id));
 }
 void threads(LinearLayout box,List<JSONObject> g,boolean filtered,String id){
  int active=0;for(JSONObject o:g)if(o.optBoolean("pin")||a.priority(a.state(o))<3)active++;
  int limit=filtered?g.size():Math.min(g.size(),Math.max(4,active));
  for(int i=0;i<limit;i++)addThread(box,g.get(i),false);
  if(g.size()>limit){
   String label="再显示 "+(g.size()-limit)+" 条";
   LinearLayout more=a.box(false);more.setPadding(a.dp(42),0,a.dp(12),0);
   more.setBackground(ui.touch(0,12));
   TextView text=a.txt("",14,GREY,true);more.addView(text);a.space(more,5);
   ImageView arrow=ui.glyph("down",GREY,14);a.add(more,arrow,18,24);
   ProjectFold older=new ProjectFold(a,id,arrow,more,null,null,rows->{
    for(int i=limit;i<g.size();i++)addThread(rows,g.get(i),false);
   });
   a.add(box,older,-1,-2);a.add(box,more,-2,42);
   boolean full=a.expanded.contains(id);
   text.setText(full?"收起较早会话":label);older.showRows(full,false);
   Ui.click(more,v->{
    boolean expand=!a.expanded.remove(id);
    if(expand)a.expanded.add(id);
    text.setText(expand?"收起较早会话":label);
    older.showRows(expand,true);
   });
  }
  a.gap(box,10);
 }
 void addThread(LinearLayout box,JSONObject o,boolean withProject){
  LinearLayout row=a.box(false);row.setBackground(ui.touch(0,14));row.setPadding(a.dp(8),a.dp(5),a.dp(8),a.dp(5));
  if(withProject)a.add(row,ui.folder(a.key(o),21),24,40);
  else a.add(row,ui.glyph(TaskScope.unread(o)?"dot":"",a.BLUE,9),24,24);
  a.space(row,10);
  LinearLayout col=a.box(true);a.fill(row,col);
  LinearLayout heading=a.box(false);a.add(col,heading,-1,-2);
  markers(a,heading,o,withProject);
  TextView t=a.txt(o.optString("title"),15,INK,TaskScope.unread(o));a.one(t);a.fill(heading,t);
  if(o.has("creator")){TextView source=a.txt(Creators.caption(o),12,GREY,false);a.one(source);col.addView(source);}
  if(!o.optString("legacyFolder").isEmpty())col.addView(a.txt("仅 LAN 隐藏",12,GREY,false));
  if(withProject){a.gap(col,4);TextView p=a.txt(o.optString("project"),13,GREY,false);a.one(p);col.addView(p);}
  a.space(row,10);String s=a.state(o);
  if(!s.equals("idle"))row.addView(a.badge(s));else row.addView(a.txt(a.time(o),12,GREY,false));
  row.setMinimumHeight(a.dp(withProject?66:46));
  a.tablet.row(row,o);
  if(!o.optBoolean("viewOnly"))row.setOnLongClickListener(v->{a.ui.from(v,()->a.ws.longPress(o));return true;});
  Ui.click(row,v->{a.returnY=a.scroll.getScrollY();a.projectName=o.optString("project");a.chat(o);});a.add(box,row,-1,-2);
 }
 static void draftMarker(Main a,LinearLayout row,JSONObject o){
  if(DraftFiles.marked(a,o.optString("id"))){row.addView(a.txt("草稿",12,a.AMBER,true));a.space(row,5);}
 }
 static void markers(Main a,LinearLayout row,JSONObject o,boolean unread){
  draftMarker(a,row,o);
  if(unread&&TaskScope.unread(o)){a.add(row,a.ui.glyph("dot",a.BLUE,9),10,20);a.space(row,5);}
  if(o.optBoolean("pin")){
   a.add(row,a.ui.glyph("pin",GREY,15),16,21);a.space(row,4);
  }
 }
}
