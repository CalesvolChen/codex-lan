package lan.codex.mobile;
import android.app.*;
import android.view.*;
import android.view.inputmethod.*;
import android.text.*;
import android.widget.*;
import org.json.*;
import java.util.*;

final class QuestionPanel {
 final Main a;
 final LinearLayout banner;
 JSONObject form;
 JSONArray rows;
 String[] answers,custom;
 boolean[] editing;
 Dialog sheet;
 int index;
 boolean posting;
 String finished="";
 QuestionPanel(Main a){
  this.a=a;banner=a.box(false);a.pad(banner,15,10);banner.setBackground(a.bg(a.ui.shade(a.BLUE),18));
  banner.setVisibility(View.GONE);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
  lp.setMargins(a.dp(12),a.dp(4),a.dp(12),a.dp(4));a.root.addView(banner,lp);
 }
 void close(){if(sheet!=null){sheet.dismiss();sheet=null;}}
 void unavailable(){close();banner.setVisibility(View.GONE);}
 void update(JSONObject data){
  JSONObject f=data.optJSONObject("form");
  if(f==null||finished.equals(f.optString("key"))){
   unavailable();form=null;return;
  }
  banner.setVisibility(View.VISIBLE);
  if(form!=null&&form.optString("key").equals(f.optString("key")))return;
  close();form=f;rows=f.optJSONArray("questions");index=0;
  answers=new String[rows.length()];custom=new String[rows.length()];editing=new boolean[rows.length()];
  Arrays.fill(answers,"");Arrays.fill(custom,"");
  banner.removeAllViews();
  LinearLayout text=a.box(true);a.fill(banner,text);
  text.addView(a.txt("需要你回复  ·  "+rows.length()+" 个问题",15,a.BLUE,true));
  TextView first=a.txt(rows.optJSONObject(0).optString("title"),13,a.GREY,false);a.one(first);text.addView(first);
  a.space(banner,10);a.add(banner,a.button("回答",a.INK,a.WHITE,this::open),74,42);
  banner.setOnClickListener(v->open());
 }
 void open(){
  if(form==null||posting||!a.resumed||banner.getVisibility()!=View.VISIBLE)return;
  a.hide();close();
  sheet=new Dialog(a,a.dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  LinearLayout layout=a.box(true);layout.setBackgroundColor(a.WHITE);a.pad(layout,20,16);
  LinearLayout head=a.box(false);a.fill(head,a.txt("回复 Codex    "+(index+1)+" / "+rows.length(),16,a.INK,true));
  ImageView x=a.ui.action("clear","稍后回答",20,a.GREY,this::close);a.add(head,x,40,40);a.add(layout,head,-1,48);
  TextView context=a.txt(a.projectName+"  /  "+a.title,13,a.GREY,false);a.one(context);layout.addView(context);
  ScrollView sc=new ScrollView(a);LinearLayout content=a.box(true);sc.addView(content);a.fill(layout,sc);
  JSONObject q=rows.optJSONObject(index);int i=index;JSONArray options=q.optJSONArray("options");
  a.gap(content,22);content.addView(a.ui.heading(q.optString("title"),21));a.gap(content,14);
  LinearLayout nav=a.box(false);
  if(i>0){a.add(nav,a.button("上一题",a.LIGHT,a.INK,()->{index--;open();}),94,48);a.space(nav,12);}
  TextView next=a.button(i+1==rows.length()?"提交回答":"下一题",a.INK,a.WHITE,()->{
   if(i+1<rows.length()){index++;open();}else submit();
  });
  next.setFilterTouchesWhenObscured(true);next.setMinimumHeight(a.dp(48));a.fill(nav,next);
  Runnable valid=()->{boolean ok=!answers[i].trim().isEmpty();next.setEnabled(ok);next.setAlpha(ok?1:.35f);};
  valid.run();
  for(int n=0;n<options.length();n++){
   JSONObject option=options.optJSONObject(n);String label=option.optString("label");
   boolean selected=!editing[i]&&label.equals(answers[i]);
   LinearLayout card=a.box(true);a.pad(card,16,15);card.setBackground(selected?a.ui.border(a.ui.shade(a.BLUE),a.BLUE,17):a.ui.touch(a.LIGHT,17));
   TextView choice=a.txt(label,16,selected?a.BLUE:a.INK,true);if(selected)a.ui.trail(choice,"check",a.BLUE,20);a.add(card,choice,-1,-2);card.setSelected(selected);
   String desc=option.optString("description");if(!desc.isEmpty()){a.gap(card,5);card.addView(a.txt(desc,14,a.GREY,false));}
   card.setOnClickListener(v->{answers[i]=label;editing[i]=false;open();});
   a.add(content,card,-1,-2);a.gap(content,10);
  }
  if(q.optBoolean("custom")){
   if(options.length()>0&&!editing[i]){
    TextView other=a.button("自定义回答",a.LIGHT,a.INK,()->{editing[i]=true;answers[i]=custom[i];open();});
    a.add(content,other,-1,50);
   }else{
    EditText field=a.input("输入你的回答");field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    field.setGravity(Gravity.TOP|Gravity.START);field.setMinLines(3);field.setMaxLines(7);
    field.setBackground(a.bg(a.LIGHT,16));a.pad(field,14,14);field.setText(custom[i]);field.setSelection(field.length());
    field.addTextChangedListener(new TextWatcher(){
     public void beforeTextChanged(CharSequence s,int x,int y,int z){}
     public void onTextChanged(CharSequence s,int x,int y,int z){}
     public void afterTextChanged(Editable s){answers[i]=custom[i]=s.toString();valid.run();}
    });
    a.add(content,field,-1,-2);
   }
  }
  a.gap(content,20);a.line(layout);a.gap(layout,12);a.add(layout,nav,-1,52);
  sheet.setContentView(layout);Window w=sheet.getWindow();
  w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
  sheet.show();w.setLayout(-1,-1);
 }
 void submit(){
  if(posting||form==null||a.questions!=this||!a.resumed)return;
  JSONArray values=new JSONArray();int length=0;
  for(String answer:answers){String s=answer.trim();if(s.isEmpty()){a.toast("请先完成所有问题");return;}
   if(s.length()>8000||(length+=s.length())>12000){a.toast("每题最多 8000 字，合计最多 12000 字");return;}values.put(s);}
  String key=form.optString("key"),turn=form.optString("turn"),id=a.thread;Link link=a.link;
  posting=true;close();banner.setAlpha(.45f);
  a.io.execute(()->{
   String error=null;
   try{
    JSONObject r=link.post("/answer",new JSONObject().put("id",id).put("key",key).put("turn",turn).put("answers",values));
    if(!r.optBoolean("resolved"))error="请核对电脑端处理结果";
   }catch(Exception e){error="HTTP409".equals(e.getMessage())?"问题已变化或已回答，请刷新":"未确认提交，请先核对会话记录";}
   String msg=error;
   a.h.post(()->{if(a.questions!=this)return;posting=false;banner.setAlpha(1);
    if(msg==null){finished=key;if(form!=null&&key.equals(form.optString("key")))unavailable();}
    a.toast(msg==null?"已提交回答":msg);a.etag="";a.refresh();});
  });
 }
}
