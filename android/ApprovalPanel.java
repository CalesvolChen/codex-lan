package lan.codex.mobile;

import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import org.json.*;

final class ApprovalPanel {
 final Main a;
 final LinearLayout banner,head,content,actions;
 final ScrollView sc;
 JSONArray requests=new JSONArray();
 boolean sending;
 String fingerprint="",resolved="";
 int index;
 ApprovalPanel(Main main){
  a=main;banner=a.box(true);banner.setBackground(a.ui.border(a.ui.panel,a.ui.line,18));
  banner.setVisibility(View.GONE);
  a.pad(banner,12,10);
  head=a.box(false);a.add(banner,head,-1,-2);
  sc=new ScrollView(a){
   @Override protected void onMeasure(int width,int height){
    int limit=Math.round(MeasureSpec.getSize(height)*.36f);
    if(limit>0)height=MeasureSpec.makeMeasureSpec(limit,MeasureSpec.AT_MOST);
    super.onMeasure(width,height);
   }
  };
  content=a.box(true);sc.addView(content,-1,-2);a.add(banner,sc,-1,-2);
  actions=a.box(false);a.add(banner,actions,-1,-2);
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
   head.removeAllViews();actions.removeAllViews();actions.setVisibility(View.GONE);content.removeAllViews();sc.scrollTo(0,0);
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
  head.removeAllViews();actions.removeAllViews();
  String count=requests.length()>1?"  "+(i+1)+" / "+requests.length():"";
  TextView title=a.txt("待审批"+count,13,a.AMBER,true);
  title.setMinimumHeight(a.dp(24));title.setGravity(Gravity.CENTER_VERTICAL);a.fill(head,title);
  if(requests.length()>1){
   ImageView back=a.ui.action("back","上一项",16,a.GREY,()->show(i-1));
   ImageView next=a.ui.action("right","下一项",16,a.GREY,()->show(i+1));
   back.setEnabled(i>0&&!sending);next.setEnabled(i+1<requests.length()&&!sending);
   a.add(head,back,44,44);a.add(head,next,44,44);
  }
  JSONArray parts=r.optJSONArray("parts");
  String reason="";
  boolean details=false;
  for(int j=0;parts!=null&&j<parts.length();j++){
   JSONObject part=parts.optJSONObject(j);
   if("请求原因".equals(part.optString("name")))reason=part.optString("value").trim();
   else details=true;
  }
  if(reason.isEmpty())reason="当前会话想要"+kind(r)+"，请先核对"+(details?"详情。":"电脑端的请求。");
  TextView question=a.txt(reason,15,a.INK,true);
  a.pad(question,0,5);a.add(content,question,-1,-2);
  if(!r.has("form")&&!r.optBoolean("allow")&&!r.optBoolean("session")){
   a.add(content,a.txt("无法在此设备允许，请在电脑核对。",13,a.AMBER,true),-1,-2);
  }
  if(details){
   LinearLayout extra=a.box(true);
   extra.setVisibility(View.GONE);
   TextView toggle=a.txt("查看详情",13,a.BLUE,true);
   toggle.setGravity(Gravity.CENTER_VERTICAL);toggle.setMinimumHeight(a.dp(40));
   a.ui.trail(toggle,"right",a.BLUE,16);
   toggle.setFocusable(true);
   Ui.click(toggle,v->{
    boolean open=extra.getVisibility()!=View.VISIBLE;
    if(open&&extra.getChildCount()==0)fillDetails(extra,parts);
    extra.setVisibility(open?View.VISIBLE:View.GONE);
    toggle.setText(open?"收起详情":"查看详情");
    a.ui.trail(toggle,open?"down":"right",a.BLUE,16);
    if(!open)sc.scrollTo(0,0);
   });
   a.add(content,toggle,-1,-2);a.add(content,extra,-1,-2);
  }
  actions.setVisibility(View.VISIBLE);actions.setPadding(0,a.dp(6),0,0);
  if(r.optBoolean("session")){
   TextView session=a.button("本会话允许",a.ui.soft,a.INK,()->submit(r,"acceptForSession"));
   session.setEnabled(!sending);session.setFilterTouchesWhenObscured(true);
   a.add(content,session,-1,46);
  }
  JSONArray form=r.optJSONArray("form");
  java.util.ArrayList<View> fields=new java.util.ArrayList<>();
  if(form!=null)for(int j=0;j<form.length();j++){
   JSONObject f=form.optJSONObject(j);
   String label=f.optString("title",f.optString("key"));
   a.add(content,a.txt(label+(f.optBoolean("required")?" · 必填":""),14,a.INK,true),-1,-2);
   if(!f.optString("description").isEmpty())a.add(content,a.txt(f.optString("description"),13,a.GREY,false),-1,-2);
   JSONArray options=f.optJSONArray("enum");
   String type=f.optString("type");
   View input;
   if(options!=null||type.equals("boolean")){
    java.util.ArrayList<String> names=new java.util.ArrayList<>();names.add("未选择");
    if(options!=null)for(int k=0;k<options.length();k++)names.add(options.optString(k));
    else{names.add("是");names.add("否");}
    Spinner picker=new Spinner(a);
    picker.setAdapter(new ArrayAdapter<String>(a,android.R.layout.simple_spinner_dropdown_item,names));
    input=picker;
   }else{
    EditText edit=a.input(type.equals("integer")?"整数":type.equals("number")?"数值":"请输入");
    edit.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    input=edit;
   }
   input.setFilterTouchesWhenObscured(true);fields.add(input);a.add(content,input,-1,50);
  }
  for(String choice:new String[]{"decline","accept"}){
   if(form!=null&&choice.equals("accept")){
    TextView send=a.button("核对并提交",a.INK,a.WHITE,()->reviewForm(r,form,fields));
    send.setFilterTouchesWhenObscured(true);send.setEnabled(!sending);a.fill(actions,send);continue;
   }
   if(choice.equals("accept")&&!r.optBoolean("allow")&&r.optBoolean("session"))continue;
   boolean yes=choice.equals("accept");
   String text=yes?("permissions".equals(r.optString("kind"))?"允许本轮":"允许一次"):"拒绝";
   TextView b=a.button(text,yes?a.INK:a.ui.shade(a.ui.danger),yes?a.WHITE:a.ui.danger,()->submit(r,choice));
   b.setEnabled(!sending&&r.optBoolean(yes?"allow":"deny"));if(!b.isEnabled())b.setAlpha(.35f);
   b.setFilterTouchesWhenObscured(true);b.setMinimumHeight(a.dp(46));a.fill(actions,b);if(!yes)a.space(actions,10);
  }
 }
 void fillDetails(LinearLayout extra,JSONArray parts){
  for(int j=0;j<parts.length();j++){
   JSONObject part=parts.optJSONObject(j);
   String name=part.optString("name");
   if("请求原因".equals(name))continue;
   extra.addView(a.txt(name,12,a.GREY,true));a.gap(extra,3);
   TextView value=a.txt(part.optString("value"),13,a.INK,false);
   value.setTextIsSelectable(true);value.setTypeface(Typeface.MONOSPACE);
   value.setBackground(a.bg(a.LIGHT,10));a.pad(value,10,7);
   a.add(extra,value,-1,-2);a.gap(extra,6);
  }
 }
 void reviewForm(JSONObject r,JSONArray form,java.util.List<View> fields){
  JSONObject result=new JSONObject();StringBuilder summary=new StringBuilder();
  for(int j=0;j<form.length();j++){
   JSONObject f=form.optJSONObject(j);String key=f.optString("key"),type=f.optString("type");
   View input=fields.get(j);Object value=null;
   try{
    if(input instanceof Spinner){
     int pos=((Spinner)input).getSelectedItemPosition();
     if(pos>0)value=type.equals("boolean")?Boolean.valueOf(pos==1):f.getJSONArray("enum").getString(pos-1);
    }else{
     String text=((EditText)input).getText().toString();
     if(!text.trim().isEmpty()){
      if(type.equals("integer"))value=Long.valueOf(text.trim());
      else if(type.equals("number"))value=Double.valueOf(text.trim());
      else value=text;
     }
    }
    if(value==null&&f.optBoolean("required"))throw new IllegalArgumentException();
    if(value!=null)result.put(key,value);
    summary.append(key).append("  ").append(value==null?"未填写":value).append("\n");
   }catch(Exception e){a.toast("请检查 "+key);input.requestFocus();return;}
  }
  a.ws.confirm("确认向当前请求提交以下回答？\n"+summary,()->submit(r,"submit",result));
 }
 void submit(JSONObject r,String choice){submit(r,choice,null);}
 void submit(JSONObject r,String choice,JSONObject values){
  if(sending||!a.resumed||a.ws.locked||!banner.isShown()||requests.optJSONObject(index)!=r||a.approvals!=this)return;
  if("submit".equals(choice)?!r.has("form"):!r.optBoolean("acceptForSession".equals(choice)?"session":"accept".equals(choice)?"allow":"deny"))return;
  sending=true;String id=a.thread;Link link=a.link;
  banner.setAlpha(.55f);
  a.io.execute(()->{
   String result;boolean done=false;
   try{
    JSONObject response=link.post("/decision",new JSONObject().put("id",id).put("turn",r.getString("turn")).put("key",r.getString("key")).put("choice",choice).put("values",values));
    done=response.getBoolean("resolved");
    result=done?("submit".equals(choice)?"已提交回答":!choice.equals("decline")?"已提交允许":"已提交拒绝"):"请刷新确认处理结果";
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
