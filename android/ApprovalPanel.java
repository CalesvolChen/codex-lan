package lan.codex.mobile;

import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import org.json.*;

final class ApprovalPanel {
 final Main a;
 final LinearLayout banner,content;
 final ScrollView sc;
 JSONArray requests=new JSONArray();
 boolean sending;
 String fingerprint="",resolved="";
 int index;
 ApprovalPanel(Main main){
  a=main;banner=a.box(true);banner.setBackground(a.ui.border(a.ui.panel,a.ui.line,18));
  banner.setVisibility(View.GONE);
  sc=new ScrollView(a){
   @Override protected void onMeasure(int width,int height){
    int limit=Math.round(MeasureSpec.getSize(height)*.54f);
    if(limit>0)height=MeasureSpec.makeMeasureSpec(limit,MeasureSpec.AT_MOST);
    super.onMeasure(width,height);
   }
  };
  content=a.box(true);a.pad(content,14,10);sc.addView(content,-1,-2);a.add(banner,sc,-1,-2);
  LinearLayout.LayoutParams lp=a.ui.inset(-2,12,4);lp.bottomMargin=a.dp(12);a.root.addView(banner,lp);
 }
 void unavailable(){requests=new JSONArray();fingerprint="";banner.setVisibility(View.GONE);}
 void update(JSONObject data){
  JSONArray list=data.optJSONArray("reviews");if(list==null)list=new JSONArray();
  String fp=list.toString()+data.optBoolean("canReview")+data.optString("activity");
  if(fp.equals(fingerprint))return;
  fingerprint=fp;requests=new JSONArray();index=0;
  if(data.optBoolean("canReview"))for(int i=0;i<list.length();i++){
   JSONObject r=list.optJSONObject(i);
   if(r!=null&&!resolved.equals(r.optString("key")))requests.put(r);
  }
  if(requests.length()==0){
   if(!"approval".equals(data.optString("activity"))||list.length()>0&&data.optBoolean("canReview")){
    banner.setVisibility(View.GONE);return;
   }
   content.removeAllViews();
   content.addView(a.txt(data.optBoolean("canReview")?"请在电脑查看此类请求":"此设备未获审批权限，请在电脑处理",14,a.AMBER,true));
   banner.setVisibility(View.VISIBLE);return;
  }
  a.hide();banner.setVisibility(View.VISIBLE);show(0);
 }
 String kind(JSONObject r){
  switch(r.optString("kind")){
   case "commandExecution":return "执行命令";
   case "fileChange":return "修改文件";
   default:return "请求权限";
  }
 }
 void show(int i){
  if(i<0||i>=requests.length())return;
  index=i;content.removeAllViews();sc.scrollTo(0,0);
  JSONObject r=requests.optJSONObject(i);
  LinearLayout head=a.box(false);
  TextView title=a.txt("待审批 · "+kind(r),14,a.AMBER,true);
  a.ui.lead(title,"approval",a.AMBER,17,6);a.fill(head,title);
  if(requests.length()>1){
   ImageView back=a.ui.action("back","上一项",16,a.GREY,()->show(i-1));
   ImageView next=a.ui.action("right","下一项",16,a.GREY,()->show(i+1));
   back.setEnabled(i>0&&!sending);next.setEnabled(i+1<requests.length()&&!sending);
   a.add(head,back,40,40);head.addView(a.txt((i+1)+" / "+requests.length(),13,a.GREY,false));a.add(head,next,40,40);
  }
  a.add(content,head,-1,requests.length()>1?40:28);
  JSONArray parts=r.optJSONArray("parts");
  for(int j=0;parts!=null&&j<parts.length();j++){
   JSONObject p=parts.optJSONObject(j);a.gap(content,6);
   content.addView(a.txt(p.optString("name"),12,a.GREY,true));a.gap(content,3);
   TextView value=a.txt(p.optString("value"),14,a.INK,false);value.setTextIsSelectable(true);
   if(!p.optString("name").equals("请求原因")){
    value.setTypeface(Typeface.MONOSPACE);value.setBackground(a.bg(a.LIGHT,10));a.pad(value,10,7);
   }
   a.add(content,value,-1,-2);
  }
  a.gap(content,8);
  content.addView(a.txt(r.optBoolean("allow")?r.optString("scope"):"详情不完整或不支持单次允许，请在电脑核对。",13,a.AMBER,true));
  a.gap(content,8);
  LinearLayout actions=a.box(false);
  for(String choice:new String[]{"decline","accept"}){
   boolean yes=choice.equals("accept");
   String text=yes?("permissions".equals(r.optString("kind"))?"允许本轮":"允许一次"):"拒绝";
   TextView b=a.button(text,yes?a.INK:a.ui.shade(a.ui.danger),yes?a.WHITE:a.ui.danger,()->submit(r,choice));
   b.setEnabled(!sending&&r.optBoolean(yes?"allow":"deny"));if(!b.isEnabled())b.setAlpha(.35f);
   b.setFilterTouchesWhenObscured(true);b.setMinimumHeight(a.dp(46));a.fill(actions,b);if(!yes)a.space(actions,10);
  }
  a.add(content,actions,-1,48);
 }
 void submit(JSONObject r,String choice){
  if(sending||!a.resumed||a.ws.locked||!banner.isShown()||requests.optJSONObject(index)!=r||a.approvals!=this)return;
  if(!r.optBoolean("accept".equals(choice)?"allow":"deny"))return;
  sending=true;String id=a.thread;Link link=a.link;
  banner.setAlpha(.55f);
  a.io.execute(()->{
   String result;boolean done=false;
   try{
    JSONObject response=link.post("/decision",new JSONObject().put("id",id).put("turn",r.getString("turn")).put("key",r.getString("key")).put("choice",choice));
    done=response.getBoolean("resolved");
    result=done?(choice.equals("accept")?"已提交允许":"已提交拒绝"):"请刷新确认处理结果";
   }catch(Exception e){
    result="HTTP409".equals(e.getMessage())?"请求已变化或已处理，请重新查看":"未能确认审批结果，请先核对电脑端";
   }
   String msg=result;boolean success=done;
   a.h.post(()->{
    sending=false;if(a.approvals!=this)return;banner.setAlpha(1);
    if(success)resolved=r.optString("key");
    if(success&&requests.optJSONObject(index)==r)unavailable();
    else if(requests.length()>0)show(index);
    a.composer.state();
    a.etag="";a.toast(msg);a.refresh();
   });
  });
 }
}
