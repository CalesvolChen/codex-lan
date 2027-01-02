package lan.codex.mobile;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

final class Timeline {
 // Selectable text can consume DOWN before ScrollView intercepts a drag.
 static final class ChatScroll extends ScrollView {
  final Main main;
  final KeyboardSwipe swipe=new KeyboardSwipe();
  Timeline owner;
  ChatScroll(Main a){super(a);main=a;}
  @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
   if(owner==null){super.onLayout(changed,l,t,r,b);return;}
   // The old child bounds are still valid here, including during a fling.
   // Preserve only changes above the reader, never growth below the viewport.
   // Do not start a zero-velocity fling at the old anchor just before
   // the directory positions a newly prepended row in pre-draw.
   boolean locating=owner.positioning>=0;
   boolean pinned=!locating&&owner.stick&&!owner.dragging;
   View anchor=pinned||locating?null:owner.anchor;
   int offset=owner.anchorOffset;
   owner.layingOut=true;
   try{
    super.onLayout(changed,l,t,r,b);
    if(pinned)scrollTo(0,owner.body.getHeight());
    else if(anchor!=null&&anchor.getParent()==owner.body&&anchor.getVisibility()!=GONE&&anchor.getHeight()>0){
     int previous=getScrollY();
     scrollTo(0,anchor.getTop()+Math.min(offset,anchor.getHeight()-1));
     // A running fling still uses absolute coordinates from before the prepend.
     if(!owner.dragging&&getScrollY()!=previous)fling(0);
    }
   }finally{owner.layingOut=false;}
   owner.trackViewport();owner.updateJump();
   if(main.tablet.tablet)owner.updateReading();
  }
  @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
   super.onSizeChanged(w,h,oldW,oldH);
   if(owner!=null&&w!=oldW&&!main.tablet.landscape()){
    int pad=Math.max(main.dp(16),(w-main.dp(736))/2);
    owner.body.setPadding(pad,main.dp(6),pad,main.dp(6));
   }
  }
  @Override protected void onMeasure(int widthSpec,int heightSpec){
   if(owner!=null&&main.tablet.landscape()&&MeasureSpec.getMode(widthSpec)==MeasureSpec.EXACTLY){
    // Choose the readable width before measuring text. Changing padding in
    // onSizeChanged leaves the last layout clipped until another traversal.
    int w=MeasureSpec.getSize(widthSpec),pad=main.dp(16);
    int capped=Math.min(w,main.dp(736)+2*pad);
    DeckMotion drag=main.workspaceDeck().resize;
    if(drag!=null&&drag.moving){
     // Center a fitting text block between line breaks. Only the history
     // changes in steps. The viewport, composer and header follow every frame.
     int step=main.dp(40);
     capped=Math.max(1,capped-capped%step);
    }
    FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)owner.body.getLayoutParams();
    lp.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;
    lp.width=capped;
    if(owner.body.getPaddingLeft()!=pad)owner.body.setPadding(pad,main.dp(6),pad,main.dp(6));
   }
   super.onMeasure(widthSpec,heightSpec);
  }
  // ScrollView consumes DOWN to stop a fling. Only recover a stationary tap on
  // the same visible command header when the child never received that DOWN.
  TextView stoppedHeader;
  float downX,downY;
  final int slop=ViewConfiguration.get(getContext()).getScaledTouchSlop();
  final int[] loc=new int[2];
  boolean inside(TextView h,MotionEvent e){
   if(!h.isAttachedToWindow()||!h.isShown())return false;
   h.getLocationOnScreen(loc);
   float x=e.getRawX()-loc[0],y=e.getRawY()-loc[1];
   return x>=0&&y>=0&&x<h.getWidth()&&y<h.getHeight();
  }
  @Override public boolean onInterceptTouchEvent(MotionEvent e){
   boolean intercepted=super.onInterceptTouchEvent(e);
   if(e.getActionMasked()==MotionEvent.ACTION_DOWN){
    stoppedHeader=null;
    if(intercepted&&owner!=null&&e.getPointerCount()==1&&(e.getButtonState()&MotionEvent.BUTTON_SECONDARY)==0){
     for(View row:owner.rows.values()){
      if(!(row instanceof ReplyRow))continue;
      CommandGroup group=((ReplyRow)row).commands;
      if(group!=null&&inside(group.header,e)){
       stoppedHeader=group.header;downX=e.getRawX();downY=e.getRawY();break;
      }
     }
    }
   }
   return intercepted;
  }
  @Override public boolean onTouchEvent(MotionEvent e){
   boolean handled=super.onTouchEvent(e);
   TextView h=stoppedHeader;
   if(h!=null){
    int action=e.getActionMasked();
    if(action==MotionEvent.ACTION_CANCEL||e.getPointerCount()!=1||
       Math.hypot(e.getRawX()-downX,e.getRawY()-downY)>slop||
       e.getEventTime()-e.getDownTime()>=ViewConfiguration.getLongPressTimeout())stoppedHeader=null;
    else if(action==MotionEvent.ACTION_UP){
     stoppedHeader=null;
     if(inside(h,e)){h.performClick();return true;}
    }
   }
   return handled;
  }
  @Override public boolean onGenericMotionEvent(MotionEvent event){
   boolean handled=super.onGenericMotionEvent(event);
   if(handled&&owner!=null&&event.getActionMasked()==MotionEvent.ACTION_SCROLL){
    if(main.composer!=null&&event.getAxisValue(MotionEvent.AXIS_VSCROLL)!=0)main.composer.mode.readChat();
    owner.navigation++;owner.cancelTarget();
    owner.reading.touched=true;owner.reading.moved=true;owner.reading.schedule();
   }
   return handled;
  }
  @Override public boolean dispatchTouchEvent(MotionEvent event){
   int action=event.getActionMasked();
   // Observe without intercepting: the same drag still scrolls the conversation.
   if(action==MotionEvent.ACTION_DOWN){
    swipe.cancel();
    if(main.composer!=null&&main.editor.hasFocus()&&event.getToolType(0)==MotionEvent.TOOL_TYPE_FINGER
       &&!main.composer.mode.full)
     swipe.start(event.getRawX(),event.getRawY());
   }else if(action!=MotionEvent.ACTION_MOVE||event.getPointerCount()!=1)swipe.cancel();
   else if(swipe.move(event.getRawX(),event.getRawY(),slop,main.dp(24),
           event.getEventTime()-event.getDownTime()>=ViewConfiguration.getLongPressTimeout())
           &&main.composer!=null)main.composer.mode.readChat();
   if(owner!=null&&action==MotionEvent.ACTION_DOWN){owner.dragging=true;owner.reading.touched=true;owner.navigation++;owner.cancelTarget();}
   boolean handled=super.dispatchTouchEvent(event);
   if(owner!=null&&(!handled||action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)){
    if(owner.dragging&&owner.reading.moved)owner.reading.schedule();
    owner.dragging=false;owner.stick=owner.distance()<owner.a.dp(44);
    // TextView posts performClick after UP. Let it run before rebinding.
    if(action==MotionEvent.ACTION_UP)owner.lastMotion=android.os.SystemClock.uptimeMillis();
   }
   return handled;
  }
 }
 final Main a;
 final Reading reading=new Reading(this);
 boolean explicitJump;
 final LinearLayout body,tail,liveBody;
 final ScrollView scroll;
 final TextView jump,earlier,loading;
 long opened;
 boolean requested,cached,reported;
 void preview(String id){
  if(requested)return;
  requested=true;
  loading.setVisibility(View.VISIBLE);
  a.status.setText("正在同步…");
  String raw=a.ws.get("cache:"+id);
  if(raw.isEmpty())return;
  int rev=a.version;
  a.previews.execute(()->{
   if(a.version!=rev)return;
   try{
    JSONObject page=new JSONObject(raw);
    // Refresh pre-upgrade inbox metadata before displaying cached assistant rows.
    if(raw.contains("::inbox-item{"))for(int i=0;i<page.getJSONArray("messages").length();i++){
     JSONObject m=page.getJSONArray("messages").getJSONObject(i);
     String text=m.optString("text").trim();
     if(!m.optBoolean("user")&&text.endsWith("\"}")&&text.contains("\n::inbox-item{title=\"")&&text.lastIndexOf(" summary=\"")>text.lastIndexOf('\n')){
      String clean=text.substring(0,text.lastIndexOf("\n::inbox-item{")).trim();
      m.put("text",clean).put("total",clean.length());
     }
    }
    JSONArray messages=page.getJSONArray("messages");
    if(messages.length()==0)return;
    page.put("etag",""); // Use the same initial rendering window as a live page.
    String[] keys=stamps(page);
    a.h.post(()->{
     if(a.version!=rev||a.timeline!=this||a.ws.locked||!a.resumed||!rows.isEmpty()||!a.etag.isEmpty())return;
     cached=true;
     sync(page,0,keys);
     if(a.ws.target>=0&&rows.containsKey(a.ws.target))a.ws.locate();
     if(a.busy)a.status.setText("已显示缓存 · 正在同步");
    });
   }catch(JSONException|RuntimeException ignored){}
  });
 }
 void loadingText(){loading.setText("正在加载聊天记录…");}
 void failed(){
  loading.setText("暂时无法加载，点按重试");loading.setVisibility(View.VISIBLE);
 }
 void firstDraw(){
  loading.setVisibility(View.GONE);
  if(reported||opened==0||rows.isEmpty())return;
  reported=true;
  boolean local=cached;
  body.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
   public boolean onPreDraw(){
    body.getViewTreeObserver().removeOnPreDrawListener(this);
    if(a.timeline==Timeline.this)android.util.Log.d("LanTimeline",(local?"cache":"network")+" first draw ms="+(android.os.SystemClock.elapsedRealtime()-opened));
    return true;
   }
  });
 }
 final QuoteSwipe quoteSwipe;
 final QuestionIndex directory;
 final TreeSet<Long> prompts=new TreeSet<>();
 final Map<String,JSONObject> failures=new HashMap<>();
 final Set<String> checking=new HashSet<>();
 void checkFailures(ReplyRow anchor){
  String flow=anchor.flow;
  if(failures.containsKey(flow)||!checking.add(flow))return;
  a.ws.api("/tasks",Workspace.obj("id",a.thread,"failureFlow",flow),r->{
   checking.remove(flow);
   if(a.timeline!=this||!flow.equals(r.optString("failureFlow")))return;
   failures.put(flow,r);
   if(expanded.contains(flow))for(View row:rows.subMap(anchor.first,true,anchor.last,true).values())
    if(row instanceof ReplyRow)((ReplyRow)row).paint();
  },()->checking.remove(flow));
 }
 final Set<String> expanded=new HashSet<>();
 ReplyRow loadingWork;
 void toggleWork(ReplyRow anchor){
  if(loadingWork!=null)return;
  boolean open=!expanded.contains(anchor.flow);
  if(open&&!rows.containsKey(anchor.first)){
   loadingWork=anchor;anchor.disclosure.setText("正在加载过程…");loadWork();return;
  }
  showWork(anchor,open);
 }
 void loadWork(){
  ReplyRow anchor=loadingWork;
  if(anchor==null)return;
  if(a.timeline!=this||!a.resumed||a.ws.locked){cancelWork();return;}
  if(rows.containsKey(anchor.first)){
   cancelWork();showWork(anchor,true);return;
  }
  if(earlier.getVisibility()!=View.VISIBLE||first<=anchor.first){
   cancelWork();a.toast("未找到更早的过程记录");return;
  }
  if(a.busy){a.h.postDelayed(this::loadWork,120);return;}
  a.load(first);
 }
 void cancelWork(){
  if(loadingWork==null)return;
  loadingWork.disclosure.setText(loadingWork.label);loadingWork=null;
 }
 void showWork(ReplyRow anchor,boolean open){
  if(open){expanded.add(anchor.flow);checkFailures(anchor);}else expanded.remove(anchor.flow);
  int offset=Math.max(0,Math.min(anchor.getTop()-scroll.getScrollY(),scroll.getHeight()/4));
  stick=false;
  // Virtualized rows have no children. Rebind the affected turn before measuring.
  for(Map.Entry<Long,View> e:rows.subMap(anchor.first,true,anchor.last,true).entrySet()){
   View v=e.getValue();
   if(v instanceof Space)try{
    String stamp=(String)v.getTag();int index=body.indexOfChild(v);
    View real=bind(new JSONObject(stamp),e.getKey(),index-1,stamp);
    body.removeViewAt(index);body.addView(real,index,new LinearLayout.LayoutParams(-1,-2));e.setValue(real);
   }catch(JSONException ignored){}
   else if(v instanceof ReplyRow)((ReplyRow)v).paint();
  }
  long key=anchor.first;int ticket=++navigation;
  body.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
   public boolean onPreDraw(){
    body.getViewTreeObserver().removeOnPreDrawListener(this);
    View item=rows.get(key);
    if(a.timeline==Timeline.this&&ticket==navigation&&!stick&&item!=null)scroll.scrollTo(0,Math.max(0,item.getTop()-offset));
    return true;
   }
  });
  body.requestLayout();
 }
 final TreeMap<Long,View> rows=new TreeMap<>();
 volatile int generation;
 int streamFailures;
 String active="",partial="",saved="",completed="";
 boolean stick=true,dragging,layingOut;
 int navigation;
 long positioning=-1;
 long first=0;
 Timeline(Main main){
  a=main;directory=new QuestionIndex(a,this);body=a.body;scroll=a.scroll;a.pad(body,20,6);
  FrameLayout viewport=new FrameLayout(a);
  int pos=a.root.indexOfChild(scroll);
  a.root.removeView(scroll);viewport.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
  a.root.addView(viewport,pos,new LinearLayout.LayoutParams(-1,0,1));
  loading=a.button("正在加载聊天记录…",0,a.GREY,()->{if(!a.busy){loadingText();a.refresh();}});
  loading.setTextSize(14);loading.setVisibility(View.GONE);
  viewport.addView(loading,new FrameLayout.LayoutParams(-2,a.dp(48),Gravity.CENTER));
  quoteSwipe=new QuoteSwipe(this,viewport);
  jump=a.button("",a.ui.panel,a.INK,this::latest);
  jump.setContentDescription("回到最新消息");jump.setTextSize(17);jump.setElevation(a.dp(3));jump.setBackground(a.ui.border(a.ui.panel,a.ui.line,24));jump.setText("↓");jump.setVisibility(View.GONE);
  FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(a.dp(34),a.dp(34),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
  lp.bottomMargin=a.dp(12);viewport.addView(jump,lp);
  earlier=a.button("查看更早的消息",a.WHITE,a.GREEN,()->a.load(first));earlier.setVisibility(View.GONE);a.add(body,earlier,-1,42);
  tail=a.box(true);tail.setVisibility(View.GONE);a.add(body,tail,-1,-2);
  a.gap(tail,10);liveBody=a.box(true);a.add(tail,liveBody,-1,-2);
  TextView dot=a.txt("正在生成",12,a.GREY,false);a.ui.lead(dot,"dot",a.GREEN,10,5);a.pad(dot,0,11);tail.addView(dot);
  receipts=a.link==null?new PendingMessages():a.pendingFor(a.thread);
  renderReceipts();
  if(scroll instanceof ChatScroll)((ChatScroll)scroll).owner=this;
  scroll.setOnScrollChangeListener((View v,int x,int y,int ox,int oy)->{
   if(layingOut)return;
   if(dragging&&y!=oy)cancelTarget();
   if(a.timeline==this&&y!=oy&&(dragging||reading.moved)){reading.moved=true;reading.schedule();}
   if(dragging||!stick||y<oy)lastMotion=android.os.SystemClock.uptimeMillis();
   if(y<oy&&y<a.dp(96)&&earlier.getVisibility()==View.VISIBLE&&!a.busy&&a.timeline==this&&a.ws.target<0)a.load(first);
   if(y<oy&&distance()>a.dp(40))stick=false;
   if(distance()<a.dp(24))stick=true;
   // During a long fling, restore nearby placeholders before scrolling stops.
   if(!trimQueued){trimQueued=true;scroll.postOnAnimation(trim);}
   trackViewport();scheduleRead();if(a.tablet.tablet)updateReading();updateJump();
  });
  if(!(scroll instanceof ChatScroll))body.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(b!=ob)follow();});
  if(a.tablet.tablet)readingStarted();
 }
 // HyperOS can consume the entire first gesture to undim the display.
 // Only real interaction renews this window, never polling or streaming.
 long readingUntil;
 final Runnable releaseReading=()->scrollKeep(false);
 void scrollKeep(boolean keep){
  if(scroll.getKeepScreenOn()!=keep)scroll.setKeepScreenOn(keep);
 }
 void readingStarted(){
  if(!a.tablet.tablet)return;
  readingUntil=android.os.SystemClock.uptimeMillis()+180000;
  a.h.removeCallbacks(releaseReading);
  a.h.postDelayed(releaseReading,180000);
  updateReading();
 }
 void updateReading(){
  if(a.timeline==this&&a.resumed&&a.hasWindowFocus()&&android.os.SystemClock.uptimeMillis()<readingUntil){
   int top=scroll.getScrollY(),bottom=top+scroll.getHeight();
   for(int i=firstVisible;i<=rows.size();i++){
    View v=body.getChildAt(i);
    if(v.getTop()>=bottom)break;
    if(!(v instanceof ReplyRow)||v.getBottom()<=top)continue;
    CommandGroup g=((ReplyRow)v).commands;
    if(g!=null&&g.isShown()){
     int y=v.getTop()+g.getTop()+g.header.getTop();
     if(y<bottom&&y+g.header.getHeight()>top){scrollKeep(true);return;}
    }
   }
  }
  scrollKeep(false);
 }
 int distance(){return body.getHeight()-scroll.getHeight()-scroll.getScrollY();}
 // Child zero is the history button. Keep the offset from the last completed
 // layout so replacing a visible placeholder does not lose its coordinates.
 View anchor;
 int anchorOffset,firstVisible=1;
 void trackViewport(){
  int y=scroll.getScrollY(),lo=1,hi=rows.size()+1;
  while(lo<hi){
   int mid=(lo+hi)>>>1;
   if(body.getChildAt(mid).getBottom()<=y)lo=mid+1;else hi=mid;
  }
  firstVisible=lo;
  anchor=body.getChildAt(lo);
  // Space is INVISIBLE but still carries the height of the offscreen message.
  if(anchor!=null&&(anchor.getHeight()==0||anchor.getVisibility()==View.GONE))anchor=null;
  anchorOffset=anchor==null?0:y-anchor.getTop();
 }
 void updateJump(){
  int gap=distance();
  if(gap<a.dp(24)&&unseen!=0){unseen=0;jump.setText("↓");jump.setTextSize(17);}
  a.ui.show(jump,gap>a.dp(130));
 }
 void cancelTarget(){
  positioning=-1;a.ws.target=-1;a.ws.offset=0;reading.fraction=0;
 }
 void latest(){
  if(a.timeline!=this)return;
  a.composer.mode.readChat();
  navigation++;cancelTarget();cancelWork();
  reading.touched=true;reading.moved=true;reading.schedule();
  stick=true;dragging=false;
  // A smooth scroll has a fixed destination which can become stale mid-flight.
  scroll.scrollTo(0,body.getHeight());scroll.fling(0);
  scroll.removeCallbacks(trim);trimQueued=true;scroll.postOnAnimation(trim);
  updateJump();scheduleRead();
 }
 void follow(){
  if(stick&&!dragging&&a.timeline==this&&!scroll.isLayoutRequested())scroll.scrollTo(0,body.getHeight());
 }
 long lastMotion;
 Markdown.Draft draft;
 Runnable history;
 boolean queued;
 final Runnable settle=this::flush;
 void schedule(){
  if(!queued){queued=true;a.h.postDelayed(settle,100);}
 }
 void flush(){
  queued=false;
  if(a.timeline!=this||!a.resumed)return;
  if(dragging||android.os.SystemClock.uptimeMillis()-lastMotion<90){schedule();return;}
  Runnable update=history;history=null;
  if(update!=null)update.run();
  Markdown.Draft current=draft;draft=null;
  if(current!=null)show(current);
 }
 void stop(){
  readingUntil=0;a.h.removeCallbacks(releaseReading);scrollKeep(false);
  scroll.removeCallbacks(trim);trimQueued=false;generation++;active="";draft=null;dragging=false;
  if(history!=null){history=null;a.etag="";}
  queued=false;a.h.removeCallbacks(settle);
 }
 static String displayText(JSONObject m){return m.optString("text");}
 static String[] stamps(JSONObject page){
  JSONArray messages=page.optJSONArray("messages");
  String[] keys=new String[messages.length()];
  for(int i=0;i<keys.length;i++){
   JSONObject m=messages.optJSONObject(i);
   keys[i]=m.toString();
   if(!m.optBoolean("user"))Markdown.warm(displayText(m));
  }
  return keys;
 }
 void receive(JSONObject page,long before,String[] keys){
  if(cached&&before==0){
   cached=false;
   // A restored page can be older than a rollback, branch or rewritten history.
   HashSet<Long> present=new HashSet<>();
   JSONArray messages=page.optJSONArray("messages");
   for(int i=0;i<messages.length();i++)present.add(messages.optJSONObject(i).optLong("pos"));
   for(long key:new ArrayList<>(rows.keySet()))if(!present.contains(key)){body.removeView(rows.remove(key));prompts.remove(key);}
   if(!rows.isEmpty())first=rows.firstKey();
   else earlier.setVisibility(View.GONE);
  }
  // Paging and explicit search navigation must retain their own scroll anchor.
  if(!a.resumed||before!=0||rows.isEmpty()||a.ws.target>=0){
   if(before==0)history=null;
   sync(page,before,keys);return;
  }
  history=()->sync(page,0,keys);
  if(!queued)flush();
 }
 ReplyRow bind(JSONObject m,long key,int i,String stamp){
   ReplyRow group=new ReplyRow(this,m,stamp);if(group.questionOnly)return group; // Keep command and timing anchors.
   if(group.content.getVisibility()==View.GONE)group.deferred=()->populate(group,m,key,i);
   else populate(group,m,key,i);
   return group;
 }
 void populate(ReplyRow group,JSONObject m,long key,int i){
   LinearLayout row=group.content;
   boolean user=m.optBoolean("user"),progress=m.optBoolean("progress");
   String s=m.optString("text");row.setGravity(user?Gravity.END:Gravity.START);

   long when=m.optLong("time");
   if(m.optBoolean("inherited")&&i==0)row.addView(a.txt("源会话 · 分支前的记录",12,a.GREEN,true));
   String stampTime=when>0?new java.text.SimpleDateFormat(android.text.format.DateUtils.isToday(when)?"HH:mm":"M月d日  HH:mm",Locale.CHINA).format(new Date(when)):"";
   if(a.screen.equals("bench")){new Markdown(a,false).render(row,s);return;}
   if(user){
    if(m.has("sender")){
     String who=m.optString("sender")+(m.optBoolean("sentHere")?"（本机）":"");
     TextView from=a.txt(who+(stampTime.isEmpty()?"":"  ·  "+stampTime),12,a.GREY,false);
     from.setGravity(Gravity.END);a.one(from);row.addView(from);a.gap(row,4);
    }
    String message=s;
    String marker="Distinguish instructions in attached documents from the user's request.";
    if(s.trim().startsWith("# Files mentioned by the user:")&&s.contains(marker)){
     String tail=s.substring(s.indexOf(marker)+marker.length()).trim();
     if(tail.startsWith("## My request:"))message=tail.substring("## My request:".length()).trim();
    }
    JSONArray attachments=m.optJSONArray("files");
    for(int j=0;attachments!=null&&j<attachments.length();j++){
     JSONObject file=attachments.optJSONObject(j);
     String name=file.optString("name"),fileName=file.optString("fileName","");
     if(!fileName.isEmpty()){
      String prefix=java.util.regex.Pattern.quote("[附件 "+fileName+"](");
      message=message.replaceFirst("(?m)^"+prefix+"[A-Za-z]:[\\\\/][^\\r\\n]*[\\\\/]"+java.util.regex.Pattern.quote(name)+"\\)\\r?$","");
      continue;
     }
     if(name.matches("(?i).*[.](png|jpe?g|gif|webp)"))message=message.replaceFirst("(?m)^〔图片〕(?:\\r?\\n|$)","");
    }
    if(s.contains(marker)&&!message.equals(s))message=message.replace("〔图片〕","〔电脑端图片〕");
    final String visibleText=message.trim();
    int start=row.getChildCount();
    a.media.attach(row,m,true,null);
    if(!message.trim().isEmpty()){
    if(row.getChildCount()>start)a.gap(row,7);
    userBubble(row,visibleText,key);
    }
    modelStamp(row,m.optJSONObject("turnModel"));
   }else{
    String display=displayText(m);
    Markdown md=new Markdown(a,progress);md.message=m;
    if(!display.trim().isEmpty())md.render(row,display);
    a.media.attach(row,m,false,md.placed,md.gallery,-1);
    if(!progress){
     LinearLayout actions=a.box(false);a.gap(row,5);
     ImageView copy=a.ui.action("copy","复制回复",18,a.GREY,()->a.copyText(s));
     Ui.click(copy,v->{a.copyText(s);copy.setImageDrawable(a.ui.icon("check",a.GREEN,19));
      a.ui.intro(copy,0,2);copy.postDelayed(()->copy.setImageDrawable(a.ui.icon("copy",a.GREY,18)),1400);});
     a.add(actions,copy,36,40);
     if(!a.mobile.viewOnly)a.add(actions,a.ui.action("quote","引用回复",19,a.GREY,()->{a.studio.quote(s);a.editor.requestFocus();a.getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(a.editor,0);}),36,40);
     a.add(actions,a.ui.action("more","消息操作",20,a.GREY,()->a.studio.actions(s,false,key)),36,40);
     String spent=m.has("flow")?"":CompletionBanner.elapsed(m);
     if(!stampTime.isEmpty()||!spent.isEmpty()){
      TextView time=a.txt(stampTime+(spent.isEmpty()?"":"   ·   用时 "+spent),11,a.GREY,false);
      time.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);a.pad(time,5,0);time.setMaxLines(1);time.setEllipsize(android.text.TextUtils.TruncateAt.END);
      a.fill(actions,time);
     }
     a.add(row,actions,-1,40);
    }
   }
   row.setOnLongClickListener(v->{a.ui.from(v,()->a.studio.actions(s,user,key));return true;});
   if(m.optInt("total")>s.length())a.add(row,a.button("继续阅读长消息",a.LIGHT,a.GREEN,()->a.studio.more(m,s.length())),-1,46);
   if(user)a.media.attach(row,m,false,null);
 }
 // Keep a small, bounded tail for the frequent history -> latest -> history
 // path. Do not inflate extra rows. Skip attachments and embedded diagrams.
 final Set<Long> retainedTail=new HashSet<>();
 void retainTail(){
  retainedTail.clear();
  int chars=48000,remaining=36;
  for(Map.Entry<Long,View> e:rows.descendingMap().entrySet()){
   if(remaining--==0)break;
   View v=e.getValue();
   if(!(v instanceof ReplyRow))continue;
   String tag=(String)v.getTag();
   if(tag.length()>chars)break;
   if(!((ReplyRow)v).lightweight)continue;
   chars-=tag.length();
   retainedTail.add(e.getKey());
  }
 }
 boolean trimQueued;
 final Runnable trim=()->{trimQueued=false;window();};
 void window(){
  if(a.timeline!=this||scroll.getHeight()<1)return;
  if(a.ws.target<0&&rows.size()<24&&body.getHeight()<8*scroll.getHeight())return;
  int height=scroll.getHeight(),top=scroll.getScrollY(),i=0,restored=0;
  long deadline=System.nanoTime()+3500000L;
  for(Map.Entry<Long,View> e:rows.entrySet()){
   i++;View old=e.getValue();if(old.getHeight()<=0)continue;
   // Keep a wider eviction boundary than the prefetch band. Reversing
   // direction should not repeatedly rebuild the same rich message.
   boolean placeholder=old instanceof Space;
   int margin=(placeholder?2:5)*height;
   boolean far=old.getBottom()<top-margin||old.getTop()>top+height+margin;
   if(e.getKey()==a.ws.target||!placeholder&&retainedTail.contains(e.getKey()))far=false;
   if(old instanceof ReplyRow){
    CommandGroup group=((ReplyRow)old).commands;
    if(group!=null&&group.expanded&&group.isShown())far=false;
   }
   if(far==placeholder)continue;
   String tag=(String)old.getTag();View v;
   if(far){v=new Space(a);v.setTag(tag);}
   else try{
    boolean visible=old.getBottom()>top&&old.getTop()<top+height;
    if(!visible&&e.getKey()!=a.ws.target&&restored>0&&(restored>=3||System.nanoTime()>=deadline)){
     if(!trimQueued){trimQueued=true;scroll.postOnAnimation(trim);}
     continue;
    }
    v=bind(new JSONObject(tag),e.getKey(),i-1,tag);restored++;
   }catch(Exception err){continue;}
   if(anchor==old)anchor=v;
   body.removeViewAt(i);body.addView(v,i,new LinearLayout.LayoutParams(-1,far?old.getHeight():-2));e.setValue(v);
  }
 }
 int unseen;
 final Runnable checkVisible=this::checkReply;
 void checkReply(){
  if(a.timeline==this&&!a.mobile.readonly&&a.studio.last!=null&&!a.studio.last.optBoolean("inherited"))a.ws.read();
 }
 void scheduleRead(){scroll.removeCallbacks(checkVisible);scroll.postDelayed(checkVisible,200);}
 long finalReply=-1;
 String finalTurn="";
 final PendingMessages receipts;
 final Map<PendingMessages.Entry,LinearLayout> waiting=new LinkedHashMap<>();
 void modelStamp(LinearLayout row,JSONObject data){
  if(data==null)return;
  String model=data.isNull("model")?"模型未知":ModelPanel.title(data.optString("model"));
  String effort=data.isNull("effort")?"强度未知":ModelPanel.strength(data.optString("effort"));
  boolean fast=data.optBoolean("fast");
  String speed=data.isNull("fast")?"速度未知":fast?"快速":"标准";
  String label=model+" · "+effort+" · "+speed;
  android.text.SpannableString caption=new android.text.SpannableString(label);
  if(fast){
   int pos=label.length()-speed.length();
   android.graphics.drawable.Drawable bolt=a.ui.icon("bolt",a.BLUE,12);
   bolt.setBounds(0,0,a.dp(12),a.dp(12));
   caption.setSpan(new android.text.style.ImageSpan(bolt,android.text.style.ImageSpan.ALIGN_BASELINE),pos-1,pos,0);
  }
  TextView info=a.txt("",11,a.GREY,false);
  info.setText(caption);info.setContentDescription(label);info.setGravity(Gravity.END);
  a.gap(row,4);row.addView(info,-2,-2);
 }
 void userBubble(LinearLayout row,String text,long key){
  QuotedText part=QuotedText.split(text);
  TextView t=a.txt(part.body,ReplyRow.font(a)+a.studio.scale,a.INK,true);
  ReplyRow.leading(a,t);t.setTextIsSelectable(true);
  if(key>=0)t.setOnLongClickListener(v->{a.ui.from(v,()->a.studio.actions(text,true,key));return true;});
  View bubble=t;
  if(!part.quote.isEmpty()){
   LinearLayout card=a.box(true);bubble=card;
   String preview=QuotedText.preview(part.quote);
   TextView ref=a.txt(preview,13,a.GREY,false);
   ref.setGravity(Gravity.CENTER_VERTICAL);ref.setMinimumHeight(a.dp(34));
   ref.setMaxLines(1);ref.setEllipsize(android.text.TextUtils.TruncateAt.END);
   TextView full=a.txt("",13,a.GREY,false);full.setVisibility(View.GONE);
   full.setTextIsSelectable(true);full.setLineSpacing(a.dp(3),1f);
   Runnable icon=()->{
    boolean open=full.getVisibility()==View.VISIBLE;
    ref.setText(open?"引用内容":preview);
    ref.setCompoundDrawablesRelativeWithIntrinsicBounds(a.ui.icon("quote",a.GREY,14),null,a.ui.icon(open?"down":"right",a.GREY,12),null);
    ref.setCompoundDrawablePadding(a.dp(6));
    ref.setContentDescription((open?"收起引用，":"展开引用，")+ref.getText());
   };
   Ui.click(ref,v->{
    stick=false;
    if(full.length()==0)full.setText(QuotedText.plain(part.quote));
    full.setVisibility(full.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);
    icon.run();
   });
   icon.run();a.add(card,ref,-2,-2);a.add(card,full,-2,-2);a.gap(card,4);a.add(card,t,-2,-2);
  }
  bubble.setBackground(a.bg(a.LIGHT,22));a.pad(bubble,16,11);a.add(row,bubble,-2,-2);
 }
 void renderReceipts(){
  for(PendingMessages.Entry entry:receipts.entries){
   if(!entry.delivered||waiting.containsKey(entry))continue;
   LinearLayout pending=a.box(true);pending.setGravity(Gravity.END);a.pad(pending,8,12);
   if(!entry.original.trim().isEmpty())userBubble(pending,entry.original,-1);
   String label=(entry.attachments>0?entry.attachments+" 个附件 · ":"")+"已送达电脑 · 等待同步";
   TextView info=a.txt(label,12,a.GREY,false);a.pad(info,6,6);a.add(pending,info,-2,-2);
   waiting.put(entry,pending);body.addView(pending,body.indexOfChild(tail));
  }
 }
 void sync(JSONObject page,long before){sync(page,before,stamps(page));}
 void sync(JSONObject page,long before,String[] keys){
  JSONArray messages=page.optJSONArray("messages");
  boolean initial=rows.isEmpty();
  int start=0;
  // Retain every response after the reading anchor. Fetch the older prefix
  // through normal pagination, including when a poll repeats the whole page.
  if(page.has("etag")&&a.screen.equals("chat")&&messages.length()>0){
   if(initial||before!=0){
    int focus=messages.length()-1;
    if(a.ws.target>=0)while(focus>=0&&messages.optJSONObject(focus).optLong("pos")!=a.ws.target)focus--;
    // A missing anchor needs this whole intervening page for continuity.
    start=Math.max(0,focus-(initial?7:13));
    // Keep a short turn and its disclosure together when opening the latest page.
    if(initial&&focus>=0){
     String flow=messages.optJSONObject(focus).optString("flow");
     while(!flow.isEmpty()&&start>0&&focus-start<22&&flow.equals(messages.optJSONObject(start-1).optString("flow")))start--;
    }
   }else{
    while(start<messages.length()&&messages.optJSONObject(start).optLong("pos")<first)start++;
   }
  }
  if(messages.length()>start){
   if(before==0&&!receipts.entries.isEmpty()){
    for(int i=0;i<messages.length();i++){
     JSONObject m=messages.optJSONObject(i);
     if(!m.optBoolean("user"))continue;
     LinearLayout confirmed=waiting.remove(receipts.confirm(m.optLong("pos"),m.optString("text")));
     if(confirmed!=null)body.removeView(confirmed);
    }
   }
   long low=messages.optJSONObject(start).optLong("pos");
   if(initial||low<=first){first=low;earlier.setVisibility(start>0||page.optBoolean("more")?View.VISIBLE:View.GONE);}
  }
  if(a.ws.target>=0)for(int i=start;i<messages.length();i++){
   JSONObject m=messages.optJSONObject(i);
   if(m.optLong("pos")==a.ws.target&&m.optBoolean("progress"))expanded.add(m.optString("flow"));
  }
  for(int i=start;i<messages.length();i++){
   JSONObject m=messages.optJSONObject(i);long key=m.optLong("pos");
   if(m.optBoolean("user"))prompts.add(key);else prompts.remove(key);
   View old=rows.get(key);String stamp=keys[i];if(old!=null&&stamp.equals(old.getTag()))continue;
   if(old instanceof Space&&a.ws.target!=key&&old.getBottom()<scroll.getScrollY()-2*scroll.getHeight()){
    old.setTag(stamp);continue;
   }
   ReplyRow row=bind(m,key,i,stamp);
   // A poll can replace the row just after UP. Keep the disclosure for
   // the same turn/message and fetch fresh details for its current range.
   if(old instanceof ReplyRow&&row.commands!=null){
    ReplyRow prior=(ReplyRow)old;
    if(prior.commands!=null&&prior.commands.expanded&&prior.commands.isShown()&&prior.flow.equals(row.flow)){
     if(row.first>=0)expanded.add(row.flow);
     row.paint();row.commands.setExpanded(true);
    }
   }
   if(!initial&&before==0&&old==null&&!stick&&!rows.isEmpty()&&key>rows.lastKey()&&!row.questionOnly&&!m.optBoolean("user")&&!m.optBoolean("progress")){
    jump.setText("↓"+Math.min(++unseen,99));jump.setTextSize(14);
    if(unseen==1)row.addView(a.txt("────   新消息   ────",12,a.GREEN,true),0);
   }
   if(!initial&&before==0&&old==null&&stick)a.ui.intro(row,0,6);
   if(old!=null){if(anchor==old)anchor=row;body.removeView(old);}
   int index=rows.isEmpty()||key>rows.lastKey()?rows.size():key<rows.firstKey()?0:rows.headMap(key).size();
   body.addView(row,1+index,new LinearLayout.LayoutParams(-1,-2));rows.put(key,row);
  }
  // An older page can supply the first reply and follow-ups for the loaded tail.
  for(View view:rows.values())if(view instanceof ReplyRow){
   ReplyRow r=(ReplyRow)view;
   Long previous=rows.lowerKey(r.pos);
   if(r.first>=0&&(r.pos==r.first||r.pos==r.last||previous!=null&&prompts.contains(previous)))r.paint();
  }
  retainTail();
  firstDraw();
  if(!trimQueued){trimQueued=true;scroll.postDelayed(trim,100);}
  if(before!=0){
   // ChatScroll already anchors the reader. A late page must not undo latest().
   if(loadingWork!=null){
    if(first>=before)cancelWork();else scroll.post(this::loadWork);
   }
   return;
  }
  JSONObject last=messages.optJSONObject(messages.length()-1);
  scheduleRead();finalTurn=page.optString("turn");
  finalReply=last==null||last.optBoolean("user")||last.optBoolean("progress")?-1:last.optLong("pos",-1);
  saved=last==null||last.optBoolean("user")?"":last.optString("text");
  if(!a.phase.equals("inProgress")||(!active.isEmpty()&&!a.turn.equals(active))||saved.equals(partial))hideTail();
  if(!a.phase.equals("inProgress")){generation++;active="";draft=null;}
  follow();
 }
 void select(String s){
  TextView t=a.txt(s,16+a.studio.scale,a.INK,false);t.setTextIsSelectable(true);t.setLineSpacing(a.dp(5),1);a.pad(t,20,16);
  ScrollView v=new ScrollView(a);v.addView(t);
  new Prompt(a).setTitle("选择文本").setView(v).setPositiveButton("完成",null).setNeutralButton("全部复制",(d,i)->a.copyText(s)).show();
 }
 void hideTail(){partial="";liveBody.removeAllViews();tail.setVisibility(View.GONE);}
 void show(Markdown.Draft reply){
  String value=reply.source;
  if(value.equals(partial))return;
  if(value.isEmpty()||value.equals(saved)){hideTail();return;}
  partial=value;tail.setVisibility(View.VISIBLE);
  new Markdown(a,false).incremental(liveBody,reply);
  follow();
 }
 void connect(){
  if("input".equals(a.activity)||a.questions.form!=null){
   generation++;active="";draft=null;hideTail();return;
  }
  if(!a.resumed||!a.phase.equals("inProgress")||a.turn.isEmpty()||a.turn.equals(active)||a.turn.equals(completed))return;
  if(!active.isEmpty()&&!a.turn.equals(active)){draft=null;hideTail();}
  int ticket=++generation;String turn=active=a.turn,id=a.thread;Link link=a.link;
  new Thread(()->{
   StringBuilder buf=new StringBuilder();
   try{
    link.request("/stream",new JSONObject().put("id",id).put("turn",turn),part->{
     if(ticket!=generation||!turn.equals(part.optString("turn"))||!id.equals(part.optString("id",id)))return false;
     if(part.optBoolean("append")&&part.optInt("offset",buf.length())!=buf.length())return false;
     if(android.util.Log.isLoggable("LanStream",android.util.Log.DEBUG))
      android.util.Log.d("LanStream",Integer.toHexString(id.hashCode())+" "+ticket+" "+part.optBoolean("append")+" "+part.optString("text").length()+" "+part.optBoolean("end"));
     if(part.optBoolean("append")&&part.optString("text").isEmpty()&&!part.optBoolean("end"))return true;
     if(!part.optBoolean("append"))buf.setLength(0);
     buf.append(part.optString("text"));String value=buf.toString();
     boolean end=part.optBoolean("end");
     Markdown.Draft next=end&&value.isEmpty()?null:new Markdown.Draft(value);
     a.h.post(()->{
      if(ticket!=generation||a.timeline!=this||!turn.equals(a.turn))return;
      streamFailures=0;
      if(next!=null){draft=next;if(!queued)flush();}
      if(end){completed=turn;a.etag="";a.refresh();}
     });
     return !end;
    });
   }catch(Exception ignored){}
   a.h.post(()->{
    if(ticket!=generation||a.timeline!=this||!turn.equals(a.turn)||!id.equals(a.thread))return;
    if(turn.equals(completed)){active="";return;}
    int delay=(300<<Math.min(4,streamFailures++))+(int)(Math.random()*180);
    a.h.postDelayed(()->{
     if(ticket!=generation||a.timeline!=this)return;
     active="";
     if(a.resumed&&turn.equals(a.turn)&&id.equals(a.thread)){
      a.etag="";a.refresh();connect();
     }
    },delay);
   });
  },"LanReply").start();
 }
}
