package lan.codex.mobile;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.io.*;
import org.json.*;
import static lan.codex.mobile.Workspace.obj;

final class Album extends BaseAdapter {
 final Main a;
 final ContentPane pane;
 final ListView list;
 final TextView select,footer;
 final ContentPane.Empty empty;
 final TextView[] labels=new TextView[3];
 final View[] marks=new View[3];
 final String[] categories={"全部","图片","视频"};
 final View[] tabs=new View[3];
 final ArrayList<JSONObject> all=new ArrayList<>(),shown=new ArrayList<>();
 final ArrayList<Object> rows=new ArrayList<>();
 final Set<String> seen=new HashSet<>();
 final Set<JSONObject> selected=new LinkedHashSet<>();
 int tab,columns=3,offset;
 boolean loading,failed,multi,saving;
 Album(Main a){
  this.a=a;pane=new ContentPane(a,"会话媒体");pane.body.removeAllViews();
  select=a.button("选择",0,a.BLUE,()->selection(!multi));select.setTextSize(14);a.add(pane.bar,select,64,44);
  TabSwipe pages=new TabSwipe(a);pages.setOrientation(LinearLayout.VERTICAL);a.fill(pane.body,pages);
  boolean wide=a.tablet.tablet;
  LinearLayout rail=a.box(false);a.add(pages,rail,-1,46);
  if(wide){rail.setBackground(a.bg(a.ui.mix(a.ui.soft,a.INK,.055f),14));a.pad(rail,3,3);}
  for(int n=0;n<tabs.length;n++){
   int i=n;TextView label=labels[i]=a.txt(categories[i],wide?15:16,a.INK,false);
   label.setGravity(Gravity.CENTER);a.one(label);
   if(wide){
    tabs[i]=label;rail.addView(label,new LinearLayout.LayoutParams(0,a.dp(40),1));
   }else{
    LinearLayout cell=a.box(true);cell.setGravity(Gravity.CENTER_HORIZONTAL);
    a.add(cell,label,-1,43);marks[i]=new View(a);a.add(cell,marks[i],26,3);
    cell.setBackground(a.ui.touch(0,12));tabs[i]=cell;rail.addView(cell,new LinearLayout.LayoutParams(0,-1,1));
   }
   tabs[i].setFocusable(true);if(!wide)tabs[i].setContentDescription(categories[i]);
   tabs[i].setOnClickListener(v->{if(!multi&&!saving)change(i,true);});
  }
  if(!wide)a.line(pages);
  list=new ListView(a);list.setDivider(null);list.setVerticalScrollBarEnabled(false);
  list.setAdapter(this);
  empty=pane.empty("image","正在加载…");
  FrameLayout stage=new FrameLayout(a);stage.addView(list,-1,-1);stage.addView(empty,-1,-1);
  pages.deck(stage,this::neighbor);pages.pages(3,()->multi||saving?-1:tab,i->change(i,false),stage);
  footer=a.button("",0,a.BLUE,()->{if(multi)save();else load();});footer.setTextSize(14);a.add(pane.body,footer,-1,44);
  list.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
   int count=a.tablet.tablet?Math.max(3,Math.min(7,(r-l)/a.dp(102))):3;
   if(count!=columns){columns=count;rebuild();}
  });
  list.setOnScrollListener(new AbsListView.OnScrollListener(){
   public void onScrollStateChanged(AbsListView v,int state){}
   public void onScroll(AbsListView v,int first,int count,int total){
    if(count>0&&first+count>=total-2&&!failed&&!loading&&offset>=0&&!multi)
     v.post(()->{if(!failed&&!multi&&list.getLastVisiblePosition()>=rows.size()-3)load();});
   }
  });
  pane.page.intercept=()->{if(multi&&!saving){selection(false);return true;}return false;};
  rebuild();load();
 }
 void change(int i,boolean tap){
  if(i==tab){list.smoothScrollToPosition(0);return;}
  int dx=i>tab?36:-36;tab=i;rebuild();list.setSelection(0);
  if(tap)a.ui.intro(shown.isEmpty()?empty:list,dx,0);
  if(shown.isEmpty()&&offset>=0&&!failed)load();
 }
 View neighbor(int i){
  ArrayList<JSONObject> items=new ArrayList<>();ArrayList<Object> groups=new ArrayList<>();
  group(i,items,groups);
  if(items.isEmpty())return pane.empty(i==2?"play":"image",emptyLabel(i));
  ListView preview=new ListView(a);preview.setDivider(null);
  preview.setAdapter(new BaseAdapter(){
   public int getCount(){return groups.size();}
   public Object getItem(int position){return groups.get(position);}
   public long getItemId(int position){return position;}
   public View getView(int pos,View recycled,ViewGroup parent){return render(groups.get(pos),items,parent,true);}
  });
  return preview;
 }
 String emptyLabel(int i){return i==0?"暂无媒体":"暂无"+categories[i];}
 void selection(boolean enabled){multi=enabled;selected.clear();rebuild();}
 void load(){
  if(loading||offset<0||!pane.live()||pane.win.last()!=pane.page)return;
  loading=true;failed=false;controls();
  a.ws.api("/files",obj("id",pane.thread,"offset",offset,"scope","thread"),reply->{
   if(!pane.live())return;
   JSONArray page=reply.optJSONArray("rows");
   for(int i=0;page!=null&&i<page.length();i++){
    JSONObject f=page.optJSONObject(i);
    if(f==null||FileFilter.kind(f.optString("name"))>2||!seen.add(f.optLong("pos")+":"+f.optInt("index")))continue;
    try{f.put("album",true).put("displayName","图片");}catch(JSONException ignored){}
    all.add(f);
   }
   offset=reply.optInt("next")>offset?reply.optInt("next"):-1;
   loading=false;rebuild();
   if(shown.isEmpty()&&offset>0&&offset<=240&&!multi)list.post(this::load);
  },()->{if(pane.live()){loading=false;failed=true;controls();}});
 }
 void controls(){
  select.setText(multi?"取消":"选择");select.setEnabled(!saving);
  select.setVisibility(shown.isEmpty()?View.INVISIBLE:View.VISIBLE);
  for(View t:tabs){t.setEnabled(!multi&&!saving);t.setAlpha(multi?.55f:1f);}
  boolean blank=shown.isEmpty();
  list.setVisibility(blank?View.GONE:View.VISIBLE);empty.setVisibility(blank?View.VISIBLE:View.GONE);
  if(blank)empty.state(failed?"refresh":tab==2?"play":"image",
    loading?"正在加载…":failed?"加载失败":offset>=0?"当前范围内没有"+(tab==0?"媒体":categories[tab]):emptyLabel(tab));
  if(saving)return;
  footer.setEnabled(multi?!selected.isEmpty():offset>=0&&!loading);
  footer.setVisibility(multi||offset>=0&&!loading?View.VISIBLE:View.GONE);
  footer.setText(multi?"保存到相册 · "+selected.size():failed?"加载失败，点此重试":"查看更早的媒体");
  footer.setTextColor(footer.isEnabled()?a.BLUE:a.GREY);
  pane.fit();
 }
 void rebuild(){
  for(int i=0;i<tabs.length;i++){
   boolean on=i==tab;
   if(marks[i]==null)a.ui.paintSegment(labels[i],on);
   else{
    a.ui.paintUnderline(tabs[i],labels[i],marks[i],on);
   }
  }
  group(tab,shown,rows);controls();notifyDataSetChanged();
 }
 void group(int tab,ArrayList<JSONObject> shown,ArrayList<Object> rows){
  rows.clear();shown.clear();String last="";
  Calendar c=Calendar.getInstance();c.add(Calendar.DAY_OF_YEAR,-1);
  java.text.SimpleDateFormat fmt=new java.text.SimpleDateFormat("yyyy年M月d日",Locale.CHINA);
  String yesterday=fmt.format(c.getTime()),today=fmt.format(new Date());
  int col=0;
  for(JSONObject f:all){
   if(tab!=0&&FileFilter.kind(f.optString("name"))!=tab)continue;
   String date=fmt.format(new Date(f.optLong("time")));
   if(!last.equals(date)){last=date;col=0;rows.add(today.equals(date)?"今天":yesterday.equals(date)?"昨天":date);}
   if(col==0)rows.add(new int[]{shown.size(),0});
   ((int[])rows.get(rows.size()-1))[1]++;
   shown.add(f);col=(col+1)%columns;
  }
 }
 public int getCount(){return rows.size();}
 public Object getItem(int i){return rows.get(i);}
 public long getItemId(int i){return i;}
 public View getView(int i,View unused,ViewGroup parent){
  return render(rows.get(i),shown,parent,false);
 }
 View render(Object item,ArrayList<JSONObject> shown,ViewGroup parent,boolean previewOnly){
  if(item instanceof String){
   TextView label=a.txt((String)item,14,a.INK,true);a.pad(label,4,10);return label;
  }
  int start=((int[])item)[0],end=start+((int[])item)[1];
  LinearLayout line=a.box(false);
  int size=Math.max(1,(parent.getWidth()>0?parent.getWidth():pane.page.width-a.dp(20))/columns);
  for(int n=0;n<columns;n++){
   if(start+n>=end){line.addView(new Space(a),size,size);continue;}
   JSONObject f=shown.get(start+n);
   FrameLayout cell=new FrameLayout(a);a.pad(cell,2,2);line.addView(cell,size,size);
   ImageView picture=new ImageView(a);picture.setBackground(a.bg(a.LIGHT,7));picture.setClipToOutline(true);
   boolean video=Clip.video(f.optString("name"));
   picture.setImageDrawable(a.ui.icon(video?"play":"image",a.GREY,24));picture.setScaleType(ImageView.ScaleType.CENTER);
   cell.addView(picture,-1,-1);
   String label=video?"视频":"图片";
   cell.setContentDescription((f.optBoolean("uploaded")?"我上传的":"")+label+" "+(start+n+1));
   if(f.optBoolean("uploaded"))badge(cell,"↑",Gravity.START|Gravity.TOP);
   TextView time=video?badge(cell,"▶",Gravity.END|Gravity.BOTTOM):null;
   if(multi){
    boolean checked=selected.contains(f);cell.setSelected(checked);
    badge(cell,checked?"✓":"○",Gravity.END|Gravity.TOP).setBackground(a.bg(checked?a.BLUE:0x85000000,13));
    picture.setAlpha(checked?.68f:1f);
   }
   cell.setOnClickListener(v->{if(saving)return;if(multi)toggle(f);else preview(f);});
   cell.setOnLongClickListener(v->{if(!saving){multi=true;toggle(f);}return true;});
   if(previewOnly){
    Bitmap cached=a.media.thumbnails.get(key(f,a.version));
    if(cached!=null)paint(picture,cached,time,f.optInt("seconds"));
   }else thumb(picture,f,time);
  }
  return line;
 }
 TextView badge(FrameLayout cell,String label,int gravity){
  TextView t=a.txt(label,12,Color.WHITE,true);a.pad(t,7,3);t.setBackground(a.bg(0xa0000000,12));
  FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,gravity);lp.setMargins(10,10,10,10);cell.addView(t,lp);return t;
 }
 void toggle(JSONObject f){if(!selected.remove(f))selected.add(f);controls();notifyDataSetChanged();}
 String key(JSONObject f,int rev){return "album:"+rev+":"+pane.thread+":"+f.optLong("pos")+":"+f.optInt("index")+":"+f.optLong("size");}
 void thumb(ImageView view,JSONObject f,TextView time){
  Link link=a.link;int rev=a.version;
  String key=key(f,rev);
  Bitmap cached=a.media.thumbnails.get(key);
  if(cached!=null){paint(view,cached,time,f.optInt("seconds"));return;}
  view.post(()->{
   if(!pane.live()||!view.isAttachedToWindow()||a.previews.isShutdown())return;
   a.previews.execute(()->{
    if(!view.isAttachedToWindow()||a.version!=rev)return;
    try{
     JSONObject req=new JSONObject(f.toString()).put("thumbnail",true);
     Bitmap pic;int duration=0;
     try{
      JSONObject out=link.post("/media",req);duration=out.optInt("seconds");
      pic=a.media.decode(android.util.Base64.decode(out.getString("data"),0),360);
     }catch(Exception noPoster){
      if(time!=null||f.optLong("size")>2097152)return;
      pic=a.media.decode(a.media.bytes(link,"/media",f),360);
     }
     if(pic==null||a.version!=rev)return;
     Bitmap image=pic;int seconds=duration;
     a.h.post(()->{
      if(!pane.live()||a.version!=rev)return;
      a.media.thumbnails.put(key,image);
      try{f.put("seconds",seconds);}catch(JSONException ignored){}
      if(view.isAttachedToWindow())paint(view,image,time,seconds);
     });
    }catch(Exception ignored){}
   });
  });
 }
 void paint(ImageView view,Bitmap image,TextView time,int seconds){
  view.setScaleType(ImageView.ScaleType.CENTER_CROP);view.setImageBitmap(image);
  if(time!=null&&seconds>0)time.setText(String.format(Locale.ROOT,"▶ %d:%02d",seconds/60,seconds%60));
 }
 void preview(JSONObject f){
  a.media.fetch("/media",f,f.optString("name"),true,new ArrayList<>(shown));
 }
 static void locate(Main a,JSONObject item){
  if(!a.thread.equals(item.optString("id"))||a.timeline==null)return;
  a.media.close();a.studio.close();a.timeline.explicitJump=true;
  a.ws.target=item.optLong("pos");a.ws.locate();a.refresh();
 }
 void save(){
  if(selected.isEmpty()||saving)return;
  if(Build.VERSION.SDK_INT<29){
   if(selected.size()>1){a.toast("Android 9 请逐项另存");return;}
   JSONObject f=selected.iterator().next();a.media.fetch("/media",f,f.optString("name"),false);return;
  }
  ArrayList<JSONObject> batch=new ArrayList<>(selected);
  Link link=a.link;int version=a.version;
  saving=true;select.setEnabled(false);footer.setEnabled(false);footer.setText("正在保存…");
  a.media.worker.execute(()->{

   for(JSONObject f:batch){
    if(a.version!=version||a.link!=link||!list.isAttachedToWindow())break;
    try{
     Link copy=new Link(link.base,link.pin);copy.token=link.token;
     File file=Transfers.download(a,copy,f,()->a.version==version&&a.link==link&&list.isAttachedToWindow());
     publish(file,f.optString("name"));
     a.h.post(()->{selected.remove(f);footer.setText("已保存 "+(batch.size()-selected.size())+" / "+batch.size());});
    }catch(Exception ignored){}
   }
   a.h.post(()->{
    saving=false;
    if(!pane.live())return;
    if(selected.isEmpty()){selection(false);a.toast("已保存到相册");}
    else{rebuild();a.toast("有 "+selected.size()+" 项未保存，可重试");}
   });
  });
 }
 void publish(File file,String name)throws Exception{
  ContentResolver cr=a.getContentResolver();boolean video=Clip.video(name);
  ContentValues values=new ContentValues();
  values.put(MediaStore.MediaColumns.DISPLAY_NAME,new File(name).getName());
  String mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT));
  if(mime!=null)values.put(MediaStore.MediaColumns.MIME_TYPE,mime);
  values.put(MediaStore.MediaColumns.RELATIVE_PATH,(video?"Movies":"Pictures")+"/Codex LAN");
  values.put(MediaStore.MediaColumns.IS_PENDING,1);
  Uri uri=cr.insert(video?MediaStore.Video.Media.EXTERNAL_CONTENT_URI:MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
  if(uri==null)throw new IOException();
  try{
   try(InputStream in=new FileInputStream(file);OutputStream out=cr.openOutputStream(uri)){Transfers.copy(in,out);}
   values.clear();values.put(MediaStore.MediaColumns.IS_PENDING,0);
   if(cr.update(uri,values,null,null)!=1)throw new IOException();
  }catch(Exception e){cr.delete(uri,null,null);throw e;}
 }
}
