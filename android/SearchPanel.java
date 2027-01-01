package lan.codex.mobile;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;
import static lan.codex.mobile.Workspace.obj;

final class SearchPanel {
 final Main a;
 final String id;
 String query,project="";
 int role,kind,period;
 ContentPane pane;
 Runnable collapse;
 EditText field;
 SearchPanel(Main a,String id){this.a=a;this.id=id;query=id.isEmpty()?a.query:"";}
 void option(LinearLayout box,String title,String[] names,int selected,java.util.function.IntConsumer chosen){
  LinearLayout choices=a.box(true);choices.setVisibility(View.GONE);
  choices.setBackground(a.bg(a.LIGHT,14));choices.setClipToOutline(true);
  int[] current={selected};
  TextView v=a.button(title+"    "+names[selected],0,a.INK,()->{});
  Runnable close=()->{
   choices.setVisibility(View.GONE);a.ui.trail(v,"down",a.GREY,14);
   if(android.os.Build.VERSION.SDK_INT>=30)v.setStateDescription("已收起");collapse=null;
  };
  if(android.os.Build.VERSION.SDK_INT>=30)v.setStateDescription("已收起");
  Ui.click(v,clicked->{
   boolean open=choices.getVisibility()!=View.VISIBLE;
   if(collapse!=null)collapse.run();
   if(open){
    collapse=close;choices.setVisibility(View.VISIBLE);choices.removeAllViews();
    a.ui.trail(v,"up",a.GREY,14);if(android.os.Build.VERSION.SDK_INT>=30)v.setStateDescription("已展开");
    for(int n=0;n<names.length;n++){
     if(n>0)a.line(choices);
     int i=n;boolean active=i==current[0];
     TextView item=a.button(names[i],0,active?a.BLUE:a.INK,()->{
      current[0]=i;chosen.accept(i);v.setText(title+"    "+names[i]);close.run();pane.fit();
     });
     item.setBackground(a.ui.touch(0,0));item.setSelected(active);
     if(active)a.ui.trail(item,"check",a.BLUE,18);
     item.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);a.one(item);a.pad(item,12,0);
     item.setMinHeight(a.dp(48));a.add(choices,item,-1,-2);
    }
   }
   pane.fit();
  });
  v.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
  a.one(v);a.pad(v,12,0);a.ui.trail(v,"down",a.GREY,14);
  a.add(box,v,-1,48);
  LinearLayout.LayoutParams group=new LinearLayout.LayoutParams(-1,-2);
  group.bottomMargin=a.dp(8);box.addView(choices,group);a.line(box);
 }
 void show(){
  pane=new ContentPane(a,id.isEmpty()?"搜索消息正文":"搜索本会话");
  pane.body.removeAllViews();
  LinearLayout box=a.box(true);
  field=a.input("输入关键词");field.setSingleLine();field.setText(query);field.setSelection(field.length());
  field.setBackground(a.bg(a.LIGHT,14));a.pad(field,14,0);a.add(box,field,-1,48);
  String[] roles={"全部发送者","用户消息","仅助手回复"},types={"全部类型","纯文本","含图片","含代码块"},days={"不限时间","最近 24 小时","最近 7 天","最近 30 天","最近 90 天"};
  if(id.isEmpty()){
   Map<String,String> items=new LinkedHashMap<>();items.put("","全部项目");
   for(int i=0;i<a.list.length();i++){
    JSONObject t=a.list.optJSONObject(i);if(t!=null&&!t.optString("projectKey").isEmpty())items.put(t.optString("projectKey"),t.optString("project"));
   }
   String[] keys=items.keySet().toArray(new String[0]);
   option(box,"项目",items.values().toArray(new String[0]),0,i->project=keys[i]);
  }
  option(box,"时间",days,period,i->period=i);
  option(box,"类型",types,kind,i->kind=i);
  option(box,"来源",roles,role,i->role=i);
  ScrollView scroll=new ScrollView(a);scroll.addView(box);a.fill(pane.body,scroll);
  a.add(pane.body,a.button("搜索",a.INK,a.WHITE,this::submit),-1,46);pane.fit();
  field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
  field.setOnEditorActionListener((v,i,k)->{if(pane.live()&&(k==null||k.getAction()==KeyEvent.ACTION_DOWN)){submit();}return true;});
  field.requestFocus();
 }
 void submit(){
  query=field.getText().toString().trim();
  if(query.isEmpty()){a.toast("请输入关键词");return;}
  long since=period==0?0:System.currentTimeMillis()-new int[]{0,1,7,30,90}[period]*86400000L;
  a.hide();a.ws.find(obj("id",id,"query",query,"project",project,"role",new String[]{"","user","assistant"}[role],
   "kind",new String[]{"","text","image","code"}[kind],"since",since),new ContentPane(a,"搜索结果"));
 }
}
