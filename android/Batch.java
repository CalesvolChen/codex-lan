package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import android.text.*;
import java.util.*;
import org.json.*;
import static lan.codex.mobile.Workspace.obj;

final class Batch extends BaseAdapter {
 final Main a;
 final String[] actions={"标为已读","归档","恢复至列表"};
 final List<JSONObject> source=new ArrayList<>(),shown=new ArrayList<>();
 final Set<JSONObject> selected=new LinkedHashSet<>();
 TextView apply,all;
 int mode;
 Batch(Main a){this.a=a;}
 void choose(){
  a.ws.menu("批量管理",actions,i->{
   mode=i;ContentPane pane=new ContentPane(a,"批量"+actions[i]);
   a.ws.api("/list",obj("archived",i==2),r->show(pane,r.optJSONArray("threads")),pane::failed);
  });
 }
 void show(ContentPane pane,JSONArray rows){
  if(!pane.live())return;
  if(rows==null){pane.failed();return;}
  for(int i=0;i<rows.length();i++){
   JSONObject t=rows.optJSONObject(i);
   if(t==null||t.optBoolean("viewOnly")||TaskScope.archived(t)!=(mode==2))continue;
   if(mode==0&&!TaskScope.unread(t))continue;
   if(mode==1&&(TaskFeed.pending(t)||TaskScope.active(t)||t.has("queueIssue")))continue;
   source.add(t);
  }
  if(source.isEmpty()){pane.message("暂无可"+actions[mode]+"的会话");return;}
  pane.body.removeAllViews();
  EditText search=a.input("筛选项目或会话");a.pad(search,12,0);search.setSingleLine();search.setBackground(a.bg(a.LIGHT,14));
  a.add(pane.body,search,-1,46);
  search.addTextChangedListener(new TextWatcher(){
   public void beforeTextChanged(CharSequence s,int x,int y,int z){}
   public void onTextChanged(CharSequence s,int x,int y,int z){}
   public void afterTextChanged(Editable s){filter(s.toString().trim().toLowerCase(Locale.ROOT));}
  });
  LinearLayout bar=a.box(false);
  all=a.button("全选",0,a.BLUE,()->{
   if(selected.containsAll(shown))selected.removeAll(shown);else selected.addAll(shown);
   update();
  });
  apply=a.button("",a.INK,a.WHITE,()->{
   a.ws.confirm("确定将选中的 "+selected.size()+" 条会话"+actions[mode]+"？操作会同步到电脑。",()->{pane.win.dismiss();execute();});
  });
  apply.setMinHeight(a.dp(46));bar.setGravity(Gravity.CENTER_VERTICAL);
  a.add(bar,all,104,48);a.fill(bar,apply);a.add(pane.body,bar,-1,58);
  ListView list=new ListView(a);list.setDivider(null);list.setAdapter(this);a.fill(pane.body,list);
  filter("");pane.fit();
 }
 void filter(String query){
  shown.clear();
  for(JSONObject t:source)if((t.optString("title")+" "+t.optString("project")).toLowerCase(Locale.ROOT).contains(query))shown.add(t);
  update();
 }
 void update(){
  all.setText(!shown.isEmpty()&&selected.containsAll(shown)?"取消全选":"全选");all.setEnabled(!shown.isEmpty());
  apply.setText(actions[mode]+" · "+selected.size());apply.setEnabled(!selected.isEmpty());apply.setAlpha(selected.isEmpty()?.4f:1f);
  notifyDataSetChanged();
 }
 public int getCount(){return shown.size();}
 public Object getItem(int i){return shown.get(i);}
 public long getItemId(int i){return i;}
 public View getView(int i,View old,ViewGroup parent){
  JSONObject t=shown.get(i);
  CheckBox row=old instanceof CheckBox?(CheckBox)old:a.ui.checkBox();
  row.setText(t.optString("project")+" · "+t.optString("title"));row.setTextColor(a.INK);row.setTextSize(15);
  row.setMaxLines(2);row.setEllipsize(TextUtils.TruncateAt.END);row.setMinHeight(a.dp(64));row.setChecked(selected.contains(t));
  Ui.click(row,v->{if(row.isChecked())selected.add(t);else selected.remove(t);update();});
  return row;
 }
 void execute(){
  Link link=a.link;
  a.toast("正在处理 "+selected.size()+" 条会话");
  a.io.execute(()->{
   int done=0;List<JSONObject> batch=new ArrayList<>(selected);
   for(int i=0;i<batch.size()&&a.link==link;i++){
    JSONObject t=batch.get(i);
    try{
     if(mode==0){
      JSONArray rows=new JSONArray();
      int end=Math.min(i+500,batch.size());
      for(;i<end;i++){
       t=batch.get(i);rows.put(obj("id",t.optString("id"),"value",t.optString("turn")+"|"+t.optString("status")));
      }
      i--;
      done+=link.post("/seen",obj("rows",rows)).getInt("count");
     }else if(link.post("/archive",obj("id",t.getString("id"),"archived",mode==1)).getBoolean("archived")== (mode==1))done++;
    }catch(Exception e){
     if(!"HTTP423".equals(e.getMessage())&&!"HTTP409".equals(e.getMessage()))break;
    }
   }
   int count=done;
   a.h.post(()->{
    if(a.link!=link||a.isDestroyed())return;
    a.etag=a.signature=a.sideTag="";a.refresh();if(a.sidebar!=null)a.sidebar.refreshOnOpen();
    a.toast(actions[mode]+"成功 "+count+" 条"+(count==batch.size()?"":"，另有 "+(batch.size()-count)+" 条未确认，请刷新核对"));
   });
  });
 }
}
