package lan.codex.mobile;

import android.text.*;
import android.view.*;
import android.view.inputmethod.BaseInputConnection;
import android.widget.*;
import java.util.*;
import org.json.*;
import static lan.codex.mobile.Main.*;
import static android.view.KeyEvent.*;

// Keep a stable snapshot so a background refresh cannot change the highlighted result.
final class ThreadPicker {
 final Main a;
 final Panel panel;
 final EditText field;
 final LinearLayout rows;
 final ScrollView sc;
 final List<JSONObject> source=new ArrayList<>(),matches=new ArrayList<>();
 int selected;
 ThreadPicker(Main owner){
  a=owner;panel=new Panel(a,"切换会话");field=a.input("搜索会话标题或项目");rows=a.box(true);sc=new ScrollView(a);
 }
 void show(){
  a.studio.close();a.studio.sheet=panel;
  JSONArray list=a.list.length()==0&&!a.hasSnapshot?a.ws.array("cache:"):a.list;
  for(int i=0;i<list.length();i++){
   JSONObject o=list.optJSONObject(i);
   if(o!=null&&!o.optString("id").isEmpty()&&o.optString("folder").isEmpty())source.add(o);
  }
  source.sort((x,y)->Long.compare(y.optLong("updated"),x.optLong("updated")));
  LinearLayout box=panel.box;
  a.add(box,a.ui.search(field,()->field.setText("")),-1,46);a.gap(box,8);
  sc.addView(rows);a.fill(box,sc);
  TextView guide=a.ui.center("↑ ↓ 选择       Enter 打开       Esc 取消",13,GREY);a.add(box,guide,-1,34);
  field.addTextChangedListener(new TextWatcher(){
   public void beforeTextChanged(CharSequence s,int p,int b,int c){}
   public void onTextChanged(CharSequence s,int p,int b,int c){}
   public void afterTextChanged(Editable s){filter();}
  });
  field.setOnEditorActionListener((v,i,e)->{if(e==null)open(selected);return true;});
  panel.setOnKeyListener((d,k,e)->{
   if(!e.hasNoModifiers()||BaseInputConnection.getComposingSpanStart(field.getText())>=0)return false;
   boolean down=e.getAction()==ACTION_DOWN;
   switch(k){
    case KEYCODE_ESCAPE:if(down)panel.cancel();return true;
    case KEYCODE_DPAD_DOWN:case KEYCODE_DPAD_UP:if(down)select(selected+(k==KEYCODE_DPAD_DOWN?1:-1));return true;
    case KEYCODE_ENTER:case KEYCODE_NUMPAD_ENTER:if(down&&e.getRepeatCount()==0)open(selected);return true;
   }
   return false;
  });
  filter();field.requestFocus();panel.showList();
 }
 void filter(){
  String[] words=field.getText().toString().trim().toLowerCase(Locale.ROOT).split("\\s+");
  rows.removeAllViews();matches.clear();selected=-1;
  outer:for(JSONObject o:source){
   String text=(o.optString("project")+" "+o.optString("title")).toLowerCase(Locale.ROOT);
   for(String word:words)if(!text.contains(word))continue outer;
   int index=matches.size();matches.add(o);
   LinearLayout line=a.box(false);a.pad(line,12,4);a.add(line,a.ui.folder(a.key(o),19),24,32);a.space(line,10);
   LinearLayout labels=a.box(true);a.fill(line,labels);
   TextView title=a.txt(o.optString("title"),15,INK,true);a.one(title);labels.addView(title);
   TextView project=a.txt(o.optString("project"),13,GREY,false);a.one(project);labels.addView(project);
   if(o.optString("id").equals(a.thread))line.addView(a.txt("当前",12,a.GREEN,true));
   line.setBackground(a.ui.touch(0,12));line.setOnClickListener(v->open(index));a.add(rows,line,-1,60);
   if(matches.size()==60)break;
  }
  if(matches.isEmpty())a.add(rows,a.ui.center(source.isEmpty()?"暂无会话，请返回列表同步":"没有匹配的会话",15,GREY),-1,86);
  sc.scrollTo(0,0);select(0);
 }
 void select(int pos){
  if(matches.isEmpty())return;
  if(selected>=0){View prev=rows.getChildAt(selected);prev.setBackground(a.ui.touch(0,12));prev.setSelected(false);}
  selected=Math.max(0,Math.min(matches.size()-1,pos));
  View now=rows.getChildAt(selected);now.setSelected(true);now.setBackground(a.ui.touch(a.ui.shade(a.BLUE),12));
  if(now.getTop()<sc.getScrollY())sc.scrollTo(0,now.getTop());
  else if(now.getBottom()>sc.getScrollY()+sc.getHeight())sc.scrollTo(0,now.getBottom()-sc.getHeight());
 }
 void open(int pos){
  if(pos<0||pos>=matches.size()||a.sending||a.ws.locked||!panel.isShowing())return;
  JSONObject row=matches.get(pos);
  if(a.thread.equals(row.optString("id"))){panel.dismiss();a.tablet.focusEditor();return;}
  if(a.composer!=null&&!a.composer.files.isEmpty()){a.toast("请先处理当前附件");return;}
  panel.dismiss();if(a.screen.equals("list"))a.returnY=a.scroll.getScrollY();a.ws.open(row);
 }
}
