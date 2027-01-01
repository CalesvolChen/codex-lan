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
 void document(String title,String value,boolean diff,Runnable next){
  if(document!=null)document.dismiss();
  Dialog d=document=new Dialog(a,a.dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  LinearLayout box=a.box(true);box.setBackgroundColor(a.WHITE);a.pad(box,12,24);
  LinearLayout bar=a.box(false);a.add(bar,a.ui.action("back","返回",22,a.INK,d::dismiss),42,42);
  TextView label=a.txt(title,15,a.INK,true);a.pad(label,10,5);a.one(label);a.fill(bar,label);
  a.add(bar,a.button("引用",a.LIGHT,a.GREEN,()->{d.dismiss();a.studio.close();w.insert("@"+title+" ");}),64,42);box.addView(bar);
  EditText search=a.input("查找内容，或 #行号");a.gap(box,10);a.add(box,a.ui.search(search,()->search.setText("")),-1,46);a.gap(box,8);
  ScrollView sc=new ScrollView(a);HorizontalScrollView hor=new HorizontalScrollView(a);TextView text=a.txt("",14,a.INK,false);text.setTypeface(Typeface.MONOSPACE);text.setTextIsSelectable(true);a.pad(text,8,12);hor.addView(text);sc.addView(hor);a.fill(box,sc);
  TextView wrap=a.button("换行",a.LIGHT,a.INK,()->{});
  Ui.click(wrap,v->{
   boolean enable=!wrap.isSelected();wrap.setSelected(enable);
   wrap.setText(enable?"不换行":"换行");wrap.setTextColor(enable?a.BLUE:a.INK);
   hor.scrollTo(0,0);text.setMaxWidth(enable?Math.max(1,sc.getWidth()):Integer.MAX_VALUE);
  });
  sc.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
   if(wrap.isSelected()&&r-l!=or-ol)text.setMaxWidth(Math.max(1,r-l));
  });
  a.space(bar,8);a.add(bar,wrap,74,42);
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
   if(skip>0)out.append("    … "+skip+" 行上下文\n");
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
  for(int step:new int[]{-1,1}){
   if(step>0)a.space(nav,8);
   a.fill(nav,a.button(step<0?"上一个":"下一个",a.LIGHT,a.INK,()->jump.accept(step)));
  }
  if(diff){
   TextView fold=a.button("折叠",a.LIGHT,a.INK,()->{});
   Ui.click(fold,v->{
    folded[0]=!folded[0];fold.setSelected(folded[0]);
    fold.setText(folded[0]?"展开":"折叠");fold.setTextColor(folded[0]?a.BLUE:a.INK);draw.run();
   });
   a.space(nav,8);a.fill(nav,fold);
  }
  a.add(box,nav,-1,54);for(int i=0;i<nav.getChildCount();i+=2)nav.getChildAt(i).setMinimumHeight(a.dp(44));
  draw.run();d.setContentView(box);d.show();
 }
 void incoming(Intent it){
  if(it==null||!(Intent.ACTION_SEND.equals(it.getAction())||Intent.ACTION_SEND_MULTIPLE.equals(it.getAction())))return;
  shared=it;a.setIntent(new Intent(a,Main.class));a.toast("打开目标会话后确认添加分享内容");
 }
 void applyShare(){
  Intent it=shared;if(it==null){a.toast("暂无分享内容");return;}
  if(a.editor==null||w.locked)return;
  if(a.mobile.viewOnly||a.restricted&&it.getParcelableExtra(Intent.EXTRA_STREAM)!=null){a.toast("当前权限不支持此分享");return;}
  String id=a.thread;
  w.confirm("将分享内容加入「"+a.title+"」草稿？",()->{
   if(!a.thread.equals(id)||a.composer==null)return;
   shared=null;CharSequence s=it.getCharSequenceExtra(Intent.EXTRA_TEXT);if(s!=null)w.insert(s.toString());
   if(it.getClipData()!=null)a.media.clip(it.getClipData());
   else if(it.getParcelableExtra(Intent.EXTRA_STREAM) instanceof Uri)a.composer.result(it.getType()!=null&&it.getType().startsWith("image/")?41:42,new Intent().setData(it.getParcelableExtra(Intent.EXTRA_STREAM)));
  });
 }
}
