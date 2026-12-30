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
 final TextView[] tabs=new TextView[3];
 final ArrayList<JSONObject> all=new ArrayList<>(),shown=new ArrayList<>();
 final ArrayList<Object> rows=new ArrayList<>();
 final Set<String> seen=new HashSet<>();
 final Set<JSONObject> selected=new LinkedHashSet<>();
 int tab,columns=3,offset;
 boolean loading,failed,multi,saving;
 Album(Main a){
  this.a=a;pane=new ContentPane(a,"会话媒体");pane.body.removeAllViews();
  select=a.button("选择",0,a.BLUE,()->selection(!multi));select.setTextSize(14);a.add(pane.bar,select,64,44);
  LinearLayout rail=a.box(false);rail.setBackground(a.bg(a.LIGHT,14));a.pad(rail,3,3);
  a.add(pane.body,rail,-1,46);
  for(int n=0;n<3;n++){
   int i=n;TextView t=tabs[n]=a.button(new String[]{"全部","图片","视频"}[n],0,a.INK,()->{
    if(saving||tab==i)return;
    tab=i;selection(false);listTop();
   });
   t.setTextSize(14);a.fill(rail,t);
  }
  list=new ListView(a);list.setDivider(null);list.setVerticalScrollBarEnabled(false);
  list.setAdapter(this);a.fill(pane.body,list);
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
 void listTop(){list.setSelection(0);}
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
  if(saving)return;
  footer.setEnabled(multi?!selected.isEmpty():offset>=0&&!loading);
  footer.setVisibility(!multi&&offset<0&&!shown.isEmpty()?View.GONE:View.VISIBLE);
  footer.setText(multi?"保存到相册 · "+selected.size():loading?"正在加载…":failed?"加载失败，点此重试":offset>=0?"查看更早的媒体":"暂无可预览的媒体");
 }
 void rebuild(){
  for(int i=0;i<tabs.length;i++){
   tabs[i].setSelected(i==tab);tabs[i].setBackground(a.ui.touch(i==tab?a.WHITE:0,11));
  }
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
  controls();notifyDataSetChanged();
 }
 public int getCount(){return rows.size();}
 public Object getItem(int i){return rows.get(i);}
 public long getItemId(int i){return i;}
 public View getView(int i,View unused,ViewGroup parent){
  Object item=rows.get(i);
  if(item instanceof String){
   TextView label=a.txt((String)item,14,a.INK,true);a.pad(label,4,10);return label;
  }
  int start=((int[])item)[0],end=start+((int[])item)[1];
  LinearLayout line=a.box(false);
  int size=Math.max(1,parent.getWidth()/columns);
  for(int n=0;n<columns;n++){
   if(start+n>=end){line.addView(new Space(a),size,size);continue;}
   JSONObject f=shown.get(start+n);
   FrameLayout cell=new FrameLayout(a);a.pad(cell,2,2);line.addView(cell,size,size);
   ImageView picture=new ImageView(a);picture.setBackgroundColor(a.LIGHT);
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
   thumb(picture,f,time);
  }
  return line;
 }
 TextView badge(FrameLayout cell,String label,int gravity){
  TextView t=a.txt(label,12,Color.WHITE,true);a.pad(t,7,3);t.setBackground(a.bg(0xa0000000,12));
  FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,gravity);lp.setMargins(10,10,10,10);cell.addView(t,lp);return t;
 }
 void toggle(JSONObject f){if(!selected.remove(f))selected.add(f);controls();notifyDataSetChanged();}
 void thumb(ImageView view,JSONObject f,TextView time){
  Link link=a.link;int rev=a.version;
  String key="album:"+rev+":"+pane.thread+":"+f.optLong("pos")+":"+f.optInt("index")+":"+f.optLong("size");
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
