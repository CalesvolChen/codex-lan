package lan.codex.mobile;

import android.app.AlertDialog;
import android.content.ClipData;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import static lan.codex.mobile.Main.*;

final class ChatDeck {
 final Main a;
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
  tabs.owner(id).selected=id;solo=null;layout();return true;
 }
 void renamed(Main owner,String next,JSONObject row){
  if(!active()||!wide()||owner.thread.equals(next))return;
  String old=owner.thread;
  if(!tabs.replace(old,next))return;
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
  link=a.link;base=a.thread;tabs=new ChatTabs(base);
  rows.put(base,Workspace.obj("id",base,"title",a.title,"project",a.projectName,"projectKey",a.conversationProject));
 }
 void pause(){for(FullChat p:pages.values())p.show(false);for(ChatPane p:panes.values())p.stop();}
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
   detach(a.column);detach(stage);stage=null;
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
  solo=null;rows.put(id,row);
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
  forget(id);rows.remove(id);tabs.remove(id);solo=null;layout();
 }
 void choose(ChatTabs.Group target,int count){
  List<JSONObject> source=new ArrayList<>();List<String> names=new ArrayList<>();
  JSONArray list=a.list.length()==0?a.ws.array("cache:"):a.list;
  for(int i=0;i<list.length();i++){
   JSONObject r=list.optJSONObject(i);if(r==null||r.optString("id").isEmpty()||r.optBoolean("archived")||tabs.owner(r.optString("id"))!=null)continue;
   source.add(r);names.add(r.optString("title")+"  ·  "+r.optString("project"));
  }
  if(source.isEmpty()){a.toast("暂无其他会话，请先刷新会话列表");return;}
  ChatTabs saved=tabs;
  new AlertDialog.Builder(a).setTitle("打开会话").setItems(names.toArray(new String[0]),(d,n)->{
   if(!active()||tabs!=saved||a.ws.locked)return;
   JSONObject r=source.get(n);String id=r.optString("id");rows.put(id,r);tabs.add(target,id);solo=null;
   layout();if(tabs.groups.size()<count)resize(count);
  }).show();
 }
 void resize(int count){
  solo=null;
  if(count==3&&a.mobile.width()<1020){a.toast("三栏至少需要 1020 dp");return;}
  tabs.merge(count);
  while(tabs.groups.size()<count)if(!tabs.split()){layout();choose(null,count);return;}
  layout();
 }
 void layout(){
  if(!active())return;
  touch=null;
  EditText focus=a.getCurrentFocus() instanceof EditText?(EditText)a.getCurrentFocus():null;
  if(stage==null){
   stage=a.box(false);stage.setGravity(Gravity.TOP);a.frame.addView(stage,a.frame.indexOfChild(a.column),new LinearLayout.LayoutParams(0,-1,1));
  }
  expanded=tabs.groups.size()>1&&solo==null;
  if(a.sidebar!=null)a.sidebar.setVisibility(expanded?View.GONE:View.VISIBLE);
  int rail=expanded||!visible(base)?View.GONE:View.VISIBLE;
  if(a.mobile.panel!=null){a.mobile.panel.setVisibility(rail);a.mobile.divider.setVisibility(rail);}
  if(a.composer!=null)a.composer.layoutDock();
  detach(a.column);stage.removeAllViews();
  LinearLayout prev=null;ChatTabs.Group left=null;
  for(ChatTabs.Group g:tabs.groups){
   String id=g.selected;if(solo!=null&&!solo.equals(id))continue;
   LinearLayout col=a.box(true);
   if(prev!=null)divider(prev,col,left,g);
   stage.addView(col,new LinearLayout.LayoutParams(0,-1,g.weight));
   LinearLayout top=a.box(false);top.setBackgroundColor(a.ui.soft);a.add(col,top,-1,47);
   if(solo!=null)a.add(top,a.ui.action("back","返回分栏",20,INK,this::back),42,44);
   HorizontalScrollView strip=new HorizontalScrollView(a);strip.setHorizontalScrollBarEnabled(false);
   LinearLayout names=a.box(false);strip.addView(names);a.fill(top,strip);
   for(String x:g.tabs){
    LinearLayout tab=a.box(false);if(id.equals(x))tab.setBackground(a.bg(WHITE,12));
    TextView t=a.txt(title(x)+(tabs.temporary.contains(x)?" · 临时":""),14,x.equals(id)?INK:GREY,x.equals(id));
    t.setMaxWidth(a.dp(180));a.one(t);a.pad(t,11,0);a.add(tab,t,-2,42);
    Ui.click(t,v->{g.selected=x;solo=null;layout();});
    t.setOnLongClickListener(v->v.startDragAndDrop(ClipData.newPlainText("tab",""),new View.DragShadowBuilder(v),x,0));
    a.add(tab,a.ui.action("clear","关闭标签 "+title(x),16,GREY,()->close(x)),34,42);
    a.add(names,tab,-2,43);
    if(id.equals(x))strip.post(()->strip.scrollTo(Math.max(0,tab.getRight()-strip.getWidth()),0));
   }
   if(tabs.temporary.contains(id))a.add(top,button("固定",()->{tabs.temporary.remove(id);layout();}),50,34);
   if(solo==null&&tabs.groups.size()>1)a.add(top,a.ui.action("fullscreen","单独查看",17,GREY,()->enter(id)),32,40);
   a.add(top,a.ui.action("plus","打开会话",19,INK,()->choose(g,0)),36,44);
   if(g==tabs.groups.get(tabs.groups.size()-1)||solo!=null){
    for(int count=1;count<=3;count++){
     int size=count;TextView b=a.button(count+"栏",count==tabs.groups.size()&&solo==null?a.ui.shade(a.BLUE):0,INK,()->resize(size));
     b.setTextSize(12);a.add(top,b,36,39);
    }
   }
   col.setOnDragListener((v,e)->{
    if(!(e.getLocalState() instanceof String)||tabs==null||tabs.owner((String)e.getLocalState())==null)return false;
    if(e.getAction()==DragEvent.ACTION_DROP){tabs.move((String)e.getLocalState(),g);solo=null;layout();}
    return true;
   });
   View body=content(id);detach(body);a.fill(col,body);
   Main owner=id.equals(base)?a:page(id);
   owner.deck.expanded=expanded;
   owner.edge=g==tabs.groups.get(tabs.groups.size()-1);
   owner.composer.layoutDock();
   prev=col;left=g;
  }
  if(focus!=null&&focus.isShown())focus.requestFocus();
  syncPages();stage.post(this::resume);
 }
 void divider(LinearLayout l,LinearLayout r,ChatTabs.Group x,ChatTabs.Group y){
  FrameLayout handle=new FrameLayout(a);handle.setContentDescription("左右拖动调整会话宽度");View line=new View(a);line.setBackgroundColor(a.ui.line);
  handle.addView(line,new FrameLayout.LayoutParams(a.dp(1),-1,Gravity.CENTER));
  View knob=new View(a);knob.setBackground(a.bg(GREY,3));
  handle.addView(knob,new FrameLayout.LayoutParams(a.dp(4),a.dp(40),Gravity.CENTER));a.add(stage,handle,15,-1);
  handle.setOnTouchListener(new View.OnTouchListener(){
   float start;int width,total;
   public boolean onTouch(View v,MotionEvent e){
    if(e.getActionMasked()==0){start=e.getRawX();width=l.getWidth();total=width+r.getWidth();}
    if(e.getActionMasked()==2&&total>0){
     float sum=x.weight+y.weight;
     int min=Math.min(total/2,a.dp(335));
     x.weight=sum*Math.max(min,Math.min(total-min,width+e.getRawX()-start))/total;y.weight=sum-x.weight;
     ((LinearLayout.LayoutParams)l.getLayoutParams()).weight=x.weight;((LinearLayout.LayoutParams)r.getLayoutParams()).weight=y.weight;stage.requestLayout();
    }
    return true;
   }
  });
 }
}
