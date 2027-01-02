package lan.codex.mobile;

import android.app.Dialog;
import android.graphics.*;
import android.text.*;
import android.util.Base64;
import android.view.*;
import android.widget.*;
import java.util.function.Consumer;
import org.json.*;
import static lan.codex.mobile.Workspace.obj;

final class Workbench {
 final Main a;
 final Workspace w;
 final int version;
 final String id;
 Dialog d;
 LinearLayout box,bar;
 TextView title;
 Runnable close;
 boolean busy;
 Workbench(Main page){a=page;w=a.ws;version=a.version;id=a.thread;}
 boolean live(){return a.version==version&&id.equals(a.thread)&&!w.locked&&a.resumed&&!a.mobile.readonly;}
 void api(JSONObject data,Consumer<JSONObject> ok){
  if(!live()||busy)return;
  try{data.put("id",id);}catch(Exception e){return;}
  busy=true;
  w.api("/workbench",data,r->{
   busy=false;
   if(!live())return;
   if(r.optBoolean("conflict")){a.toast("电脑端已变化，未覆盖，请重新核对");return;}
   ok.accept(r);
  },()->busy=false);
 }
 void menu(){
  ContentPane p=new ContentPane(a,"开发工作台");
  p.rows("开发工作台",new String[]{"编辑文件\n输入项目相对路径，或在项目文件中长按","新建文件","Git 工作台","交互终端\n接续电脑共享的程序","桌面窗口\n预览或操作已共享的窗口"},false,i->{
   if(!live())return;
   if(i<2)w.input("项目内路径","",path->{if(i==0)open(path);else editor(path,null);});
   else if(i==2)git();
   else stream(i==4);
  });
 }
 void page(String name){
  if(a.files.document!=null)a.files.document.dismiss();
  d=a.files.document=new Dialog(a,a.dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
  box=a.box(true);box.setBackgroundColor(a.WHITE);a.pad(box,12,24);
  bar=a.box(false);a.add(box,bar,-1,48);
  close=d::dismiss;
  a.add(bar,a.ui.action("back","返回",22,a.INK,()->close.run()),44,44);
  title=a.txt(name,15,a.INK,true);a.one(title);a.pad(title,6,0);a.fill(bar,title);
  d.setContentView(box);d.setCanceledOnTouchOutside(false);
 }
 void button(String text,Runnable run){a.add(bar,a.button(text,a.LIGHT,a.BLUE,run),66,44);}
 void confirm(String text,Runnable run){
  new Prompt(a).over(d).setMessage(text).setNegativeButton("取消",null).setPositiveButton("确定",(x,i)->{
   if(live()&&d.isShowing())run.run();
  }).show();
 }
 void open(String path){api(obj("op","open","path",path),r->editor(path,r));}
 void editor(String path,JSONObject src){
  page(path);
  String initial=src==null?"":src.optString("data");
  boolean bom=initial.startsWith("\ufeff"),crlf=initial.contains("\r\n");
  String before=initial.substring(bom?1:0).replace("\r\n","\n");
  EditText e=a.input("文件内容");e.setSingleLine(false);e.setGravity(Gravity.TOP|Gravity.START);
  e.setTypeface(Typeface.MONOSPACE);e.setTextSize(15);e.setText(before);
  e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
  e.setHorizontallyScrolling(true);a.fill(box,e);
  close=()->{if(busy)return;if(before.contentEquals(e.getText()))d.dismiss();else confirm("放弃未保存的编辑？",d::dismiss);};
  d.setOnKeyListener((x,k,event)->{
   if(k!=KeyEvent.KEYCODE_BACK)return false;
   if(event.getAction()==KeyEvent.ACTION_UP)close.run();return true;
  });
  button("定位",()->w.input("行号或行号:列号","",s->{
   try{
    String[] parts=s.split(":");int line=Integer.parseInt(parts[0]),col=parts.length==2?Integer.parseInt(parts[1]):1;
    String text=e.getText().toString();int start=0;
    if(line<1||col<1)throw new IllegalArgumentException();
    for(int i=1;i<line;i++){start=text.indexOf('\n',start)+1;if(start==0)throw new IllegalArgumentException();}
    int end=text.indexOf('\n',start);
    if(col-1>(end<0?text.length():end)-start)throw new IllegalArgumentException();
    e.requestFocus();e.setSelection(start+col-1);
   }catch(Exception ex){a.toast("行号或列号无效");}
  }));
  if(src!=null)button("管理",()->{
   if(!before.contentEquals(e.getText())){a.toast("请先保存编辑");return;}
   new Prompt(a).over(d).setTitle(path).setNegativeButton("取消",null)
    .setPositiveButton("移动或重命名",(x,i)->w.input("新路径",path,to->confirm("移动 "+path+" 到 "+to+"？",
     ()->api(obj("op","move","path",path,"to",to,"stamp",src.optString("stamp")),r->{d.dismiss();a.toast("已移动，重新打开目录可查看");}))))
    .setNeutralButton("删除",(x,i)->confirm("永久删除 "+path+"？此操作无法撤销。",
     ()->api(obj("op","delete","path",path,"stamp",src.optString("stamp")),r->{d.dismiss();a.toast("已删除");}))).show();
  });
  button("保存",()->{
   String text=e.getText().toString();
   if(src!=null&&before.equals(text)){a.toast("没有修改");return;}
   String data=(bom?"\ufeff":"")+(crlf?text.replace("\n","\r\n"):text);
   confirm((src==null?"新建 ":"保存到电脑 ")+path+"？",()->{
    e.setEnabled(false);
    api(obj("op",src==null?"create":"save","path",path,"stamp",src==null?"":src.optString("stamp"),"data",data),
     r->{d.dismiss();a.toast("已保存到电脑");});
    a.h.post(new Runnable(){public void run(){if(!d.isShowing())return;if(busy)a.h.postDelayed(this,200);else e.setEnabled(true);}});
   });
  });
  d.show();
 }
 void git(){
  ContentPane p=new ContentPane(a,"Git 工作台");
  w.api("/review",obj("id",id,"op","git"),r->{
   if(!p.live())return;
   p.rows("Git · "+r.optString("branch"),new String[]{"选择文件暂存","取消暂存","提交暂存区","提交历史","本地和远程分支","新建分支","工作树","切换分支 · 交给 Codex","推送 · 交给 Codex"},false,i->{
    if(!live())return;
    if(i<=1){changes(i==1);return;}
    if(i==2){
     api(obj("op","summary"),s->w.input("提交说明","",message->w.confirm("提交到 "+s.optString("branch")+"？\n"+message+"\n\n全部暂存文件\n"+s.optString("data"),
      ()->api(obj("op","commit","message",message,"stamp",s.optString("stamp")),x->a.toast("已提交")))));return;
    }
    if(i==3){history(0);return;}
    if(i==5){w.input("从 HEAD 新建分支","",n->w.confirm("新建分支 "+n+"？",()->api(obj("op","branch","name",n),x->a.toast("已创建，当前分支未切换"))));return;}
    if(i>=7){
     p.win.dismiss();w.insert(i==7?"请检查工作区和未保存改动，确认安全后切换到分支 ":"请核对当前分支、远端和待推送提交，确认无敏感文件后正常推送，不要强推。");return;
    }
    api(obj("op",i==4?"refs":"trees"),x->a.files.document(i==4?"分支":"工作树",x.optString("data"),false,null));
   });
  },p::failed);
 }
 void history(int offset){
  api(obj("op","log","offset",offset),r->a.files.document("提交历史 · "+(offset+1),r.optString("data"),false,r.optBoolean("more")?()->history(offset+50):null));
 }
 void changes(boolean staged){
  String action=staged?"取消暂存":"暂存";
  w.api("/review",obj("id",id,"op","changes","staged",staged),r->{
   JSONArray rows=r.optJSONArray("rows");
   if(rows==null||rows.length()==0){a.toast("没有变更");return;}
   a.studio.close();
   ContentPane p=new ContentPane(a,action);
   String[] names=new String[rows.length()];
   for(int i=0;i<names.length;i++)names[i]=rows.optJSONObject(i).optString("path");
   p.rows(action,names,true,i->{
    String name=names[i];
    api(obj("op","patch","path",name,"staged",staged),x->{
     page(name);
     TextView t=a.txt(x.optString("data"),14,a.INK,false);t.setTypeface(Typeface.MONOSPACE);t.setTextIsSelectable(true);
     ScrollView scroll=new ScrollView(a);scroll.addView(t);a.fill(box,scroll);
     JSONArray hunks=x.optJSONArray("hunks");
     Consumer<Integer> apply=index->confirm(action+" "+name+"\n"+(index<0?"整个文件":hunks.optString(index))+"？",()->{
      JSONObject request=obj("op",staged?"unstage":"stage","path",name,"staged",staged,"stamp",x.optString("stamp"));
      if(index>=0)try{request.put("hunk",index);}catch(Exception e){return;}
      api(request,ok->{d.dismiss();p.win.dismiss();a.toast("已"+action);});
     });
     if(hunks!=null&&hunks.length()>0)button("选块",()->{
      String[] headers=new String[hunks.length()];
      for(int j=0;j<headers.length;j++)headers[j]=hunks.optString(j);
      w.menu(action+"代码块",headers,apply);
     });
     button(action,()->apply.accept(-1));
     d.show();
    });
   });
  });
 }
 void stream(boolean window){
  page(window?"桌面窗口":"交互终端");
  ImageView image=new ImageView(a);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
  TextView text=a.txt("等待电脑共享…",14,a.INK,false);text.setTypeface(Typeface.MONOSPACE);text.setTextIsSelectable(true);
  ScrollView sc=new ScrollView(a);sc.addView(text);a.fill(box,window?image:sc);
  EditText line=a.input("向共享程序发送一行");line.setSingleLine(true);line.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
  if(!window)a.add(box,line,-1,50);
  class Feed implements Runnable {
   String session="",frame="";
   boolean enabled,armed,polling;
   String touched="";
   TextView action;
   public void run(){
    if(!d.isShowing()||a.version!=version||!id.equals(a.thread))return;
    if(live()&&!polling&&!busy){
     polling=true;
     w.api("/workbench",obj("id",id,"op",window?"screen":"terminal","frame",frame),r->{
      polling=false;if(!d.isShowing())return;
      if(r.optBoolean("offline")){offline();return;}
      if(!session.equals(r.optString("session"))){armed=false;line.setText("");}
      session=r.optString("session");enabled=r.optBoolean("control");
      action.setEnabled(enabled);action.setText(!enabled?"只读":window?(armed?"停止":"操作"):"发送");
      title.setText(window?"桌面窗口":"交互终端");
      if(window){
       if(!frame.equals(r.optString("frame"))){
        byte[] raw=Base64.decode(r.optString("data"),Base64.DEFAULT);
        image.setImageBitmap(BitmapFactory.decodeByteArray(raw,0,raw.length));frame=r.optString("frame");
       }
      }else if(!r.optString("data").contentEquals(text.getText())){
       boolean end=!sc.canScrollVertically(1);text.setText(r.optString("data"));
       if(end)sc.post(()->sc.fullScroll(View.FOCUS_DOWN));
      }
     },()->{polling=false;offline();},true);
    }
    a.h.postDelayed(this,window?900:750);
   }
   void offline(){
    enabled=false;armed=false;action.setEnabled(false);action.setText("未连接");
    title.setText("请在电脑共享项目程序");
    image.setImageDrawable(null);frame="";text.setText("在项目目录运行 desktop/workbench.py 共享终端，详见 README。");
   }
   void send(){
    if(!enabled||session.isEmpty())return;
    if(busy){a.toast("正在发送，请稍候");return;}
    if(window){
     if(armed){armed=false;action.setText("操作");return;}
     String current=session;
     confirm("允许触控此共享窗口？点击会直接传给电脑上的程序。",()->{if(session.equals(current)&&enabled){armed=true;action.setText("停止");}});
    }else{
     String value=line.getText().toString();
     api(obj("op","line","line",value,"session",session),r->{if(value.contentEquals(line.getText()))line.setText("");});
    }
   }
   boolean touch(View v,MotionEvent event){
    if(event.getAction()==MotionEvent.ACTION_DOWN)touched=frame;
    if(event.getAction()==MotionEvent.ACTION_UP&&enabled&&armed&&image.getDrawable()!=null){
     if(busy||!frame.equals(touched)){a.toast("请等待窗口刷新后再点击");return true;}
     Matrix m=new Matrix();if(!image.getImageMatrix().invert(m))return true;
     float[] pt={event.getX(),event.getY()};m.mapPoints(pt);
     float x=pt[0]/image.getDrawable().getIntrinsicWidth(),y=pt[1]/image.getDrawable().getIntrinsicHeight();
     if(x>=0&&y>=0&&x<1&&y<1)api(obj("op","click","session",session,"frame",frame,"x",x,"y",y),r->{a.h.removeCallbacks(this);a.h.postDelayed(this,160);});
    }
    return true;
   }
  }
  Feed feed=new Feed();
  feed.action=a.button("连接中",a.LIGHT,a.BLUE,feed::send);a.add(bar,feed.action,84,44);
  image.setOnTouchListener(feed::touch);
  d.setOnDismissListener(x->a.h.removeCallbacks(feed));
  d.show();feed.run();
 }
}
