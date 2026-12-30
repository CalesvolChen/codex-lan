package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import android.graphics.*;
import java.util.*;
import org.json.*;
import static lan.codex.mobile.Workspace.obj;

final class FileBrowser {
 static final String[] tabs={"全部附件","图片","视频","其他","项目文件"};
 final Main a;
 final ContentPane pane;
 final LinearLayout strip,tools;
 final TextView status,choose,cache;
 final EditText search;
 final FrameLayout stage;
 final ArrayList<JSONObject> files=new ArrayList<>(),project=new ArrayList<>(),shown=new ArrayList<>();
 final HashSet<String> seen=new HashSet<>();
 final LinkedHashSet<JSONObject> chosen=new LinkedHashSet<>();
 final HashMap<String,int[]> scroll=new HashMap<>();
 final boolean reference;
 AbsListView list;
 int tab,next,offset,ticket;
 boolean busy,error,multi,projectBusy,projectError;
 String folder="",query="";
 final Runnable lookup=()->loadProject();
 FileBrowser(Main a,boolean reference){
  this.a=a;this.reference=reference;tab=reference?4:0;
  pane=new ContentPane(a,reference?"引用项目文件":"会话文件");
  pane.body.removeAllViews();
  if(!reference)a.add(pane.bar,a.ui.action("share","传输中心",20,a.INK,a.transit::show),44,44);
  choose=a.button("选择",0,a.BLUE,()->selection(!multi));choose.setTextSize(14);
  a.add(pane.bar,choose,62,44);
  search=pane.search("搜索附件名称",this::filter);
  TabSwipe pages=new TabSwipe(a);pages.setOrientation(LinearLayout.VERTICAL);
  a.fill(pane.body,pages);strip=a.box(false);if(!reference)a.add(pages,strip,-1,46);
  for(int n=0;n<tabs.length;n++){
   int i=n;TextView t=a.button(tabs[i],0,a.INK,()->switchTo(i));
   a.pad(t,0,0);a.one(t);t.setTextSize(13);t.setMinHeight(a.dp(40));
   strip.addView(t,new LinearLayout.LayoutParams(0,-1,i==0||i==4?1.55f:1));
  }
  stage=new FrameLayout(a);
  if(reference)a.fill(pages,stage);
  else{
   pages.deck(stage,i->{
    ListView preview=new ListView(a);preview.setDivider(null);
    ArrayList<String> labels=new ArrayList<>();
    for(JSONObject f:i==4?project:files)if(i==4||matches(f,i))labels.add(name(f));
    if(labels.isEmpty())labels.add(tabs[i]);
    preview.setAdapter(new ArrayAdapter<>(a,android.R.layout.simple_list_item_1,labels));return preview;
   });
   pages.pages(tabs.length,()->tab,this::switchTo,stage);
  }
  status=a.button("",0,a.GREY,this::statusClick);status.setTextSize(13);a.one(status);
  a.add(pane.body,status,-1,40);
  tools=a.box(false);a.add(pane.body,tools,-1,46);
  a.fill(tools,a.button("全选已加载",0,a.BLUE,()->{chosen.addAll(shown);update();}));
  cache=a.button("缓存",0,a.BLUE,()->a.media.batch(new ArrayList<>(chosen)));a.fill(tools,cache);
  pane.page.intercept=()->{
   if(multi){selection(false);return true;}
   if(tab==4&&!query.isEmpty()){search.setText("");return true;}
   if(tab==4&&!folder.isEmpty()){directory(folder.substring(0,Math.max(0,folder.lastIndexOf('/'))));return true;}
   return false;
  };
  resetList();
  if(reference)resetProject();else load();
 }
 String key(){return tab+":"+(tab==4?folder:"");}
 void remember(){if(list!=null&&list.getChildCount()>0)scroll.put(key(),new int[]{list.getFirstVisiblePosition(),list.getChildAt(0).getTop()});}
 void switchTo(int i){
  if(tab==i)return;
  remember();boolean change=tab==4||i==4;tab=i;
  if(change){
   if(search.length()>0)search.setText("");
   else if(i==4)resetProject();
  }
  resetList();if(i!=4&&(i!=0||!query.isEmpty()||shown.size()<16))more();
 }
 void resetList(){
  selection(false);
  for(int i=0;i<tabs.length;i++){
   TextView t=(TextView)strip.getChildAt(i);t.setSelected(i==tab);
   t.setBackground(a.ui.touch(i==tab?a.LIGHT:0,12));t.setTextColor(i==tab?a.BLUE:a.GREY);
  }
  search.setHint(tab==4?"搜索整个项目":"搜索附件名称");
  choose.setVisibility(tab==4?View.GONE:View.VISIBLE);
  if(tab==1||tab==2){
   GridView grid=new GridView(a);grid.setNumColumns(3);grid.setHorizontalSpacing(a.dp(4));grid.setVerticalSpacing(a.dp(5));list=grid;
  }else{ListView rows=new ListView(a);rows.setDivider(null);list=rows;}
  stage.removeAllViews();stage.addView(list,-1,-1);list.setAdapter(adapter);
  list.setOnScrollListener(new AbsListView.OnScrollListener(){
   public void onScrollStateChanged(AbsListView v,int state){}
   public void onScroll(AbsListView v,int first,int count,int total){
    if(count>0&&first+count>=total-5)v.post(()->{if(v==list)more();});
   }
  });
  update();
  int[] saved=scroll.get(key());
  if(saved!=null)list.setSelectionFromTop(saved[0],saved[1]);
 }
 void filter(String text){
  query=text.toLowerCase(Locale.ROOT);scroll.remove(key());
  if(tab==4)resetProject();else{update();if(!query.isEmpty()||shown.size()<16)more();}
  list.setSelection(0);
 }
 void directory(String path){remember();folder=path;resetProject();}
 void resetProject(){
  ticket++;a.h.removeCallbacks(lookup);project.clear();offset=0;projectBusy=true;projectError=false;
  update();a.h.postDelayed(lookup,query.isEmpty()?0:300);
 }
 void loadProject(){
  if(!pane.live()||tab!=4||offset<0)return;
  int token=ticket;projectBusy=true;
  a.ws.api("/review",obj("id",pane.thread,"op",query.isEmpty()?"tree":"search","path",folder,"query",query,"offset",offset),r->{
   if(!pane.live()||token!=ticket)return;
   projectBusy=false;JSONArray rows=r.optJSONArray("rows");
   for(int i=0;i<rows.length();i++)project.add(rows.optJSONObject(i));
   offset=query.isEmpty()&&rows.length()>0&&project.size()<r.optInt("total")?project.size():-1;
   if(tab==4){
    update();int[] saved=scroll.remove(key());
    if(saved!=null)list.setSelectionFromTop(saved[0],saved[1]);
   }
  },()->{if(token==ticket&&pane.live()){projectBusy=false;projectError=true;update();}});
 }
 void more(){
  if(!pane.live()||pane.win.last()!=pane.page)return;
  if(tab==4){if(!projectBusy&&!projectError&&offset>=0)loadProject();}
  else if(!busy&&!error&&next>=0)load();
 }
 void load(){
  busy=true;status.setText("正在加载…");
  a.ws.api("/files",obj("id",pane.thread,"scope","thread","offset",next),r->{
   if(!pane.live())return;
   busy=false;JSONArray rows=r.optJSONArray("rows");
   for(int i=0;i<rows.length();i++){
    JSONObject f=rows.optJSONObject(i);
    if(seen.add(f.optLong("pos")+":"+f.optInt("index")))files.add(f);
   }
   next=r.optInt("next")>next?r.optInt("next"):-1;
   if(tab!=4){update();if(shown.size()<16||!query.isEmpty()||tab!=0)more();}
  },()->{if(pane.live()){busy=false;error=true;update();}});
 }
 void statusClick(){
  if(tab==4&&projectError){projectError=false;loadProject();}
  else if(tab!=4&&error){error=false;load();}
  else if(tab==4&&!folder.isEmpty())pane.win.back();
  else more();
 }
 void selection(boolean enabled){multi=enabled;chosen.clear();choose.setText(multi?"取消":"选择");update();}
 String name(JSONObject f){return f.optString("path",f.optString("name"));}
 boolean matches(JSONObject f,int kind){return FileFilter.matches(name(f),kind,query);}
 void update(){
  shown.clear();
  if(tab==4)shown.addAll(project);else for(JSONObject f:files)if(matches(f,tab))shown.add(f);
  tools.setVisibility(multi?View.VISIBLE:View.GONE);cache.setText("缓存 ("+chosen.size()+")");cache.setEnabled(!chosen.isEmpty());
  boolean loading=tab==4?projectBusy:busy,failed=tab==4?projectError:error;
  String count=shown.isEmpty()?(query.isEmpty()?"暂无文件":"没有匹配项"):shown.size()+" 项";
  status.setText(failed?"加载失败 · 点此重试":loading?"正在加载…":(tab==4&&!folder.isEmpty()&&query.isEmpty()?"‹  "+folder+"   ·   ":"")+count+((tab==4?offset:next)>=0?"  ·  加载更多":""));
  adapter.notifyDataSetChanged();
 }
 void cite(String path){
  pane.win.dismiss();
  if(a.editor.getText().toString().endsWith("@"))a.editor.append(path+" ");else a.ws.insert("@"+path+" ");
 }
 void open(JSONObject f){
  String path=name(f);
  if(f.optBoolean("dir")){directory(path);return;}
  if(tab==4){
   if(reference){cite(path);return;}
   previewProject(f);
  }else if(multi){
   if(!chosen.add(f))chosen.remove(f);update();
  }else{
   ArrayList<JSONObject> images=new ArrayList<>();
   for(JSONObject item:shown)if(matches(item,1)&&item.optLong("size")<=16777216)images.add(item);
   a.media.fetch("/media",f,path,true,images);
  }
 }
 void options(View v,JSONObject f){
  if(tab==4){
   ContentPane.options(v,new String[]{"引用路径","查看文件"},i->{
    if(i==0)cite(name(f));else previewProject(f);
   });return;
  }
  ContentPane.options(v,new String[]{"保存到手机","定位来源消息","多选"},i->{
   if(i==0)a.media.fetch("/media",f,name(f),false);
   if(i==1){
    pane.win.dismiss();a.ws.open(obj("id",f.optString("id"),"title",f.optString("title"),"project",a.projectName));
    a.timeline.explicitJump=true;a.ws.target=f.optLong("pos");
   }
   if(i==2){selection(true);open(f);}
  });
 }
 final BaseAdapter adapter=new BaseAdapter(){
  public int getCount(){return shown.size();}
  public JSONObject getItem(int i){return shown.get(i);}
  public long getItemId(int i){return i;}
  public View getView(int i,View recycled,ViewGroup parent){
   JSONObject f=getItem(i);String path=name(f);boolean dir=f.optBoolean("dir"),grid=tab==1||tab==2;
   String base=path.substring(path.lastIndexOf('/')+1);
   LinearLayout box=a.box(true);
   String date=android.text.format.DateFormat.format("yyyy-MM-dd",f.optLong("time")).toString();
   if(!grid&&tab!=4&&(i==0||!date.equals(android.text.format.DateFormat.format("yyyy-MM-dd",getItem(i-1).optLong("time")).toString()))){
    TextView day=a.txt(date,13,a.GREY,true);a.pad(day,8,9);box.addView(day);
   }
   LinearLayout row=a.box(grid);row.setGravity(Gravity.CENTER_VERTICAL);a.pad(row,grid?2:6,6);
   row.setBackground(a.ui.touch(chosen.contains(f)?a.LIGHT:0,12));box.addView(row,-1,-2);
   ImageView icon=new ImageView(a);icon.setBackground(a.bg(a.LIGHT,10));icon.setClipToOutline(true);
   int type=FileFilter.kind(path);
   icon.setImageDrawable(a.ui.icon(dir?"folder":type==1?"image":type==2?"play":"file",a.BLUE,22));
   icon.setScaleType(ImageView.ScaleType.CENTER);a.add(row,icon,grid?-1:44,grid?100:44);
   if(tab!=4&&(type==1||type==2))thumbnail(icon,f,type);
   LinearLayout info=a.box(false);info.setGravity(Gravity.CENTER_VERTICAL);
   if(grid)a.add(row,info,-1,44);else a.fill(row,info);
   LinearLayout desc=a.box(true);a.pad(desc,grid?1:9,3);a.fill(info,desc);
   TextView label=a.txt(base,grid?12:15,a.INK,false);a.one(label);label.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);desc.addView(label);
   String size=android.text.format.Formatter.formatShortFileSize(a,f.optLong("size"));
   String detail=tab==4?(query.isEmpty()?(f.has("size")?size:""):path):size+" · "+android.text.format.DateFormat.format("HH:mm",f.optLong("time"));
   if(!grid&&!detail.isEmpty()){TextView sub=a.txt(detail,12,a.GREY,false);a.one(sub);desc.addView(sub);}
   if(multi)a.add(info,a.txt(chosen.contains(f)?"✓":"○",19,a.BLUE,true),26,-2);
   else if(!dir){
    ImageView dots=a.ui.action("more","更多操作",18,a.GREY,()->{});
    dots.setOnClickListener(v->options(v,f));a.add(info,dots,grid?32:44,44);
   }
   row.setOnClickListener(v->a.ui.from(v,()->open(f)));
   if(tab!=4)row.setOnLongClickListener(v->{if(!multi)selection(true);open(f);return true;});
   return box;
  }
 };
 void thumbnail(ImageView icon,JSONObject f,int type){
  long size=f.optLong("size");if(size<=0||type==1&&size>=2097152)return;
  int rev=a.version;Link link=a.link;
  String id="files:"+rev+":"+pane.thread+":"+f.optLong("pos")+":"+f.optInt("index");
  Bitmap cached=a.media.thumbnails.get(id);
  if(cached!=null){icon.setScaleType(ImageView.ScaleType.CENTER_CROP);icon.setImageBitmap(cached);return;}
  icon.post(()->{
   if(!icon.isAttachedToWindow()||!pane.live()||a.media.worker.isShutdown())return;
   a.media.worker.execute(()->{
    if(rev!=a.version||!icon.isAttachedToWindow())return;
    try{
     Bitmap pic=a.media.thumbnails.get(id);
     if(pic==null){
      if(type==1)pic=a.media.decode(a.media.image(link,f,rev,()->rev==a.version&&icon.isAttachedToWindow()),320);
      else{
       java.io.File file=new java.io.File(a.getCacheDir(),Transfers.cacheKey(link,f)+".part");
       if(file.length()!=size)return;
       pic=android.media.ThumbnailUtils.createVideoThumbnail(file.getAbsolutePath(),android.provider.MediaStore.Video.Thumbnails.MINI_KIND);
      }
      if(pic==null||rev!=a.version)return;
      a.media.thumbnails.put(id,pic);
     }
     Bitmap result=pic;
     a.h.post(()->{if(icon.isAttachedToWindow()&&pane.live()){icon.setScaleType(ImageView.ScaleType.CENTER_CROP);icon.setImageBitmap(result);}});
    }catch(Exception ignored){} // The file remains accessible via its icon.
   });
  });
 }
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
