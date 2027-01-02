package lan.codex.mobile;

import android.app.AlertDialog;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import static lan.codex.mobile.Main.*;

final class ChatDeck {
 final Main a;
 final DeckDrag drag=new DeckDrag(this);
 final DeckBar bar=new DeckBar(this);
 DeckMotion resize;
 final Map<ChatTabs.Group,View> columns=new LinkedHashMap<>();
 FrameLayout area,drawer;
 boolean collapsed;
 String current;
 String selected(){return active()&&tabs.owner(current)!=null&&visible(current)?current:a.thread;}
 int limit(){return a.mobile.width()>=1020?3:2;}
 boolean floating(){return expanded&&(tabs.groups.size()==3||a.mobile.width()-a.mobile.leftWidth()<692);}
 boolean drawerOpen(){return drawer!=null&&drawer.getVisibility()==View.VISIBLE;}
 void hideDrawer(){
  if(!drawerOpen())return;
  if(a.sidebar.hasFocus()){a.hide();a.sidebar.clearFocus();}
  drawer.setVisibility(View.GONE);
 }
 void toggleSide(){
  if(!active()||!wide()||a.sidebar==null)return;
  if(floating()){
   if(drawerOpen())hideDrawer();
   else{drawer.setVisibility(View.VISIBLE);a.sidebar.refreshOnOpen();}
  }else{
   collapsed=!collapsed;
   if(collapsed&&a.sidebar.hasFocus()){a.hide();a.sidebar.clearFocus();}
   layout();
   if(!collapsed)a.sidebar.refreshOnOpen();
  }
 }
 void sidebar(){
  SideList side=a.sidebar;if(side==null)return;
  boolean overlay=floating();
  if(overlay&&drawer==null){
   drawer=new FrameLayout(a);drawer.setBackgroundColor(0x33101826);
   drawer.setOnClickListener(v->hideDrawer());drawer.setVisibility(View.GONE);
   area.addView(drawer,-1,-1);
  }
  if(side.getParent()!=(overlay?drawer:a.frame)){
   detach(side);
   int width=a.dp(a.mobile.leftWidth());
   if(overlay)drawer.addView(side,new FrameLayout.LayoutParams(width,-1,Gravity.START));
   else a.frame.addView(side,0,new LinearLayout.LayoutParams(width,-1));
  }
  side.setVisibility(!overlay&&(collapsed||a.composer!=null&&a.composer.mode.full)?View.GONE:View.VISIBLE);
  int rail=expanded||!visible(base)||a.composer!=null&&a.composer.mode.full?View.GONE:View.VISIBLE;
  if(a.mobile.panel!=null){a.mobile.panel.setVisibility(rail);a.mobile.divider.setVisibility(rail);}
 }
 final Map<String,FullChat> pages=new LinkedHashMap<>();
 Main touch;
 Main page(String id){
  FullChat p=pages.get(id);
  return p==null?null:p.page;
 }
 Main focused(){
  for(FullChat p:pages.values())if(p.shown&&p.page.frame.hasFocus())return p.page;
  if(a.column!=null&&!a.column.isShown()&&active()){
   for(FullChat p:pages.values())if(p.shown&&p.page.frame.isShown())return p.page;
  }
  return a;
 }
 Main touched(MotionEvent e){
  if(e.getActionMasked()==MotionEvent.ACTION_DOWN){
   touch=null;
   android.graphics.Rect rect=new android.graphics.Rect();
   for(Map.Entry<ChatTabs.Group,View> entry:columns.entrySet())
    if(entry.getValue().getGlobalVisibleRect(rect)&&rect.contains((int)e.getRawX(),(int)e.getRawY())){
     current=entry.getKey().selected;
     if(a.sidebar!=null)a.sidebar.update();
     break;
    }
   for(FullChat p:pages.values())if(p.shown&&p.page.frame.getGlobalVisibleRect(rect)
     &&rect.contains((int)e.getRawX(),(int)e.getRawY())){touch=p.page;break;}
  }
  return touch==null?a:touch;
 }
 void syncPages(){
  for(FullChat p:pages.values())p.show(a.resumed&&!a.ws.locked&&visible(p.page.thread)&&p.page.frame.isShown());
 }
 void updateAccess(){for(FullChat p:pages.values())FullChat.sync(p.page,a);}
 void forget(String id){
  FullChat p=pages.remove(id);
  if(p!=null){if(touch==p.page)touch=null;p.destroy();}
 }
 boolean select(String id){
  if(!active()||!wide()||tabs.owner(id)==null)return false;
  current=id;tabs.owner(id).selected=id;solo=null;layout();return true;
 }
 void renamed(Main owner,String next,JSONObject row){
  if(!active()||!wide()||owner.thread.equals(next))return;
  String old=owner.thread;
  if(!tabs.replace(old,next))return;
  if(old.equals(current))current=next;
  if(old.equals(solo))solo=next;
  rows.remove(old);rows.put(next,row);
  if(owner==a)base=next;
  else pages.put(next,pages.remove(old));
  a.h.post(()->{if(active()&&owner.thread.equals(next))layout();});
 }
 final Map<String,ChatPane> panes=new HashMap<>();
 final Map<String,JSONObject> rows=new HashMap<>();
 ChatTabs tabs;
 String base,phone;
 Link link;
 LinearLayout stage,sheet;
 FrameLayout shade;

 int oldFocus;
 boolean expanded;
 String solo;
 ChatDeck(Main owner){a=owner;}
 boolean active(){return tabs!=null&&a.link==link&&base.equals(a.thread)&&!a.isDestroyed();}
 boolean wide(){return a.tablet.landscape();}
 boolean visible(String id){
  if(!active())return false;
  ChatTabs.Group g=tabs.owner(id);
  return g!=null&&id.equals(g.selected)&&(solo==null||solo.equals(id));
 }
 void start(){
  if(a.host!=null||tabs!=null||!wide()||a.thread.isEmpty())return;
  init();layout();
 }
 void init(){
  link=a.link;base=current=a.thread;tabs=new ChatTabs(base);
  rows.put(base,Workspace.obj("id",base,"title",a.title,"project",a.projectName,"projectKey",a.conversationProject));
 }
 void pause(){drag.cancel();if(resize!=null)resize.cancel();hideDrawer();for(FullChat p:pages.values())p.show(false);for(ChatPane p:panes.values())p.stop();}
 void resume(){
  if(!active())return;
  syncPages();
  for(ChatPane p:panes.values())if(p.root.isShown())p.schedule(0);
 }
 void clear(){
  if(tabs==null)return;
  pause();for(String id:new ArrayList<>(pages.keySet()))forget(id);
  panes.clear();rows.clear();tabs=null;solo=null;expanded=false;
  if(stage!=null){
   sidebar();detach(a.column);detach(area);stage=null;drawer=area=null;
   resize=null;columns.clear();bar.labels.clear();
   a.frame.addView(a.column,a.sidebar==null?0:1,new LinearLayout.LayoutParams(0,-1,1));
   if(a.sidebar!=null)a.sidebar.setVisibility(View.VISIBLE);
  }
  if(shade!=null){
   detach(shade);shade=null;sheet=null;phone=null;
   a.frame.setDescendantFocusability(oldFocus);
   a.frame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
  }
 }
 static void detach(View v){if(v.getParent() instanceof ViewGroup)((ViewGroup)v.getParent()).removeView(v);}
 void delivered(String id,String hash){
  ChatPane p=panes.get(id);
  if(p!=null&&p.form==null&&SendRecovery.digest(p.input.getText().toString()).equals(hash))p.input.setText("");
 }
 // Solo mode changes visibility only. Editors, selections and histories stay mounted
 // in their respective page objects until their tabs are closed.
 void full(JSONObject row){
  if(a.sending||a.composer!=null&&a.composer.queueing){a.toast("请等待发送完成");return;}
  if(!wide()||!active()){a.mobile.remember();a.ws.open(row);return;}
  String id=row.optString("id");
  rows.put(id,row);tabs.add(tabs.owner(base),id);tabs.temporary.remove(id);solo=id;layout();
 }
 void closeBase(){
  if(rows.size()==1){a.ws.panel();return;}
  ChatTabs saved=tabs;
  saved.remove(base);rows.remove(base);
  String id=saved.groups.get(0).selected;
  JSONObject row=rows.get(id);
  saved.temporary.remove(id);
  Map<String,JSONObject> items=new HashMap<>(rows);
  // Only the promoted page changes owner. Other tabs keep their live objects.
  forget(id);
  Map<String,FullChat> keep=new LinkedHashMap<>(pages);
  pages.clear();
  clear();
  a.ws.open(row);
  tabs=saved;rows.putAll(items);pages.putAll(keep);layout();
 }
 void enter(String id){
  if(!active()||!rows.containsKey(id)||a.sending||a.composer!=null&&a.composer.queueing)return;
  if(wide()){
   if(!id.equals(base)){full(rows.get(id));return;}
   tabs.owner(id).selected=id;
   solo=id;layout();
  }else{
   JSONObject row=rows.get(id);a.mobile.remember();a.ws.open(row);
  }
 }
 boolean back(){
  if(drawerOpen()){hideDrawer();return true;}
  if(shade!=null){a.hide();clear();return true;}
  if(solo!=null){solo=null;layout();return true;}
  if(active()&&!tabs.temporary.isEmpty()){close(tabs.temporary.iterator().next());return true;}
  return false;
 }
 void reveal(JSONObject row){
  String id=row.optString("id");
  if(id.isEmpty()||id.equals(a.thread)||id.startsWith("new:")||a.ws.locked||!a.resumed)return;
  if(a.sending||a.composer!=null&&a.composer.queueing){a.toast("请等待发送完成");return;}
  if(!a.screen.equals("chat")||wide()&&!active()){a.ws.open(row);return;}
  if(!wide()){
   if(shade!=null)clear();
   init();phone=id;rows.put(id,row);tabs.add(null,id);popup(id);return;
  }
  solo=null;current=id;rows.put(id,row);
  ChatTabs.Group old=tabs.owner(id),here=tabs.owner(base);
  if(old!=null&&old!=here)old.selected=id;
  else{
   if(old!=null){tabs.remove(id);here.selected=base;}
   if(tabs.groups.size()==1)tabs.add(null,id);
   else tabs.add(tabs.groups.get(here==tabs.groups.get(0)?1:0),id);
   if(old==null)tabs.temporary.add(id);
  }
  layout();
 }
 View content(String id){
  if(id.equals(base))return a.column;
  if(wide()){
   FullChat p=pages.get(id);
   if(p==null){p=new FullChat(a,rows.get(id));pages.put(id,p);}
   return p.page.frame;
  }
  ChatPane p=panes.get(id);
  if(p==null){p=new ChatPane(this,rows.get(id));panes.put(id,p);}
  return p.root;
 }
 String title(String id){return id.equals(base)?a.title:rows.get(id).optString("title","会话");}
 TextView button(String s,Runnable run){
  TextView b=a.button(s,a.ui.shade(a.BLUE),a.BLUE,run);b.setTextSize(13);return b;
 }
 void popup(String id){
  a.hide();a.frame.clearFocus();oldFocus=a.frame.getDescendantFocusability();
  a.frame.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
  a.frame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
  shade=new FrameLayout(a){
   protected void onMeasure(int w,int h){
    int height=MeasureSpec.getSize(h);
    setPadding(a.frame.getPaddingLeft(),Math.max(a.frame.getPaddingTop(),Math.min(height/5,(height-a.frame.getPaddingBottom())/5)),a.frame.getPaddingRight(),a.frame.getPaddingBottom());
    super.onMeasure(w,h);
   }
  };
  shade.setBackgroundColor(0x58101620);shade.setClickable(true);shade.setFocusableInTouchMode(true);
  sheet=a.box(true);android.graphics.drawable.GradientDrawable surface=a.bg(WHITE,26);float radius=a.dp(26);surface.setCornerRadii(new float[]{radius,radius,radius,radius,0,0,0,0});sheet.setBackground(surface);sheet.setClipToOutline(true);sheet.setClickable(true);
  LinearLayout head=a.box(true);a.pad(head,7,5);
  View grip=new View(a);grip.setBackground(a.bg(a.ui.mix(WHITE,GREY,.38f),4));
  LinearLayout.LayoutParams gl=new LinearLayout.LayoutParams(a.dp(40),a.dp(4));gl.gravity=Gravity.CENTER;gl.topMargin=a.dp(5);head.addView(grip,gl);
  LinearLayout row=a.box(false);a.add(row,a.ui.action("clear","关闭临时会话",23,INK,this::back),44,48);
  TextView name=a.txt(title(id),17,INK,true);a.one(name);a.fill(row,name);a.add(row,button("进入 ↗",()->enter(id)),72,36);a.space(row,8);
  a.add(head,row,-1,54);a.add(sheet,head,-1,-2);a.line(sheet);a.fill(sheet,content(id));
  head.setOnTouchListener(new View.OnTouchListener(){
   float y;
   public boolean onTouch(View v,MotionEvent e){
    if(sheet==null)return false;
    switch(e.getActionMasked()){
     case MotionEvent.ACTION_DOWN:y=e.getRawY();sheet.animate().cancel();break;
     case MotionEvent.ACTION_MOVE:sheet.setTranslationY(Math.max(0,e.getRawY()-y));break;
     case MotionEvent.ACTION_UP:if(sheet.getTranslationY()>a.dp(75)){back();return true;}
     case MotionEvent.ACTION_CANCEL:sheet.animate().translationY(0).setDuration(150);
    }
    return true;
   }
  });
  shade.addView(sheet,-1,-1);FrameLayout host=a.findViewById(android.R.id.content);host.addView(shade,-1,-1);
  shade.requestFocus();a.ui.intro(sheet,0,Math.max(1,a.frame.getHeight()*4/5/a.dp(1)));resume();
  sheet.post(()->{if(active()&&id.equals(phone))resume();});
 }
 void close(String id){
  if(!active())return;
  Main target=id.equals(base)?a:page(id);
  if(target!=null&&(target.sending||target.composer!=null&&target.composer.queueing)){
   a.toast("请等待发送完成");return;
  }
  if(id.equals(base)){
   for(FullChat p:pages.values())if(p.page.sending||p.page.composer.queueing){a.toast("请等待发送完成");return;}
   closeBase();return;
  }
  ChatTabs.Group group=tabs.owner(id);
  forget(id);rows.remove(id);tabs.remove(id);solo=null;
  if(group!=null&&tabs.groups.contains(group))current=group.selected;
  layout();
 }
 void place(JSONObject row,ChatTabs.Group target,int edge){
  if(!active()||!wide()||a.ws.locked||!a.resumed)return;
  String id=row.optString("id");
  if(edge==0&&visible(id)&&tabs.owner(id)==target){
   current=id;hideDrawer();if(a.sidebar!=null)a.sidebar.update();return;
  }
  if(!tabs.place(id,target,edge,limit()))return;
  rows.putIfAbsent(id,row);
  current=id;solo=null;layout();
  DeckMotion.arrive(a,columns.get(tabs.owner(id)),edge);
 }
 boolean fromSide(JSONObject row){
  if(!active()||!wide()||a.ws.locked)return false;
  String id=row.optString("id");
  if(visible(id)){
   hideDrawer();current=id;a.sidebar.update();
   Main p=id.equals(base)?a:page(id);
   if(TaskScope.unread(row)){p.ws.seen="";p.ws.read();}
   if(p.tablet.active)p.tablet.focusEditor();
   return true;
  }
  if(select(id))return true;
  if(row.optBoolean("archived")||!row.optString("folder").isEmpty())return false;
  if(rows.size()==1)return false;
  place(row,tabs.owner(selected()),0);return true;
 }
 void choose(ChatTabs.Group target){
  if(!active()||!tabs.groups.contains(target))return;
  List<JSONObject> source=new ArrayList<>();List<String> names=new ArrayList<>();
  JSONArray list=a.list.length()==0?a.ws.array("cache:"):a.list;
  for(int i=0;i<list.length();i++){
   JSONObject r=list.optJSONObject(i);
   if(r==null||r.optString("id").isEmpty()||r.optBoolean("archived")||!r.optString("folder").isEmpty()||tabs.owner(r.optString("id"))!=null)continue;
   source.add(r);names.add(r.optString("title")+"  ·  "+r.optString("project"));
  }
  if(source.isEmpty()){a.toast("暂无其他会话，请先刷新会话列表");return;}
  ChatTabs saved=tabs;
  new AlertDialog.Builder(a).setTitle("打开会话").setItems(names.toArray(new String[0]),(d,n)->{
   if(active()&&tabs==saved)place(source.get(n),target,0);
  }).show();
 }
 void layout(){
  if(!active())return;
  if(resize!=null){resize.cancel();resize=null;}
  drag.cancel();hideDrawer();touch=null;
  EditText focus=a.getCurrentFocus() instanceof EditText?(EditText)a.getCurrentFocus():null;
  if(stage==null){
   area=new FrameLayout(a);stage=new LinearLayout(a){
    protected void onMeasure(int w,int h){
     if(resize!=null&&MeasureSpec.getMode(w)==MeasureSpec.EXACTLY)resize.measure(MeasureSpec.getSize(w));
     super.onMeasure(w,h);
    }
   };stage.setGravity(Gravity.TOP);area.addView(stage,-1,-1);
   // Weighted horizontal wrappers have no text baseline. Otherwise every
   // wrapper first measures the complete history with an unspecified width.
   a.frame.setBaselineAligned(false);stage.setBaselineAligned(false);
   a.frame.addView(area,a.frame.indexOfChild(a.column),new LinearLayout.LayoutParams(0,-1,1));
  }
  expanded=tabs.groups.size()>1&&solo==null;
  if(!visible(current))current=solo!=null?solo:tabs.groups.get(0).selected;
  sidebar();
  columns.clear();bar.labels.clear();
  detach(a.column);stage.removeAllViews();
  LinearLayout prev=null;ChatTabs.Group left=null;
  for(ChatTabs.Group g:tabs.groups){
   String id=g.selected;if(solo!=null&&!solo.equals(id))continue;
   LinearLayout col=new LinearLayout(a);
   col.setOrientation(LinearLayout.VERTICAL);columns.put(g,col);
   if(prev!=null)divider(prev,col,left,g);
   stage.addView(col,new LinearLayout.LayoutParams(0,-1,g.weight));
   View body=content(id);detach(body);
   Main owner=id.equals(base)?a:page(id);
   owner.frame.setBaselineAligned(false);
   owner.deck.expanded=expanded;
   bar.build(col,g,owner,prev==null);
   a.fill(col,body);
   owner.composer.layoutDock();
   prev=col;left=g;
  }
  if(focus!=null&&focus.isShown())focus.requestFocus();
  syncPages();stage.post(this::resume);
  if(a.sidebar!=null)a.sidebar.update();
 }
 void divider(LinearLayout l,LinearLayout r,ChatTabs.Group x,ChatTabs.Group y){
  if(tabs.adjustable())resize=new DeckMotion(this,l,r,x,y);
  else{
   View rule=new View(a);rule.setBackgroundColor(a.ui.line);
   a.add(stage,rule,1,-1);
  }
 }
}
