package lan.codex.mobile;
import android.view.*;
import android.widget.*;
import android.text.*;
import org.json.*;
import java.util.*;

final class SideList extends TabSwipe {
 final Main a;
 final Creators creators=new Creators();
 final LinearLayout rows;
 final EditText search;
 final TextView fold,heading;
 final View newChat;
 final List<String> sections=Arrays.asList("","recent","tasks");
 String view="";
 boolean syncing;
 boolean archived(){return view.equals("archive");}
 boolean filtered(){return !view.isEmpty();}
 final Map<String,Integer> searchPositions=new HashMap<>();
 Map<String,Integer> positions(){return search.length()==0?a.sidePositions:searchPositions;}
 void remember(){
  if(sc.getHeight()>0)positions().put(viewKey+view,sc.getScrollY());
 }
 @Override protected void onDetachedFromWindow(){
  remember();
  super.onDetachedFromWindow();
 }
 final String viewKey;
 final TextView all,recent,tasks;
 View indicator;
 void positionIndicator(boolean animate){
  TextView target=all.isSelected()?all:recent.isSelected()?recent:tasks.isSelected()?tasks:null;
  indicator.animate().cancel();
  indicator.setVisibility(target==null?INVISIBLE:VISIBLE);
  if(target==null||target.getWidth()==0)return;
  if(indicator.getLayoutParams().width!=target.getWidth()){
   indicator.getLayoutParams().width=target.getWidth();indicator.requestLayout();
  }
  if(animate)indicator.animate().translationX(target.getLeft()).setDuration(Ui.MOTION_MS).setInterpolator(Ui.EASE);
  else indicator.setTranslationX(target.getLeft());
 }
 TextView tab(String label,String kind){
  TextView tab=a.button(label,0,a.GREY,()->filter(kind));
  tab.setTextSize(15);a.one(tab);tab.setFocusable(true);
  return tab;
 }
 void paintTabs(){
  if(indicator==null){
   a.ui.paintSegment(all,view.isEmpty());a.ui.paintSegment(recent,view.equals("recent"));a.ui.paintSegment(tasks,view.equals("tasks"));
  }else{
   all.setSelected(view.isEmpty());recent.setSelected(view.equals("recent"));tasks.setSelected(view.equals("tasks"));
   for(TextView t:new TextView[]{all,recent,tasks})t.setTextColor(t.isSelected()?a.INK:a.GREY);
   positionIndicator(true);
  }
  heading.setText(archived()?"已归档":view.equals("unread")?"未读":"会话");
 }
 void filter(String kind){
  if(view.equals(kind)){sc.smoothScrollTo(0,0);return;}
  a.hide();
  boolean fetch=archived()||"archive".equals(kind);
  int from=sections.indexOf(view),to=sections.indexOf(kind);
  remember();
  view=kind;sig="";paintTabs();
  if(to>=0)a.ws.put(viewKey,kind);
  update();
  if(from>=0&&to>=0)a.ui.intro(sc,to>from?44:-44,0);
  restore(kind);
  if(fetch)refreshOnOpen();
 }
 void restore(String kind){
  int y=positions().getOrDefault(viewKey+kind,0);
  String query=search.getText().toString();
  // Wait for the new list height before restoring a position from a longer tab.
  sc.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
   public boolean onPreDraw(){
    sc.getViewTreeObserver().removeOnPreDrawListener(this);
    if(view.equals(kind)&&query.contentEquals(search.getText()))sc.scrollTo(0,y);
    return true;
   }
  });
 }
 void chooseFilter(){
  a.ws.menu("会话视图",new String[]{"未读","已归档"},
   i->filter(new String[]{"unread","archive"}[i]));
 }
 final Set<String> projects=new HashSet<>();
 final ScrollView sc;
 String sig="",located="";
 // A tap in another pane only moves the highlight. Rebuilding the whole list
 // here would detach the row under a pending long press and remeasure it all.
 final Map<String,Runnable> highlights=new HashMap<>();
 String selected="";
 void selection(){
  String next=a.deck.selected();if(next.equals(selected))return;
  Runnable old=highlights.get(selected),current=highlights.get(next);
  selected=next;
  if(old!=null)old.run();
  if(current!=null)current.run();
 }
 final Set<String> searchFolds=new HashSet<>();
 SideList(Main owner){
  super(owner);a=owner;setOrientation(VERTICAL);setBackgroundColor(a.ui.soft);a.pad(this,12,10);
  LinearLayout bar=a.box(false);a.pad(bar,6,0);
  if(a.tablet.landscape()){
   setPadding(getPaddingLeft(),0,getPaddingRight(),getPaddingBottom());
   setClickable(true);
   a.add(bar,a.ui.action("sidebar","收起侧栏",20,a.INK,a.deck::toggleSide),44,44);
  }
  heading=a.ui.heading("会话",a.tablet.split()?19:22);a.one(heading);a.fill(bar,heading);
  if(a.tablet.split()){
   a.ui.trail(heading,"down",a.GREY,16);heading.setMinimumHeight(a.dp(44));heading.setGravity(Gravity.CENTER_VERTICAL);
   heading.setTooltipText("会话视图");Ui.click(heading,v->a.ui.from(v,this::chooseFilter));
  }
  fold=a.button("",0,a.GREY,this::toggleAll);fold.setTextSize(13);a.pad(fold,9,0);
  fold.setVisibility(GONE);a.add(bar,fold,-2,44);a.space(bar,4);
  a.add(bar,newChat=a.ui.action("compose","新对话",22,a.INK,()->{close();Composer.projects(a);}),44,44);
  a.add(this,bar,-1,a.tablet.landscape()?48:50);a.gap(this,6);
  boolean split=a.tablet.split();
  viewKey=split?"tablet.sideView":"phone.sideView";
  String saved=a.ws.get(viewKey);
  if(sections.contains(saved))view=saved;
  LinearLayout tabs=a.box(false);a.pad(tabs,3,3);
  all=tab("全部","");recent=tab("最近","recent");tasks=tab("任务","tasks");
  for(TextView t:new TextView[]{all,recent,tasks})tabs.addView(t,new LayoutParams(0,a.dp(40),1));
  View strip=tabs;
  if(!split){
   // The sliding indicator owns the fill. A button ripple draws a second, wider radius.
   for(TextView t:new TextView[]{all,recent,tasks})t.setBackground(null);
   FrameLayout layer=new FrameLayout(a);
   indicator=new View(a);indicator.setBackground(a.bg(a.ui.panel,11));
   layer.addView(indicator,new FrameLayout.LayoutParams(0,a.dp(40),Gravity.CENTER_VERTICAL));
   layer.addView(tabs,-1,-1);
   tabs.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->positionIndicator(false));
   strip=layer;
  }
  strip.setBackground(a.bg(a.ui.mix(a.ui.soft,a.INK,.055f),14));
  a.add(this,strip,-1,46);a.gap(this,9);paintTabs();
  search=a.input("搜索项目或会话");LinearLayout find=a.ui.search(search,()->search.setText(""));
  find.setBackground(a.bg(a.ui.panel,16));a.add(this,find,-1,45);a.gap(this,10);
  sc=new ScrollView(a);sc.setVerticalScrollBarEnabled(false);rows=a.box(true);sc.addView(rows);
  // Drawer owns horizontal gestures on phones, including over the tab strip.
  if(!split)a.fill(this,sc);else deck(sc,i->{
   SideList other=new SideList(a);
   other.view=sections.get(i);
   if(search.length()>0)other.search.setText(search.getText());else other.update();
   ((ViewGroup)other.sc.getParent()).removeView(other.sc);
   other.sc.post(()->other.sc.scrollTo(0,positions().getOrDefault(viewKey+other.view,0)));
   return other.sc;
  });
  a.gap(this,10);
  LinearLayout footer=a.box(false);footer.setGravity(Gravity.CENTER_VERTICAL);footer.setBackground(a.bg(a.ui.panel,18));
  a.add(this,footer,-1,54);
  LinearLayout home=a.box(false);a.pad(home,14,0);
  home.setBackground(a.ui.touch(0,18));
  Ui.click(home,v->{
   if(a.tablet.split()){a.ui.from(v,a.ws::libraryOptions);return;}
   close();a.save();a.ws.folder="";a.query="";a.returnY=0;a.home();
  });
  a.add(home,a.ui.glyph("queue",a.INK,20),22,24);a.space(home,12);
  TextView label=a.txt(a.tablet.split()?"更多":"全部会话",15,a.INK,true);a.one(label);a.fill(home,label);
  footer.addView(home,new LinearLayout.LayoutParams(0,-1,1));
  View divider=new View(a);divider.setBackgroundColor(a.ui.line);a.add(footer,divider,1,22);
  a.add(footer,new QuotaBadge(a),-2,-1);
  if(split){
   pages(sections.size(),()->sections.indexOf(view),i->{filter(sections.get(i));sc.animate().cancel();sc.setAlpha(1);sc.setTranslationX(0);},sc);
  }
  search.addTextChangedListener(new TextWatcher(){
   public void beforeTextChanged(CharSequence s,int a,int b,int c){if(s.length()==0)remember();}
   public void onTextChanged(CharSequence s,int a,int b,int c){}
   public void afterTextChanged(Editable s){
    searchPositions.clear();searchFolds.clear();sig="";update();
    if(s.length()==0)restore(view);else sc.scrollTo(0,0);
   }
  });
  if(a.sidePositions.containsKey(viewKey+view)){
   located=a.thread;
   restore(view);
  }
 }
 Set<String> folds(){return search.length()==0?a.folded:searchFolds;}
 void updateFoldButton(){
  fold.setVisibility(filtered()||projects.isEmpty()?GONE:VISIBLE);
  Library.foldLabel(a,fold,!Library.hasOpenProject(rows));
 }
 void toggleAll(){
  Set<String> state=folds();
  boolean expand=!Library.hasOpenProject(rows);
  if(expand)state.removeAll(projects);else state.addAll(projects);
  if(state==a.folded)a.saveFold();
  Library.animateProjects(rows,expand);updateFoldButton();
 }
 void refreshOnOpen(){
  if(a.projectAdmin&&!a.hasSnapshot&&a.list.length()==0){
   JSONArray cache=a.ws.array("cache:");
   if(cache.length()>0){
    for(int i=0;i<cache.length();i++){
     JSONObject row=cache.optJSONObject(i);
     if(row!=null)try{row.put("activity","unknown");}catch(JSONException ignored){}
    }
    a.list=cache;
   }
  }
  update();
  if(a.link==null||a.ws.locked||syncing)return;
  boolean archive=archived();syncing=true;String tag=a.sideTag;
  int rev=a.version;Link link=a.link;
  a.io.execute(()->{
   try{
    JSONObject result=link.post("/list",new JSONObject().put("taskPreview",true).put("archived",archive).put("etag",tag));JSONArray list=result.optJSONArray("threads");
    a.h.post(()->{
     syncing=false;
     if(a.isDestroyed()||a.ws.locked||a.link!=link)return;
     if(rev!=a.version||archive!=archived()){
      if(a.sidebar==this&&isAttachedToWindow())refreshOnOpen();
      return;
     }
     if(result.optBoolean("same")){a.lastList=android.os.SystemClock.elapsedRealtime();return;}
     if(list==null)return;a.accessState(result);a.sideTag=result.optString("etag");a.projectRows=result.optJSONArray("sidebar");a.list=list;
     if(a.tablet.split()&&a.thread.startsWith("new:")&&a.composer!=null){
      boolean writable=!a.restricted;
      for(int j=0;a.projectRows!=null&&j<a.projectRows.length();j++){
       JSONObject row=a.projectRows.optJSONObject(j);
       if(a.thread.equals("new:"+a.key(row))&&!row.optBoolean("viewOnly"))writable=true;
      }
      a.mobile.readonly=!writable;a.composer.state();
      a.showProject();a.status.setText(writable?"":ProjectAccess.canCreate(a)?"请选择可协作的项目":"暂无可协作项目");
      Welcome.refreshAccess(a);
     }
     a.hasSnapshot=true;a.lastList=android.os.SystemClock.elapsedRealtime();
     if(isAttachedToWindow())update();
    });
   }catch(Exception ignored){
    a.h.post(()->{syncing=false;if(rev==a.version&&isAttachedToWindow()&&!a.ws.locked)a.toast("会话列表暂时无法刷新");});
   }
  });
 }
 void close(){if(a.ws.drawer!=null&&a.ws.drawer.isShowing())a.ws.drawer.dismiss();}
 private final Runnable resumeRows=()->{if(isAttachedToWindow())update();};
 void update(){
  // A poll can replace the touched view before Android fires its long click.
  // Keep the original target through the hold, then apply the newest snapshot.
  removeCallbacks(resumeRows);
  if(a.deck.drag.pending!=null){
   postDelayed(resumeRows,ViewConfiguration.getLongPressTimeout());return;
  }
  if(a.deck.drag.row!=null)return;
  newChat.setVisibility(ProjectAccess.canCreate(a)?VISIBLE:GONE);
  String next=System.identityHashCode(a.list)+":"+a.thread+":"+a.hasSnapshot+":"+DraftFiles.marked(a,a.thread);
  if(next.equals(sig)){selection();return;}
  sig=next;selected=a.deck.selected();highlights.clear();rows.removeAllViews();
  if(a.deck.active()&&a.deck.wide())for(int i=0;i<a.list.length();i++){
   JSONObject row=a.list.optJSONObject(i);
   if(row!=null)a.deck.bar.update(row.optString("id"),row);
  }
  if(a.restricted&&a.hasSnapshot&&a.list.length()==0&&(a.projectRows==null||a.projectRows.length()==0)&&!archived()){
   projects.clear();updateFoldButton();
   a.add(rows,a.ui.center("暂无授权项目",15,a.INK),-1,52);
   a.add(rows,a.ui.center("请联系管理员",13,a.GREY),-1,38);return;
  }
  if(view.equals("tasks")){projects.clear();updateFoldButton();a.board.render(rows,search.getText().toString(),true);return;}
  if(search.length()>0)a.add(rows,a.button("在消息正文中搜索",0,a.BLUE,()->{SearchPanel panel=new SearchPanel(a,"");panel.query=search.getText().toString();panel.show();}),-1,46);
  Map<String,List<JSONObject>> groups=new LinkedHashMap<>();
  creators.filter(a,rows,()->{sig="";update();});
  List<JSONObject> flat=new ArrayList<>();
  for(int i=0;i<a.list.length();i++){
   JSONObject o=a.list.optJSONObject(i);
   if(archived()?!o.optString("folder").equals("archive"):!o.optString("folder").isEmpty())continue;
   if(view.equals("unread")&&!TaskScope.unread(o))continue;
   if(!creators.matches(o)||!(o.optString("title")+" "+o.optString("project")+" "+o.optString("creator")).toLowerCase().contains(search.getText().toString().toLowerCase().trim()))continue;
   if(filtered()){flat.add(o);continue;}
   groups.computeIfAbsent(a.key(o),k->new ArrayList<>()).add(o);
  }
  if(filtered()){
   projects.clear();updateFoldButton();
   flat.sort(view.equals("recent")?Library.RECENT_ORDER:
     (x,y)->Long.compare(y.optLong("updated"),x.optLong("updated")));
   threads(rows,flat);
   if(flat.isEmpty())a.add(rows,a.ui.center("暂无匹配会话",14,a.GREY),-1,74);
   return;
  }
  if(search.length()==0)Library.extras(a,rows,groups,creators);
  projects.clear();projects.addAll(groups.keySet());
  if(groups.isEmpty())a.add(rows,a.ui.center(search.length()>0?"没有匹配的会话":a.hasSnapshot?"暂无会话":"正在读取会话…",14,a.GREY),-1,86);
  List<List<JSONObject>> ordered=new ArrayList<>(groups.values());Library.order(ordered);
  Library.sections(a,rows,ordered,search.length()==0,this::updateFoldButton,(parent,g)->{
   g.sort(Library.threadOrder(a));
   Library.projectRow(a,parent,g,true,folds(),this::updateFoldButton,box->threads(box,Library.projectThreads(g)));
   if(a.sidebar==this&&search.length()==0&&!a.thread.equals(located)){
    for(JSONObject row:g)if(a.thread.equals(row.optString("id"))){
     ProjectFold group=(ProjectFold)parent.getChildAt(parent.getChildCount()-1);
     View target=group.header;
     for(int i=0;i<group.getChildCount();i++){
      View child=group.getChildAt(i);
      if(child.isSelected()){target=child;break;}
     }
     reveal(target,a.thread);
     break;
    }
   }
  });
  updateFoldButton();
  if(search.length()==0)a.add(rows,a.button("已归档",0,a.GREY,()->filter("archive")),-1,46);
 }
 // Position once on entry. Polling must never pull the list away from the reader.
 void reveal(View target,String thread){
  sc.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
   public boolean onPreDraw(){
    sc.getViewTreeObserver().removeOnPreDrawListener(this);
    if(!target.isAttachedToWindow()||!thread.equals(a.thread)||search.length()!=0)return true;
    located=thread;
    android.graphics.Rect rect=new android.graphics.Rect();
    target.getDrawingRect(rect);rows.offsetDescendantRectToMyCoords(target,rect);
    if(rect.top<sc.getScrollY()||rect.bottom>sc.getScrollY()+sc.getHeight())
     sc.scrollTo(0,Math.max(0,rect.top-sc.getHeight()/3));
    return true;
   }
  });
 }
 void threads(LinearLayout box,List<JSONObject> g){
   boolean recent=view.equals("recent");
   for(JSONObject o:g){
    LinearLayout line=a.box(false);a.pad(line,10,10);
    String id=o.optString("id");boolean open=id.equals(selected);
    line.setBackground(a.ui.touch(open?a.ui.shade(a.BLUE):0,13));line.setSelected(open);
    Library.markers(a,line,o,true);
    TextView title=a.txt(o.optString("title"),15,open?a.BLUE:Main.INK,open);a.one(title);
    if(a.tablet.landscape())highlights.put(id,()->{
     boolean active=id.equals(selected);
     line.setSelected(active);line.setBackground(a.ui.touch(active?a.ui.shade(a.BLUE):0,13));
     title.setTextColor(active?a.BLUE:Main.INK);
     title.setTypeface(active?android.graphics.Typeface.create("sans-serif-medium",0):android.graphics.Typeface.DEFAULT);
    });
    if(recent||o.has("creator")){
     LinearLayout col=a.box(true);a.fill(line,col);col.addView(title);
     if(recent){
      String name=o.optString("project").trim();
      if(name.isEmpty())name="none".equals(o.optString("projectKey","none"))?"常规会话":"未命名项目";
      TextView project=a.txt(name,13,a.GREY,false);a.one(project);
      project.setContentDescription("所属项目："+name);col.addView(project);
     }
     if(o.has("creator")){
      TextView source=a.txt(Creators.caption(o),12,a.GREY,false);a.one(source);col.addView(source);
     }
    }else a.fill(line,title);
    if(a.priority(a.state(o))<3)line.addView(a.badge(a.state(o)));
    Ui.click(line,v->{
     if(a.deck.fromSide(o))return;
     if(!line.isSelected())a.ws.open(o);
     else{
      close();
      if(TaskScope.unread(o)){a.ws.seen="";a.ws.read();}
      if(a.tablet.active)a.tablet.focusEditor();
     }
    });
    a.tablet.row(line,o);
    if(a.tablet.landscape())a.deck.drag.bind(line,o,o.optBoolean("viewOnly")?null:()->a.ui.from(line,()->a.ws.longPress(o)));
    else if(!o.optBoolean("viewOnly"))line.setOnLongClickListener(v->{a.ui.from(v,()->a.ws.longPress(o));return true;});
    a.add(box,line,-1,recent?-2:46);
   }
 }
}
