package lan.codex.mobile;

import android.content.SharedPreferences;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import static lan.codex.mobile.Main.*;

// Auxiliary pages never borrow the main editor, its selected thread or its active turn.
final class ChatPane {
 final ChatDeck deck;
 final Main a;
 final Link link;
 final SharedPreferences prefs;
 final String id,title;
 final LinearLayout root,history,controls,compose;
 final ScrollView sc;
 final EditText input;
 final TextView state;
 final ImageView send;
 final Runnable poll=this::refresh;
 JSONObject page,form;
 boolean reading,posting,online;
 int epoch,index;
 String signature="",rendered="",answerId="",finished="";
 String[] answers,custom;
 ChatPane(ChatDeck host,JSONObject row){
  deck=host;a=host.a;link=a.link;prefs=a.prefs;id=row.optString("id");title=row.optString("title");
  root=a.box(true);root.setBackgroundColor(WHITE);
  state=a.txt("正在加载…",12,GREY,false);a.pad(state,18,0);a.one(state);a.add(root,state,-1,32);
  sc=new ScrollView(a);history=a.box(true);a.pad(history,16,6);sc.addView(history,-1,-2);a.fill(root,sc);
  controls=a.box(true);root.addView(controls,-1,-2);
  compose=a.box(false);compose.setBackground(a.ui.border(a.ui.panel,a.ui.line,23));a.pad(compose,6,5);
  input=a.input("问问 Codex");input.setInputType(1|131072|524288);input.setMaxLines(4);a.pad(input,10,8);input.setMinHeight(a.dp(42));
  input.setText(prefs.getString("draft"+id,""));input.setSelection(input.length());a.fill(compose,input);
  input.setOnKeyListener((v,k,e)->{
   if(k!=KeyEvent.KEYCODE_ENTER||!e.hasNoModifiers()||e.getDeviceId()==KeyCharacterMap.VIRTUAL_KEYBOARD||
      android.view.inputmethod.BaseInputConnection.getComposingSpanStart(input.getText())>=0)return false;
   if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0)submit();return true;
  });
  send=a.ui.action("send","发送到"+title,21,WHITE,this::submit);send.setBackground(a.ui.touch(INK,22));a.add(compose,send,42,42);
  LinearLayout.LayoutParams lp=a.ui.inset(-2,12,5);lp.bottomMargin=a.dp(12);root.addView(compose,lp);
  enable(false);
 }
 boolean current(){return a.link==link&&a.prefs==prefs&&deck.panes.get(id)==this&&deck.active()&&
   Workspace.current(a)==prefs&&root.isShown()&&a.resumed&&!a.ws.locked;}
 void save(){
  if(form==null)prefs.edit().putString("draft"+id,input.getText().toString()).apply();
  else custom[index]=input.getText().toString();
 }
 void stop(){epoch++;reading=false;online=false;a.h.removeCallbacks(poll);save();enable(false);}
 void schedule(long ms){a.h.removeCallbacks(poll);a.h.postDelayed(poll,ms);}
 void enable(boolean ok){controls.setAlpha(ok?1f:.55f);send.setEnabled(ok);send.setAlpha(ok?1:.32f);}
 boolean allowed(){
  return current()&&online&&!posting&&page!=null&&ChatTabs.writable(id,page.optString("id",id),
   page.optBoolean("live"),page.optBoolean("readonly"),page.optString("turn"),page.optString("activity"));
 }
 void refresh(){
  if(!current()||posting||reading)return;
  reading=true;int rev=epoch;String tag=rendered;
  a.reads.execute(()->{
   JSONObject data=null;
   try{data=link.post("/history",Workspace.obj("id",id,"before",0,"etag","","messageTag",tag,"reading",false));}catch(Exception ignored){}
   JSONObject snapshot=data;
   a.h.post(()->{
    if(rev!=epoch)return;reading=false;if(!current())return;
    if(snapshot==null||!id.equals(snapshot.optString("id",id))){
     online=false;enable(false);state.setText("连接中断 · 等待重新核对");
     history.removeAllViews();rendered="";controls.removeAllViews();signature="";schedule(4500);return;
    }
    page=snapshot;online=true;update();schedule("running".equals(page.optString("activity"))?2000:4500);
   });
  });
 }
 void update(){
  String activity=page.optString("activity"),turn=page.optString("turn");
  String hint="approval".equals(activity)?"待审批":"input".equals(activity)?"待回复":"running".equals(activity)?"执行中":"已连接";
  state.setText(page.optString("project")+"   ·   "+(page.optBoolean("readonly")?"只读":!page.optBoolean("live")?"状态待确认":hint));
  state.setTextColor(a.color(activity));
  JSONArray msgs=page.optJSONArray("messages");
  String stamp=page.optString("messageTag");if(stamp.isEmpty())stamp=page.optString("etag");
  if(msgs!=null&&(stamp.isEmpty()||!stamp.equals(rendered))){
   boolean follow=history.getHeight()-sc.getScrollY()-sc.getHeight()<a.dp(60);
   history.removeAllViews();rendered=stamp;
   for(int i=Math.max(0,msgs.length()-32);i<msgs.length();i++){
    JSONObject m=msgs.optJSONObject(i);if(m==null||m.optBoolean("questionOnly"))continue;
    String text=m.optString("text");if(m.optJSONArray("files")!=null){
     if(m.optBoolean("user"))a.media.attach(history,m,true,null,new ArrayList<>(),-1,id);
     a.media.attach(history,m,false,null,new ArrayList<>(),-1,id);
    }
    if(text.isEmpty())continue;
    if(m.optBoolean("user")){
     TextView t=a.txt(text,15,INK,true);t.setBackground(a.bg(LIGHT,21));a.pad(t,14,10);
     LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.gravity=Gravity.END;lp.leftMargin=a.dp(36);history.addView(t,lp);
    }else{
     LinearLayout item=a.box(true);new Markdown(a,m.optBoolean("progress")).render(item,text);history.addView(item,-1,-2);
    }
    a.gap(history,18);
   }
   if(follow)sc.post(()->sc.scrollTo(0,history.getHeight()));
  }
  JSONObject f=page.optJSONObject("form");JSONArray reviews=page.optJSONArray("reviews");
  String key=activity+"|"+turn+"|"+f+"|"+reviews+"|"+page.optBoolean("canReview")+"|"+allowed();
  if(!signature.equals(key)){
   signature=key;controls.removeAllViews();
   boolean question="input".equals(activity)&&f!=null&&turn.equals(f.optString("turn"))&&!turn.isEmpty()&&
    !f.optString("key").isEmpty()&&f.optJSONArray("questions")!=null&&f.optJSONArray("questions").length()>0;
   String next=question?turn+"/"+f.optString("key"):"";
   if(!next.equals(answerId)){
    save();answerId=next;form=question?f:null;input.setHint("问问 Codex");index=0;
    if(question){
     int size=f.optJSONArray("questions").length();answers=new String[size];custom=new String[size];Arrays.fill(custom,"");
    }
    input.setText(question?"":prefs.getString("draft"+id,""));input.setSelection(input.length());
   }
   compose.setVisibility("approval".equals(activity)||"input".equals(activity)?View.GONE:View.VISIBLE);
   if(allowed()&&"approval".equals(activity)&&page.optBoolean("canReview")&&reviews!=null&&reviews.length()>0)review(reviews,0);
   else if(question&&allowed())question();
   else if(compose.getVisibility()==View.GONE)note("请进入完整会话核对请求");
  }
  enable(allowed()&&(form!=null||"idle".equals(activity)));
 }
 void note(String text){TextView t=a.txt(text,14,GREY,false);a.pad(t,16,12);controls.addView(t);}
 LinearLayout card(String label,int color){
  controls.removeAllViews();LinearLayout box=a.box(true);box.setBackground(a.ui.border(a.ui.panel,a.ui.line,18));a.pad(box,12,10);
  ScrollView v=new ScrollView(a){
   protected void onMeasure(int w,int h){super.onMeasure(w,MeasureSpec.makeMeasureSpec(Math.max(a.dp(110),root.getHeight()/2),MeasureSpec.AT_MOST));}
  };
  v.addView(box,-1,-2);controls.addView(v,a.ui.inset(-2,12,6));box.addView(a.txt(label,13,color,true));a.gap(box,6);return box;
 }
 void review(JSONArray rows,int i){
  JSONObject r=rows.optJSONObject(i);if(r==null||!allowed())return;
  LinearLayout box=card("待审批  "+(i+1)+" / "+rows.length(),a.AMBER);
  JSONArray parts=r.optJSONArray("parts");
  for(int j=0;parts!=null&&j<parts.length();j++){
   JSONObject p=parts.optJSONObject(j);if(p==null)continue;
   box.addView(a.txt(p.optString("name"),12,GREY,true));box.addView(a.txt(p.optString("value"),14,INK,false));a.gap(box,5);
  }
  if(rows.length()>1)a.add(box,a.button("下一项",0,a.BLUE,()->{if(box.isShown())review(rows,(i+1)%rows.length());}),-1,42);
  LinearLayout line=a.box(false);a.add(box,line,-1,48);
  if(r.optBoolean("session")){
   TextView session=a.button("本会话允许",a.ui.soft,INK,()->decision(box,"approval",r,"/decision",Workspace.obj("choice","acceptForSession")));
   session.setFilterTouchesWhenObscured(true);a.add(box,session,-1,46);
  }
  for(boolean yes:new boolean[]{false,true}){
   TextView b=a.button(yes?("permissions".equals(r.optString("kind"))?"允许本轮":"允许一次"):"拒绝",yes?INK:a.ui.shade(a.ui.danger),yes?WHITE:a.ui.danger,
    ()->decision(box,"approval",r,"/decision",Workspace.obj("choice",yes?"accept":"decline")));
   b.setEnabled(r.optBoolean(yes?"allow":"deny")&&(!yes||parts!=null&&parts.length()>0));b.setFilterTouchesWhenObscured(true);
   if(!b.isEnabled())b.setAlpha(.38f);line.addView(b,new LinearLayout.LayoutParams(0,-1,1));if(!yes)a.space(line,9);
  }
 }
 void question(){
  JSONArray rows=form.optJSONArray("questions");JSONObject q=rows.optJSONObject(index);
  LinearLayout box=card("待回复  "+(index+1)+" / "+rows.length(),a.BLUE);
  if(index>0)a.add(box,a.button("上一题",0,a.BLUE,()->{save();index--;question();}),-1,40);
  box.addView(a.txt(q.optString("title"),15,INK,true));JSONArray opts=q.optJSONArray("options");
  for(int i=0;opts!=null&&i<opts.length();i++){
   JSONObject o=opts.optJSONObject(i);String s=o.optString("label"),desc=o.optString("description");
   TextView t=a.button(s+(desc.isEmpty()?"":"\n"+desc),LIGHT,INK,()->answer(box,s));
   t.setTextSize(14);t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);a.pad(t,12,8);t.setMinimumHeight(a.dp(46));
   t.setFilterTouchesWhenObscured(true);a.gap(box,6);a.add(box,t,-1,-2);
  }
  compose.setVisibility(q.optBoolean("custom")?View.VISIBLE:View.GONE);input.setHint("输入回答");input.setText(custom[index]);
 }
 void answer(View box,String s){
  if(!allowed()||form==null||box==null||!box.isShown()||s.trim().isEmpty()||s.length()>8000)return;
  save();answers[index]=s;
  if(index+1<answers.length){index++;question();return;}
  decision(box,"input",form,"/answer",Workspace.obj("answers",new JSONArray(Arrays.asList(answers))));
 }
 void decision(View box,String kind,JSONObject r,String route,JSONObject body){
  String key=r.optString("key"),turn=r.optString("turn");
  if(!allowed()||!box.isShown()||!ChatTabs.matches(page.optString("turn"),kind,page.optString("activity"),turn,key)||
    finished.equals(turn+"/"+key))return;
  if(kind.equals("approval")){
   JSONArray pending=page.optJSONArray("reviews");boolean found=false;
   for(int i=0;pending!=null&&i<pending.length();i++){
    JSONObject live=pending.optJSONObject(i);
    if(live!=null&&key.equals(live.optString("key"))&&turn.equals(live.optString("turn"))&&
      live.optBoolean("acceptForSession".equals(body.optString("choice"))?"session":"accept".equals(body.optString("choice"))?"allow":"deny"))found=true;
   }
   if(!found||!page.optBoolean("canReview"))return;
  }else if(!answerId.equals(turn+"/"+key))return;
  try{body.put("id",id).put("key",key).put("turn",turn);}catch(JSONException bad){return;}
  begin();a.io.execute(()->{
   boolean done=false;try{done=link.post(route,body).optBoolean("resolved");}catch(Exception ignored){}
   boolean ok=done;a.h.post(()->{if(ok)finished=turn+"/"+key;end(ok?"已提交":"请核对请求状态");});
  });
 }
 void begin(){posting=true;epoch++;reading=false;enable(false);state.setText("正在提交…");}
 void end(String text){
  posting=false;online=false;signature="";
  if(current()){a.toast(title+" · "+text);schedule(0);}
 }
 void submit(){
  if(!allowed()||!compose.isShown())return;
  String s=input.getText().toString();
  if(form!=null){answer(controls.getChildAt(0),s);return;}
  if(!"idle".equals(page.optString("activity"))||s.trim().isEmpty()||s.length()>32000)return;
  if(ProjectGuard.warn(id,page.optString("projectKey"),prefs.getBoolean("quiet:"+id,false),prefs.getLong("warned:"+id,0),System.currentTimeMillis(),s)){
   a.toast("请进入完整会话确认项目归属");return;
  }
  if(prefs.contains("check:"+id)){a.delivery.scan();a.toast("上一条消息正在核对");return;}
  String request=UUID.randomUUID().toString();
  JSONObject body=Workspace.obj("id",id,"text",s,"turn",page.optString("turn"),"status",page.optString("status"),"request",request);
  String ticket=Workspace.obj("body",body,"request",request,"title",title,"draftHash",SendRecovery.digest(s),"outgoingHash",SendRecovery.digest(s),"at",System.currentTimeMillis()).toString();
  save();begin();DeliveryRetry.active.add(request);
  a.io.execute(()->{
   JSONObject response=null;
   try{
    synchronized(QuickRecovery.class){
     if(prefs.contains("check:"+id)||!prefs.edit().putString("check:"+id,ticket).commit())throw new java.io.IOException();
    }
    response=link.post("/send",body);
   }catch(Exception ignored){}
   JSONObject result=response;
   a.h.post(()->{
    DeliveryRetry.active.remove(request);
    if(a.link!=link||prefs!=a.prefs||a.isDestroyed())return;
    boolean ok=result!=null&&!result.optString("turn").isEmpty()&&ticket.equals(prefs.getString("check:"+id,""));
    if(ok)a.delivery.settle(id,Workspace.obj("draftHash",SendRecovery.digest(s),"outgoingHash",SendRecovery.digest(s)),Workspace.obj("state","delivered","turn",result.optString("turn")));
    else a.delivery.scan();
    end(ok?"已发送":"正在核对投递");
   });
  });
 }
}
