package lan.codex.mobile;

import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;
import static lan.codex.mobile.Main.*;

// Use only the server's writable catalog. The overview supplies ranking, never authority.
final class ProjectPicker {
 final Main a;
 final String source,seed,turn;
 final Map<String,String> names=new LinkedHashMap<>();
 final Map<String,Long> recent=new HashMap<>();
 final boolean restricted;
 Panel panel;
 EditText field;
 LinearLayout rows;
 ScrollView scroll;
 boolean all;
 ProjectPicker(Main a,JSONObject data,String seed){
  this.a=a;this.seed=seed;source=a.thread;turn=a.turn;
  restricted=data.optBoolean("restricted",true);
  names.putAll(catalog(data));
  for(int i=0;i<a.list.length();i++){
   JSONObject row=a.list.optJSONObject(i);
   String id=row.optString("projectKey");
   if(names.containsKey(id))recent.merge(id,row.optLong("recencyAt",row.optLong("updated")),Math::max);
  }
 }
 static Map<String,String> catalog(JSONObject data){
  Map<String,String> result=new LinkedHashMap<>();
  JSONArray projects=data.optJSONArray("projects");
  for(int i=0;projects!=null&&i<projects.length();i++){
   JSONObject p=projects.optJSONObject(i);
   if(p!=null&&!p.optString("id").isEmpty()&&!p.optString("name").isEmpty())
    result.put(p.optString("id"),p.optString("name"));
  }
  return result;
 }
 static boolean available(JSONObject data,String key){
  return ProjectGuard.available(key,data.optBoolean("restricted",true),catalog(data).keySet());
 }
 static void open(Main a,String preferred,String seed){
  if(a.sending||a.ws.locked||a.link==null)return;
  String source=a.thread,turn=a.turn;
  int ticket=++a.pickerRequest;
  a.ws.api("/projects",Workspace.obj(),data->{
   if(ticket!=a.pickerRequest||!source.equals(a.thread)||a.sending||seed!=null&&!turn.equals(a.turn))return;
   ProjectPicker picker=new ProjectPicker(a,data,seed);
   if(picker.names.containsKey(preferred)){picker.choose(preferred);return;}
   if(!preferred.isEmpty())a.toast("项目不可用，请重新选择");
   picker.show();
  });
 }
 void show(){
  if(restricted&&names.isEmpty()){a.toast("暂无可协作项目，请联系管理员");return;}
  a.studio.close();panel=new Panel(a,source.startsWith("new:")?"选择会话归属":"新建会话");a.studio.sheet=panel;
  field=a.input("搜索项目");rows=a.box(true);scroll=new ScrollView(a);scroll.addView(rows);
  a.add(panel.box,a.ui.search(field,()->field.setText("")),-1,46);a.fill(panel.box,scroll);
  field.addTextChangedListener(new TextWatcher(){
   public void beforeTextChanged(CharSequence s,int p,int b,int c){}
   public void onTextChanged(CharSequence s,int p,int b,int c){}
   public void afterTextChanged(Editable s){render();}
  });
  render();panel.showList();
 }
 void render(){
  rows.removeAllViews();scroll.scrollTo(0,0);
  String query=field.getText().toString().trim().toLowerCase(Locale.ROOT);
  boolean shortList=query.isEmpty()&&!all&&!recent.isEmpty();
  List<String> ids=new ArrayList<>(names.keySet());
  ids.sort((x,y)->Long.compare(recent.getOrDefault(y,0L),recent.getOrDefault(x,0L)));
  TextView heading=a.txt(shortList?"最近使用":query.isEmpty()?"全部项目":"搜索结果",13,GREY,true);
  a.pad(heading,14,10);rows.addView(heading);
  int count=0;
  for(String id:ids){
   if(shortList&&(!recent.containsKey(id)||count==3))continue;
   String name=names.get(id);
   if(!name.toLowerCase(Locale.ROOT).contains(query))continue;
   TextView option=a.ui.menuRow(name,"folder",INK,()->choose(id));
   option.setCompoundDrawablesRelativeWithIntrinsicBounds(a.ui.projectIcon(id.hashCode(),21),null,null,null);
   option.setMaxLines(2);option.setEllipsize(TextUtils.TruncateAt.END);option.setTooltipText(name);
   rows.addView(option);count++;
  }
  if(count==0)a.add(rows,a.ui.center(names.isEmpty()?"暂无可用项目":"没有匹配的项目",15,GREY),-1,54);
  if(shortList)rows.addView(a.ui.menuRow("查看全部项目","right",a.BLUE,()->{all=true;render();}));
  if(!restricted&&seed==null&&query.isEmpty())rows.addView(a.ui.menuRow("打开电脑已有文件夹","folder",INK,()->{panel.dismiss();a.ws.openProject();}));
  if(!restricted&&seed==null&&query.isEmpty())rows.addView(a.ui.menuRow("新建本地项目","plus",INK,()->{panel.dismiss();a.ws.newProject();}));
  if(!restricted&&query.isEmpty()){
   View line=new View(a);line.setBackgroundColor(a.ui.line);a.add(rows,line,-1,1);
   LinearLayout general=a.box(true);general.setBackground(a.ui.touch(0,16));a.pad(general,15,12);
   TextView label=a.txt("普通会话",17,INK,true);a.ui.lead(label,"chat",a.AMBER,20,12);general.addView(label);
   TextView hint=a.txt("适合日常问答，不关联项目",14,GREY,false);hint.setPadding(a.dp(32),a.dp(3),0,0);general.addView(hint);
   Ui.click(general,v->choose(""));general.setFocusable(true);rows.addView(general);
  }
 }
 void choose(String id){
  if(a.sending||a.ws.locked||!source.equals(a.thread)||panel!=null&&!panel.isShowing())return;
  if(panel!=null)panel.dismiss();
  String key="new:"+id;
  if(seed!=null&&(!turn.equals(a.turn)||!a.ws.get("draft"+key).isEmpty()||DraftFiles.has(a,key)||a.extras.containsKey(key))){
   a.toast("轮次已变化或目标已有草稿，请先核对");return;
  }
  if(id.isEmpty()&&(restricted||a.restricted))return;
  Composer.select(a,id,id.isEmpty()?"普通会话":names.get(id));
  if(seed!=null&&key.equals(a.thread)&&a.editor.length()==0){
   a.editor.setText(seed);a.editor.setSelection(seed.length());a.save();
  }
 }
}
