package lan.codex.mobile;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import android.graphics.*;
import android.text.*;
import android.text.style.*;
import java.util.*;import java.util.function.Consumer;
import org.json.*;
import static lan.codex.mobile.Workspace.obj;

final class FileDesk {
 final Main a;final Workspace w;
 Intent shared;Dialog document;
 FileDesk(Main a){this.a=a;w=a.ws;}
 void review(){
  a.studio.menu("文件与代码审查","code file tasks |folder search chat clock |branch quote code",new String[]{"本轮修改","工作区 · 未暂存","已暂存","项目文件树","@ 搜索并引用文件","会话附件","下载记录","Git 分支、提交与工作树","汇总评注到输入框","比较本地分支与 HEAD"},i->{
   if(i==9)w.api("/review",obj("id",a.thread,"op","git"),r->{
    String[] choices=r.optString("refs").trim().split("\n");if(choices[0].isEmpty()){a.toast("暂无本地分支");return;}
    w.menu("基准分支 → HEAD（不含未提交修改）",choices,j->browse("changes","",choices[j],false,0));
   });
   if(i==7)a.mobile.git();if(i==8)a.mobile.publish();
   if(i==0){turn();return;}
   if(i<3)browse("changes","","",i==2,0);
   if(i==3)browse("tree","","",false,0);
   if(i==4)find();if(i==5)attachments(0);if(i==6)history();
  });
 }
 void turn(){
  w.api("/turnfiles",obj("id",a.thread,"turn",a.turn),r->{
   JSONArray rows=r.optJSONArray("rows");if(rows.length()==0){a.toast("本轮没有文件变更");return;}
   String[] names=new String[rows.length()];for(int i=0;i<names.length;i++){JSONObject row=rows.optJSONObject(i);int adds=0,deletes=0;for(String line:row.optString("diff").split("\n")){if(line.startsWith("+")&&!line.startsWith("+++"))adds++;if(line.startsWith("-")&&!line.startsWith("---"))deletes++;}names[i]="+"+adds+"  −"+deletes+"    "+row.optString("path");}
   w.menu("本轮修改 · "+names.length+" 项",names,i->{JSONObject f=rows.optJSONObject(i);document(f.optString("path"),f.optString("diff"),true,null);});
  });
 }
 void find(){w.input("搜索项目文件名","",q->browse("search","",q,false,0));}
 void browse(String op,String path,String query,boolean staged,int offset){
  boolean branch=op.equals("changes")&&!query.isEmpty();
  JSONObject request=obj("id",a.thread,"op",op,"path",path,"query",query,"staged",staged,"offset",offset);
  if(branch)try{request.put("baseRef",query);}catch(Exception e){return;}
  w.api("/review",request,r->{
   JSONArray rows=r.optJSONArray("rows");ArrayList<String> names=new ArrayList<>();boolean up=!path.isEmpty();
   if(up)names.add("‹  上一级");
   for(int i=0;i<rows.length();i++){
    JSONObject f=rows.optJSONObject(i);String p=f.optString("path");
    names.add((f.optBoolean("dir")?"▸  ":f.optBoolean("new")?"新增   ":f.has("plus")?"+"+f.optString("plus")+"  −"+f.optString("minus")+"   ":"")+p.substring(Math.min(p.length(),up?path.length()+1:0)));
   }
   if(offset+rows.length()<r.optInt("total"))names.add("下一页");
   if(names.isEmpty()){a.toast("暂无匹配文件");return;}
   w.menu(branch?query+" → HEAD":op.equals("changes")?(staged?"已暂存":"工作区"):up?path:"项目文件",names.toArray(new String[0]),i->{
    if(up&&i==0){browse("tree",path.contains("/")?path.substring(0,path.lastIndexOf('/')):"","",false,0);return;}
    int pos=i-(up?1:0);if(pos>=rows.length()){browse(op,path,query,staged,offset+rows.length());return;}
    JSONObject f=rows.optJSONObject(pos);String name=f.optString("path");
    if(f.optBoolean("dir")){browse("tree",name,"",false,0);return;}
    boolean diff=f.has("plus");
    w.menu(name,branch?new String[]{"查看差异","引用路径"}:diff?new String[]{"查看差异","查看文件","引用路径"}:new String[]{"查看文件","引用路径"},j->{
     if(j==(branch?1:diff?2:1)){if(a.editor.getText().toString().endsWith("@"))a.editor.append(name+" ");else w.insert("@"+name+" ");return;}
     boolean compare=diff&&j==0;
     if(!compare&&f.has("size")){
      String base=name.substring(name.lastIndexOf('/')+1);
      a.media.fetch("/media",obj("id",a.thread,"projectPath",name,"name",base,"size",f.optLong("size")),base,true);return;
     }
     w.api("/review",branch?obj("id",a.thread,"op","diff","path",name,"baseRef",query):obj("id",a.thread,"op",compare?"diff":"read","path",name,"staged",staged),data->document(name,data.optString("data"),compare,null));
    });
   });
  });
 }
 void document(String title,String value,boolean diff,Runnable next){
  if(document!=null)document.dismiss();
  Dialog d=document=new Dialog(a,a.dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  LinearLayout box=a.box(true);box.setBackgroundColor(a.WHITE);a.pad(box,12,24);
  LinearLayout bar=a.box(false);a.add(bar,a.ui.action("back","返回",22,a.INK,d::dismiss),42,42);
  TextView label=a.txt(title,15,a.INK,true);a.pad(label,10,5);a.one(label);a.fill(bar,label);
  a.add(bar,a.button("引用",a.LIGHT,a.GREEN,()->{d.dismiss();w.insert("@"+title+" ");}),64,42);box.addView(bar);
  EditText search=a.input("查找内容，或 #行号");a.gap(box,10);a.add(box,a.ui.search(search,()->search.setText("")),-1,46);a.gap(box,8);
  ScrollView sc=new ScrollView(a);HorizontalScrollView hor=new HorizontalScrollView(a);TextView text=a.txt("",14,a.INK,false);text.setTypeface(Typeface.MONOSPACE);text.setTextIsSelectable(true);a.pad(text,8,12);hor.addView(text);sc.addView(hor);a.fill(box,sc);
  TextView wrap=a.button("换行",a.LIGHT,a.INK,()->{boolean enable=text.getMaxWidth()==Integer.MAX_VALUE||text.getMaxWidth()<0;text.setMaxWidth(enable?Math.max(a.dp(180),sc.getWidth()-a.dp(8)):Integer.MAX_VALUE);text.requestLayout();});
  a.add(bar,wrap,58,42);
  String[] lines=value.split("\n",-1);int[] page={0},found={-1};boolean[] folded={false};
  int[] source=new int[lines.length];int lineNo=0;
  for(int n=0;n<lines.length;n++){String l=lines[n];if(diff&&l.startsWith("@@")){
   java.util.regex.Matcher m=java.util.regex.Pattern.compile("[+]([0-9]+)").matcher(l);
   if(m.find())try{lineNo=Integer.parseInt(m.group(1));}catch(Exception ignored){}continue;
  }if(!diff)source[n]=n+1;else if(lineNo>0&&!l.startsWith("-"))source[n]=lineNo++;}
  LinearLayout nav=a.box(false);
  Runnable draw=()->{
   SpannableStringBuilder out=new SpannableStringBuilder();String needle=search.getText().toString().toLowerCase(Locale.ROOT);
   int top=0,skip=0;
   for(int i=page[0];i<Math.min(lines.length,page[0]+300);i++){
    String line=lines[i];if(folded[0]&&line.startsWith(" ")&&i!=found[0]){skip++;continue;}
    if(skip>0){out.append("    … "+skip+" 行上下文\n");skip=0;}
    int start=out.length();if(i==found[0])top=start;
    out.append(String.format(Locale.ROOT,"%5s  ",source[i]==0?"·":Integer.toString(source[i]))).append(line).append("\n");
    int color=line.startsWith("+")?a.GREEN:line.startsWith("-")?0xffdc584f:line.startsWith("@@")?a.BLUE:a.INK;
    if(diff)out.setSpan(new ForegroundColorSpan(color),start,out.length(),33);
    else{
     java.util.regex.Matcher m=Markdown.tokens.matcher(line);
     while(m.find())out.setSpan(new ForegroundColorSpan(m.group(1)!=null?a.GREY:m.group(2)!=null?a.GREEN:a.BLUE),out.length()-line.length()-1+m.start(),out.length()-line.length()-1+m.end(),33);
    }
    if(i==found[0]||!needle.isEmpty()&&line.toLowerCase(Locale.ROOT).contains(needle))out.setSpan(new BackgroundColorSpan(0x66e8ac23),start,out.length(),33);
   }
   text.setText(out);int selected=top;sc.post(()->{if(text.getLayout()!=null)sc.scrollTo(0,text.getLayout().getLineTop(text.getLayout().getLineForOffset(selected)));});
  };
  Consumer<Integer> jump=direction->{
   String term=search.getText().toString().toLowerCase(Locale.ROOT);
   if(term.matches("#[1-9][0-9]{0,7}")){
    int line=Integer.parseInt(term.substring(1));for(int i=0;i<source.length;i++)if(source[i]==line){found[0]=i;page[0]=i/300*300;draw.run();return;}
    a.toast("当前内容不含此行");return;
   }
   if(term.isEmpty()){
    if(direction>0&&page[0]+300>=lines.length&&next!=null){d.dismiss();next.run();return;}
    page[0]=Math.max(0,Math.min((lines.length-1)/300*300,page[0]+300*direction));found[0]=-1;draw.run();return;
   }
   for(int k=1;k<=lines.length;k++){int i=Math.floorMod(found[0]+direction*k,lines.length);if(lines[i].toLowerCase(Locale.ROOT).contains(term)){found[0]=i;page[0]=i/300*300;draw.run();return;}}a.toast("未找到");
  };
  search.setOnEditorActionListener((v,i,e)->{jump.accept(1);return true;});
  for(int step:new int[]{-1,1})a.fill(nav,a.button(step<0?"上一个":"下一个",a.LIGHT,a.INK,()->jump.accept(step)));
  if(diff)a.fill(nav,a.button("折叠",a.LIGHT,a.INK,()->{folded[0]=!folded[0];draw.run();}));
  a.fill(nav,a.button("评注",a.INK,a.WHITE,()->{
   int l=text.getSelectionStart(),r=text.getSelectionEnd();
   String part="";
   if(l>=0&&r>l){String s=text.getText().toString();part=s.substring(s.lastIndexOf('\n',l-1)+1,r);}
   else if(found[0]>=0)part=source[found[0]]+"  "+lines[found[0]];
   a.mobile.annotate(title,part,d::dismiss);
  }));
  a.add(box,nav,-1,54);for(int i=0;i<nav.getChildCount();i++)nav.getChildAt(i).setMinimumHeight(a.dp(44));
  draw.run();d.setContentView(box);d.show();
 }
 void attachments(long before){
  w.api("/attachments",obj("id",a.thread,"before",before),r->{
   JSONArray arr=r.optJSONArray("rows");String[] names=new String[arr.length()+(r.has("before")?1:0)];
   for(int i=0;i<arr.length();i++)names[i]=arr.optJSONObject(i).optString("name");
   if(r.has("before"))names[arr.length()]="继续向前查找";
   if(names.length==0){a.toast("无可下载的附件");return;}
   w.menu("会话附件",names,i->{if(i==arr.length()){attachments(r.optLong("before"));return;}JSONObject f=arr.optJSONObject(i);a.media.fetch("/media",f,f.optString("name"),true);});
  });
 }
 void history(){
  JSONArray arr=w.array("downloads");if(arr.length()==0){a.toast("暂无下载记录");return;}
  String[] names=new String[arr.length()];for(int i=0;i<arr.length();i++)names[i]=arr.optJSONObject(i).optString("name");
  w.menu("下载记录 · 重新打开",names,i->{JSONObject f=arr.optJSONObject(i);a.media.fetch("/media",f,f.optString("name"),true);});
 }
 void incoming(Intent it){
  if(it==null||!(Intent.ACTION_SEND.equals(it.getAction())||Intent.ACTION_SEND_MULTIPLE.equals(it.getAction())))return;
  shared=it;a.setIntent(new Intent(a,Main.class));a.toast("打开目标会话后确认添加分享内容");
 }
 void applyShare(){
  Intent it=shared;if(it==null){a.toast("暂无分享内容");return;}
  if(a.editor==null||w.locked)return;
  String id=a.thread;
  w.confirm("将分享内容加入「"+a.title+"」草稿？",()->{
   if(!a.thread.equals(id)||a.composer==null)return;
   shared=null;CharSequence s=it.getCharSequenceExtra(Intent.EXTRA_TEXT);if(s!=null)w.insert(s.toString());
   if(it.getClipData()!=null)a.media.clip(it.getClipData());
   else if(it.getParcelableExtra(Intent.EXTRA_STREAM) instanceof Uri)a.composer.result(it.getType()!=null&&it.getType().startsWith("image/")?41:42,new Intent().setData(it.getParcelableExtra(Intent.EXTRA_STREAM)));
  });
 }
}
