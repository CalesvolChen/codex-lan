package lan.codex.mobile;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;
import static lan.codex.mobile.Workspace.obj;

final class SearchPanel {
 final Main a;
 final String id;
 String query,project="",name="全部项目";
 int role,kind,period;
 Panel panel;
 EditText field;
 SearchPanel(Main a,String id){this.a=a;this.id=id;query=id.isEmpty()?a.query:"";}
 void option(LinearLayout box,String title,Runnable run){
  TextView v=a.button(title,0,a.INK,run);v.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
  a.one(v);a.pad(v,12,0);a.ui.trail(v,"down",a.GREY,14);
  a.add(box,v,-1,48);a.line(box);
 }
 void select(String title,String[] names,java.util.function.Consumer<Integer> chosen){
  query=field.getText().toString();
  a.ws.menu(title,names,i->{chosen.accept(i);show();});
 }
 void show(){
  LinearLayout box=a.box(true);
  field=a.input("输入关键词");field.setSingleLine();field.setText(query);field.setSelection(field.length());
  field.setBackground(a.bg(a.LIGHT,14));a.pad(field,14,0);a.add(box,field,-1,48);
  String[] roles={"全部发送者","仅我的消息","仅助手回复"},types={"全部类型","纯文本","含图片","含代码块"},days={"不限时间","最近 24 小时","最近 7 天","最近 30 天","最近 90 天"};
  if(id.isEmpty())option(box,"项目    "+name,()->{
   Map<String,String> items=new LinkedHashMap<>();items.put("","全部项目");
   for(int i=0;i<a.list.length();i++){
    JSONObject t=a.list.optJSONObject(i);if(t!=null&&!t.optString("projectKey").isEmpty())items.put(t.optString("projectKey"),t.optString("project"));
   }
   String[] keys=items.keySet().toArray(new String[0]);
   select("项目",items.values().toArray(new String[0]),i->{project=keys[i];name=items.get(project);});
  });
  option(box,"时间    "+days[period],()->select("时间",days,i->period=i));
  option(box,"类型    "+types[kind],()->select("消息类型",types,i->kind=i));
  option(box,"来源    "+roles[role],()->select("发送者",roles,i->role=i));
  panel=new Prompt(a).setTitle(id.isEmpty()?"搜索消息正文":"搜索本会话").setView(box)
   .setPositiveButton("搜索",(d,i)->submit()).setNegativeButton("取消",null).show();
  field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
  field.setOnEditorActionListener((v,i,k)->{if(panel!=null&&panel.isShowing()&&(k==null||k.getAction()==KeyEvent.ACTION_DOWN)){panel.dismiss();submit();}return true;});
  field.requestFocus();
 }
 void submit(){
  query=field.getText().toString().trim();
  if(query.isEmpty()){a.toast("请输入关键词");show();return;}
  long since=period==0?0:System.currentTimeMillis()-new int[]{0,1,7,30,90}[period]*86400000L;
  a.ws.find(obj("id",id,"query",query,"project",project,"role",new String[]{"","user","assistant"}[role],
   "kind",new String[]{"","text","image","code"}[kind],"since",since));
 }
}
