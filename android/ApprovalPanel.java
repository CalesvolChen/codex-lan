package lan.codex.mobile;

import android.app.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import org.json.*;

final class ApprovalPanel {
 final Main a;
 final LinearLayout banner;
 JSONArray requests=new JSONArray();
 Dialog sheet;
 boolean sending;
 String fingerprint="";
 int index;
 ApprovalPanel(Main main){
  a=main; banner=a.box(false);a.pad(banner,15,10);
  banner.setBackground(a.bg(a.ui.shade(a.AMBER),18));banner.setVisibility(View.GONE);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(a.dp(12),a.dp(4),a.dp(12),a.dp(4));
  a.root.addView(banner,lp);
 }
 void close(){if(sheet!=null){sheet.dismiss();sheet=null;}}
 void unavailable(){close();requests=new JSONArray();fingerprint="";banner.setVisibility(View.GONE);}
 void update(JSONObject data){
  JSONArray list=data.optJSONArray("reviews");if(list==null)list=new JSONArray();
  String fp=list.toString()+data.optBoolean("canReview")+data.optString("activity");
  if(fp.equals(fingerprint))return;
  close();requests=list;fingerprint=fp;index=0;banner.removeAllViews();
  if(!"approval".equals(data.optString("activity"))&&list.length()==0){banner.setVisibility(View.GONE);return;}
  banner.setVisibility(View.VISIBLE);
  a.add(banner,a.ui.glyph("approval",a.AMBER,20),20,20);a.space(banner,10);
  LinearLayout title=a.box(true);a.fill(banner,title);
  title.addView(a.txt(list.length()>0?"待审批 · "+list.length()+" 项":"需要审批",15,a.AMBER,true));
  title.addView(a.txt(list.length()>0?kind(list.optJSONObject(0)):data.optBoolean("canReview")?"请在电脑查看此类请求":"此设备未获审批权限",13,a.GREY,false));
  if(list.length()>0){
   TextView view=a.button("查看",a.INK,a.WHITE,()->show(0));view.setFilterTouchesWhenObscured(true);a.add(banner,view,74,42);
   banner.setOnClickListener(v->show(0));
  }else banner.setOnClickListener(null);
 }
 String kind(JSONObject r){
  switch(r.optString("kind")){
   case "commandExecution":return "执行命令";
   case "fileChange":return "修改文件";
   default:return "请求权限";
  }
 }
 void show(int i){
  if(i<0||i>=requests.length()||sending||!a.resumed)return;
  a.hide();close();index=i;
  JSONObject r=requests.optJSONObject(i);
  sheet=new Dialog(a,a.dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  LinearLayout layout=a.box(true);layout.setBackgroundColor(a.WHITE);a.pad(layout,20,20);
  LinearLayout header=a.box(false);
  a.fill(header,a.txt("审批请求   "+(i+1)+" / "+requests.length(),16,a.INK,true));
  ImageView x=a.ui.action("clear","稍后处理",20,a.GREY,this::close);a.add(header,x,40,40);
  a.add(layout,header,-1,50);
  ScrollView sc=new ScrollView(a);LinearLayout content=a.box(true);sc.addView(content);a.fill(layout,sc);
  a.gap(content,12);content.addView(a.ui.heading(kind(r),22));a.gap(content,8);
  content.addView(a.txt(a.projectName+"  /  "+a.title,14,a.GREY,false));
  JSONArray parts=r.optJSONArray("parts");
  for(int j=0;parts!=null&&j<parts.length();j++){
   JSONObject p=parts.optJSONObject(j);a.gap(content,18);
   content.addView(a.txt(p.optString("name"),13,a.GREY,true));a.gap(content,6);
   TextView value=a.txt(p.optString("value"),15,a.INK,false);value.setTextIsSelectable(true);
   if(!p.optString("name").equals("请求原因")){
    value.setTypeface(Typeface.MONOSPACE);value.setBackground(a.bg(a.LIGHT,14));a.pad(value,13,13);
   }
   a.add(content,value,-1,-2);
  }
  a.gap(content,18);content.addView(a.txt("仅处理你了解的请求。请核对命令及其作用范围。",13,a.GREY,false));a.gap(content,12);
  if(requests.length()>1){
   LinearLayout nav=a.box(false);a.fill(nav,a.button("上一项",a.WHITE,i>0?a.GREEN:a.GREY,()->show(i-1)));
   a.fill(nav,a.button("下一项",a.WHITE,i+1<requests.length()?a.GREEN:a.GREY,()->show(i+1)));
   a.add(layout,nav,-1,44);
  }
  a.line(layout);a.gap(layout,12);
  layout.addView(a.txt(r.optBoolean("allow")?r.optString("scope"):"详情不完整或不支持单次允许，请在电脑核对。",14,a.AMBER,true));a.gap(layout,12);
  LinearLayout actions=a.box(false);
  for(String choice:new String[]{"decline","accept"}){
   boolean yes=choice.equals("accept");
   TextView b=a.button(yes?("permissions".equals(r.optString("kind"))?"允许本轮":"允许一次"):"拒绝",yes?a.INK:a.ui.shade(a.ui.danger),yes?a.WHITE:a.ui.danger,()->submit(r,choice));
   b.setEnabled(r.optBoolean(yes?"allow":"deny"));if(!b.isEnabled())b.setAlpha(.35f);
   b.setFilterTouchesWhenObscured(true);b.setMinimumHeight(a.dp(50));a.fill(actions,b);if(!yes)a.space(actions,12);
  }
  a.add(layout,actions,-1,54);sheet.setContentView(layout);Window w=sheet.getWindow();
  w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  sheet.show();w.setLayout(-1,(int)(a.root.getHeight()*.9));w.setGravity(Gravity.BOTTOM);
 }
 void submit(JSONObject r,String choice){
  if(sending||!a.resumed||requests.optJSONObject(index)!=r||a.approvals!=this)return;
  sending=true;close();String id=a.thread;Link link=a.link;
  banner.setAlpha(.5f);
  a.io.execute(()->{
   String result;
   try{
    JSONObject response=link.post("/decision",new JSONObject().put("id",id).put("turn",r.getString("turn")).put("key",r.getString("key")).put("choice",choice));
    result=response.getBoolean("resolved")?(choice.equals("accept")?"已提交允许":"已提交拒绝"):"请刷新确认处理结果";
   }catch(Exception e){
    result="HTTP409".equals(e.getMessage())?"请求已变化或已处理，请重新查看":"未能确认审批结果，请先核对电脑端";
   }
   String msg=result;
   a.h.post(()->{sending=false;if(a.approvals!=this)return;unavailable();banner.setAlpha(1);a.etag="";a.toast(msg);a.refresh();});
  });
 }
}
