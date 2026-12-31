package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import android.graphics.*;
import java.util.*;
import org.json.*;
import static lan.codex.mobile.Workspace.obj;

final class FileBrowser {
 final Main a;
 final ContentPane pane;
 final EditText search;
 final TextView status;
 final ContentPane.Empty empty;
 final ListView list;
 final ArrayList<JSONObject> project=new ArrayList<>();
 int offset,ticket;
 boolean busy,error;
 String folder="",query="";
 final Runnable lookup=this::load;
 FileBrowser(Main a){
  this.a=a;pane=new ContentPane(a,"项目文件");pane.body.removeAllViews();
  search=pane.search("搜索项目文件",q->{query=q;reset();});
  status=a.button("",0,a.BLUE,()->{if(error)load();else up();});status.setTextSize(13);a.one(status);
  status.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);a.pad(status,8,0);
  a.add(pane.body,status,-1,42);
  empty=pane.empty("folder","正在加载…");a.fill(pane.body,empty);
  list=new ListView(a);list.setDivider(null);list.setAdapter(adapter);a.fill(pane.body,list);
  list.setEmptyView(empty);
  list.setOnItemClickListener((v,row,i,id)->{
   Ui.tap(row);
   JSONObject f=project.get(i);
   if(f.optBoolean("dir")){folder=name(f);if(query.isEmpty())reset();else search.setText("");}
   else previewProject(f);
  });
  list.setOnScrollListener(new AbsListView.OnScrollListener(){
   public void onScrollStateChanged(AbsListView v,int state){}
   public void onScroll(AbsListView v,int first,int count,int total){
    if(count>0&&first+count>=total-3&&!busy&&!error&&offset>=0)v.post(()->{if(!error&&!busy)load();});
   }
  });
  pane.page.intercept=this::up;reset();
 }
 boolean up(){
  if(!query.isEmpty()){search.setText("");return true;}
  if(folder.isEmpty())return false;
  folder=folder.substring(0,Math.max(0,folder.lastIndexOf('/')));reset();return true;
 }
 String name(JSONObject f){return f.optString("path",f.optString("name"));}
 void reset(){
  ticket++;a.h.removeCallbacks(lookup);project.clear();offset=0;busy=true;error=false;
  pane.metadata("");status.setVisibility(!query.isEmpty()||folder.isEmpty()?View.GONE:View.VISIBLE);
  status.setText("‹  "+folder);empty.setText("正在加载…");adapter.notifyDataSetChanged();list.setSelection(0);
  a.h.postDelayed(lookup,query.isEmpty()?0:300);
 }
 void load(){
  if(!pane.live()||offset<0)return;
  int token=ticket;busy=true;error=false;
  a.ws.api("/review",obj("id",pane.thread,"op",query.isEmpty()?"tree":"search","path",folder,"query",query,"offset",offset),r->{
   if(!pane.live()||token!=ticket)return;
   busy=false;JSONArray rows=r.optJSONArray("rows");
   for(int i=0;i<rows.length();i++)project.add(rows.optJSONObject(i));
   offset=query.isEmpty()&&rows.length()>0&&project.size()<r.optInt("total")?project.size():-1;
   status.setVisibility(!query.isEmpty()||folder.isEmpty()?View.GONE:View.VISIBLE);
   status.setText("‹  "+folder);
   pane.metadata(project.size()+" 项");empty.setText(query.isEmpty()?"此目录为空":"没有匹配的文件");pane.fit();
   adapter.notifyDataSetChanged();
  },()->{if(token==ticket&&pane.live()){busy=false;error=true;status.setVisibility(View.VISIBLE);status.setText("点此重试");empty.setText("文件加载失败");pane.fit();}});
 }
 final BaseAdapter adapter=new BaseAdapter(){
  public int getCount(){return project.size();}
  public JSONObject getItem(int i){return project.get(i);}
  public long getItemId(int i){return i;}
  public View getView(int i,View unused,ViewGroup parent){
   JSONObject f=getItem(i);String path=name(f);
   TextView row=a.txt(query.isEmpty()?path.substring(path.lastIndexOf('/')+1):path,15,a.INK,false);
   row.setMinHeight(a.dp(50));row.setGravity(Gravity.CENTER_VERTICAL);row.setMaxLines(2);row.setEllipsize(android.text.TextUtils.TruncateAt.END);a.pad(row,8,7);
   a.ui.lead(row,f.optBoolean("dir")?"folder":"file",a.BLUE,20,10);return row;
  }
 };
 void previewProject(JSONObject f){
  String path=name(f);
  if(f.has("size")){
    String base=path.substring(path.lastIndexOf('/')+1);
    a.media.fetch("/media",obj("id",pane.thread,"projectPath",path,"name",base,"size",f.optLong("size")),base,true);
   }else a.ws.api("/review",obj("id",pane.thread,"op","read","path",path),r->{
    if(pane.live()&&pane.win.last()==pane.page)a.files.document(path,r.optString("data"),false,null);
   });
 }
}
