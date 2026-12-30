package lan.codex.mobile;
import android.view.*;
import android.widget.*;
import android.text.*;
import org.json.*;
import java.util.*;

final class SideList extends TabSwipe {
 final Main a;
 final LinearLayout rows;
 final EditText search;
 final TextView fold,heading;
 final List<String> sections=Arrays.asList("","recent","tasks");
 String view="";
 boolean syncing;
 boolean archived(){return view.equals("archive");}
 boolean filtered(){return !view.isEmpty();}
 final Map<String,Integer> positions=new HashMap<>();
 TextView all,recent,tasks;
 final ImageView taskOptions;
 TextView tab(String label,String kind){
  TextView tab=a.button(label,0,a.GREY,()->filter(kind));
  tab.setTextSize(15);a.one(tab);tab.setFocusable(true);
  return tab;
 }
 void paintTab(TextView tab,boolean selected){
  tab.setSelected(selected);tab.setTextColor(selected?a.INK:a.GREY);
  tab.setBackground(a.ui.touch(selected?a.ui.panel:0,11));
  tab.setElevation(selected?a.dp(1):0);
 }
 void paintTabs(){
  if(all==null)return;
  paintTab(all,view.isEmpty());paintTab(recent,view.equals("recent"));paintTab(tasks,view.equals("tasks"));
  taskOptions.setVisibility(view.equals("tasks")?VISIBLE:GONE);
  heading.setText(archived()?"已归档":view.equals("unread")?"未读":"会话");
 }
 void filter(String kind){
  if(view.equals(kind)){sc.smoothScrollTo(0,0);return;}
  a.hide();
  boolean fetch=archived()||"archive".equals(kind);
  int from=sections.indexOf(view),to=sections.indexOf(kind);
  positions.put(view,sc.getScrollY());
  view=kind;sig="";paintTabs();
  if(kind.isEmpty()||kind.equals("recent")||kind.equals("tasks"))a.ws.put("tablet.sideView",kind);
  update();
  if(all!=null&&from>=0&&to>=0)a.ui.intro(sc,to>from?44:-44,0);
  int y=positions.getOrDefault(kind,0);
  sc.post(()->{if(view.equals(kind))sc.scrollTo(0,y);});
  if(fetch)refreshOnOpen();
 }
 void chooseFilter(){
  a.ws.menu("会话视图",new String[]{"全部项目","最近会话","未读","已归档"},
   i->filter(new String[]{"","recent","unread","archive"}[i]));
 }
 final Set<String> projects=new HashSet<>();
 final ScrollView sc;
 String sig="",located="";
 final Set<String> searchFolds=new HashSet<>();
 SideList(Main owner){
  super(owner);a=owner;setOrientation(VERTICAL);setBackgroundColor(a.ui.soft);a.pad(this,12,10);
  LinearLayout bar=a.box(false);a.pad(bar,6,0);heading=a.ui.heading("会话",a.tablet.split()?19:22);a.one(heading);a.fill(bar,heading);
  if(a.tablet.split()){
   a.ui.trail(heading,"down",a.GREY,16);heading.setMinimumHeight(a.dp(44));heading.setGravity(Gravity.CENTER_VERTICAL);
   heading.setTooltipText("会话视图");heading.setOnClickListener(v->a.ui.from(v,this::chooseFilter));
  }
  fold=a.button("",0,a.GREY,this::toggleAll);fold.setTextSize(13);a.pad(fold,9,0);
  fold.setVisibility(GONE);a.add(bar,fold,-2,44);a.space(bar,4);
  taskOptions=a.ui.action("tools","任务选项",20,a.INK,a.board::options);taskOptions.setVisibility(GONE);a.add(bar,taskOptions,44,44);
  a.add(bar,a.ui.action("compose","新对话",22,a.INK,()->{close();Composer.projects(a);}),44,44);
  a.add(this,bar,-1,50);a.gap(this,6);
  if(a.tablet.split()){
   if(Arrays.asList("recent","tasks").contains(a.ws.get("tablet.sideView")))view=a.ws.get("tablet.sideView");
   LinearLayout tabs=a.box(false);tabs.setBackground(a.bg(a.ui.mix(a.ui.soft,a.INK,.055f),14));a.pad(tabs,3,3);
   all=tab("全部","");recent=tab("最近","recent");tasks=tab("任务","tasks");
   for(TextView t:new TextView[]{all,recent,tasks})tabs.addView(t,new LayoutParams(0,a.dp(40),1));
   a.add(this,tabs,-1,46);a.gap(this,9);paintTabs();
  }
  search=a.input("搜索项目或会话");LinearLayout find=a.ui.search(search,()->search.setText(""));
  find.setBackground(a.bg(a.ui.panel,16));a.add(this,find,-1,45);a.gap(this,10);
  sc=new ScrollView(a);sc.setVerticalScrollBarEnabled(false);rows=a.box(true);sc.addView(rows);
  if(all==null)a.fill(this,sc);else deck(sc,i->{
   SideList other=new SideList(a);
   other.view=sections.get(i);
   if(search.length()>0)other.search.setText(search.getText());else other.update();
   ((ViewGroup)other.sc.getParent()).removeView(other.sc);
   other.sc.post(()->other.sc.scrollTo(0,positions.getOrDefault(other.view,0)));
   return other.sc;
  });
  a.gap(this,10);
  LinearLayout footer=a.box(false);footer.setGravity(Gravity.CENTER_VERTICAL);footer.setBackground(a.bg(a.ui.panel,18));
  a.add(this,footer,-1,54);
  LinearLayout home=a.box(false);a.pad(home,14,0);
  home.setBackground(a.ui.touch(0,18));
  home.setOnClickListener(v->{
   v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
   if(a.tablet.split()){a.ui.from(v,a.ws::libraryOptions);return;}
   close();a.save();a.ws.folder="";a.query="";a.returnY=0;a.home();
  });
  a.add(home,a.ui.glyph("queue",a.INK,20),22,24);a.space(home,12);
  TextView label=a.txt(a.tablet.split()?"更多":"全部会话",15,a.INK,true);a.one(label);a.fill(home,label);
  footer.addView(home,new LinearLayout.LayoutParams(0,-1,1));
  View divider=new View(a);divider.setBackgroundColor(a.ui.line);a.add(footer,divider,1,22);
  a.add(footer,new QuotaBadge(a),-2,-1);
  if(all!=null){
   pages(sections.size(),()->sections.indexOf(view),i->{filter(sections.get(i));sc.animate().cancel();sc.setAlpha(1);sc.setTranslationX(0);},sc);
  }
  search.addTextChangedListener(new TextWatcher(){
   public void beforeTextChanged(CharSequence s,int a,int b,int c){}
   public void onTextChanged(CharSequence s,int a,int b,int c){}
   public void afterTextChanged(Editable s){positions.clear();searchFolds.clear();sig="";update();sc.scrollTo(0,0);}
  });
 }
 Set<String> folds(){return search.length()==0?a.folded:searchFolds;}
 void updateFoldButton(){
  fold.setVisibility(filtered()||projects.isEmpty()?GONE:VISIBLE);
  Library.foldLabel(a,fold,folds().containsAll(projects));
 }
 void toggleAll(){
  Set<String> state=folds();
  if(state.containsAll(projects))state.removeAll(projects);else state.addAll(projects);
  if(state==a.folded)a.saveFold();
  updateFoldButton();Library.animateProjects(rows,state);
 }
 void refreshOnOpen(){
  if(!a.hasSnapshot&&a.list.length()==0){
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
    JSONObject result=link.post("/list",new JSONObject().put("archived",archive).put("etag",tag));JSONArray list=result.optJSONArray("threads");
    a.h.post(()->{
     syncing=false;
     if(a.isDestroyed()||a.ws.locked||a.link!=link)return;
     if(rev!=a.version||archive!=archived()){
      if(a.sidebar==this&&isAttachedToWindow())refreshOnOpen();
      return;
     }
     if(result.optBoolean("same")){a.lastList=android.os.SystemClock.elapsedRealtime();return;}
     if(list==null)return;a.sideTag=result.optString("etag");a.projectRows=result.optJSONArray("sidebar");a.list=list;a.hasSnapshot=true;a.lastList=android.os.SystemClock.elapsedRealtime();
     if(isAttachedToWindow())update();
    });
   }catch(Exception ignored){
    a.h.post(()->{syncing=false;if(rev==a.version&&isAttachedToWindow()&&!a.ws.locked)a.toast("会话列表暂时无法刷新");});
   }
  });
 }
 void close(){if(a.ws.drawer!=null&&a.ws.drawer.isShowing())a.ws.drawer.dismiss();}
 void update(){
  String next=System.identityHashCode(a.list)+":"+a.thread+a.hasSnapshot;
  if(next.equals(sig))return;sig=next;rows.removeAllViews();
  if(view.equals("tasks")){projects.clear();updateFoldButton();a.board.render(rows,search.getText().toString(),true);return;}
  if(search.length()>0)a.add(rows,a.button("在消息正文中搜索",0,a.BLUE,()->{SearchPanel panel=new SearchPanel(a,"");panel.query=search.getText().toString();panel.show();}),-1,46);
  Map<String,List<JSONObject>> groups=new LinkedHashMap<>();
  List<JSONObject> flat=new ArrayList<>();
  for(int i=0;i<a.list.length();i++){
   JSONObject o=a.list.optJSONObject(i);
   if(archived()?!o.optString("folder").equals("archive"):!o.optString("folder").isEmpty())continue;
   if(view.equals("unread")&&!o.optBoolean("unread"))continue;
   if(!(o.optString("title")+" "+o.optString("project")).toLowerCase().contains(search.getText().toString().toLowerCase().trim()))continue;
   if(filtered()){flat.add(o);continue;}
   groups.computeIfAbsent(a.key(o),k->new ArrayList<>()).add(o);
  }
  if(filtered()){
   projects.clear();updateFoldButton();
   flat.sort((x,y)->Long.compare(y.optLong("updated"),x.optLong("updated")));
   threads(rows,flat);
   if(flat.isEmpty())a.add(rows,a.ui.center("暂无匹配会话",14,a.GREY),-1,74);
   return;
  }
  if(search.length()==0)Library.extras(a,rows,groups);
  projects.clear();projects.addAll(groups.keySet());updateFoldButton();
  if(groups.isEmpty())a.add(rows,a.ui.center(search.length()>0?"没有匹配的会话":a.hasSnapshot?"暂无会话":"正在读取会话…",14,a.GREY),-1,86);
  List<List<JSONObject>> ordered=new ArrayList<>(groups.values());Library.order(ordered);
  String section="";
  for(List<JSONObject> g:ordered){
   String name=g.get(0).optString("section");
   if(!name.equals(section)){section=name;Library.section(a,rows,name);}
   g.sort(Library.threadOrder(a));
   Library.projectRow(a,rows,g,true,folds(),this::updateFoldButton,box->threads(box,g));
   if(a.sidebar==this&&search.length()==0&&!a.thread.equals(located)){
    for(JSONObject row:g)if(a.thread.equals(row.optString("id"))){
     ProjectFold group=(ProjectFold)rows.getChildAt(rows.getChildCount()-1);
     View target=group.header;
     for(int i=0;i<group.getChildCount();i++){
      View child=group.getChildAt(i);
      if(child.isSelected()){target=child;break;}
     }
     reveal(target,a.thread);
     break;
    }
   }
  }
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
   for(JSONObject o:g){
    LinearLayout line=a.box(false);a.pad(line,10,10);
    boolean open=o.optString("id").equals(a.thread);line.setBackground(a.ui.touch(open?a.ui.shade(a.BLUE):0,13));line.setSelected(open);
    Library.markers(a,line,o,true);
    TextView title=a.txt(o.optString("title"),15,open?a.BLUE:Main.INK,open);a.one(title);a.fill(line,title);
    if(a.priority(a.state(o))<3)line.addView(a.badge(a.state(o)));
    line.setOnClickListener(v->{
     if(!open)a.ws.open(o);
     else{close();if(a.tablet.active)a.tablet.focusEditor();}
    });
    a.tablet.row(line,o);
    line.setOnLongClickListener(v->{a.ui.from(v,()->a.ws.longPress(o));return true;});
    a.add(box,line,-1,46);
   }
 }
}
