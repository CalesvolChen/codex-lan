package lan.codex.mobile;

import android.graphics.*;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.widget.*;

import android.content.Intent;
import android.net.Uri;
import java.util.*;
import java.util.regex.*;
import org.commonmark.node.*;
import org.commonmark.parser.Parser;
import org.commonmark.ext.gfm.strikethrough.*;
import org.commonmark.ext.gfm.tables.*;

final class Markdown {
 static final Parser parser=Parser.builder().includeSourceSpans(org.commonmark.parser.IncludeSourceSpans.BLOCKS).extensions(Arrays.asList(TablesExtension.create(),StrikethroughExtension.create())).build();
 final Main a;
 // Cache by original source. Two formulas can have identical placeholder text.
 static final class Parsed {
  final FormulaText formulas=new FormulaText();
  final Node doc;
  Parsed(String source){doc=parser.parse(formulas.parse(source));}
 }
 static final android.util.LruCache<String,Parsed> parsedBlocks=new android.util.LruCache<String,Parsed>(180000){
  protected int sizeOf(String key,Parsed value){return Math.max(1000,key.length());}
 };
 static Parsed parsed(String source){
  Parsed value=parsedBlocks.get(source);
  if(value==null){
   value=new Parsed(source);
   if(source.length()<=32000)parsedBlocks.put(source,value);
  }
  return value;
 }
 FormulaText math=new FormulaText();
 final boolean progress;
 org.json.JSONObject message;
 final ReplyFiles files=new ReplyFiles();
 final Set<Integer> placed=files.used;
 final ArrayList<org.json.JSONObject> gallery=new ArrayList<>();
 static final class Photo {
  final int index;
  Photo(int i){index=i;}
 }
 Markdown(Main a,boolean progress){this.a=a;this.progress=progress;}
 final int muted=Main.GREY,accent=Main.dark?0xff91b5ff:0xff3368d9;
 TextView text(int size){
  boolean chat=a.screen.equals("chat");
  int sp=chat&&size==16?ReplyRow.font(a):size;
  boolean note=chat&&progress;
  if(note&&size==16)sp=Math.max(14,sp-1);
  TextView v=a.txt("",sp+a.studio.scale,note?a.ui.mix(a.GREY,a.INK,.24f):a.INK,chat&&!note&&size==16);
  if(chat&&size==16)ReplyRow.leading(a,v);
  else v.setLineSpacing(a.dp(4+a.studio.leading),1.08f);
  v.setTextIsSelectable(true);
  if(chat&&a.tablet.landscape())v.setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE);
  return v;
 }
 void gap(LinearLayout l,int n){if(l.getChildCount()>0)a.gap(l,n);}
 static void warm(String source){
  if(source.isEmpty()||source.length()>32000)return;
  try{
   parsed(source);
  }catch(RuntimeException|StackOverflowError ignored){}
 }
 void render(LinearLayout l,String source){
  if(message!=null){
   org.json.JSONArray list=message.optJSONArray("files");
   for(int i=0;list!=null&&i<list.length();i++){
    org.json.JSONObject f=list.optJSONObject(i);
    files.add(f.optString("name"),f.optString("source",""));
   }
  }
  try{Parsed value=parsed(source);math=value.formulas;blocks(l,value.doc,0);}
  catch(RuntimeException|StackOverflowError e){placed.clear();gallery.clear();l.removeAllViews();TextView t=text(16);t.setText(source);l.addView(t);}
 }
 // Parse on the stream reader. Each document is handed to the UI exactly once.
 static final class Draft {
  final String source;
  final FormulaText math=new FormulaText();
  String parsed;
  Node doc;
  Draft(String value){
   source=value;
   try{parsed=math.parse(source);doc=parser.parse(parsed);}
   catch(RuntimeException|StackOverflowError ignored){}
  }
 }
 void incremental(LinearLayout l,Draft draft){
  String source=draft.source;math=draft.math;
  if(draft.doc==null){l.removeAllViews();render(l,source);return;}
  try{
   String parsed=draft.parsed;Node doc=draft.doc;int i=0;
   for(Node n=doc.getFirstChild(),next;n!=null;n=next){
    next=n.getNext();
    java.util.List<SourceSpan> spans=n.getSourceSpans();
    if(spans.isEmpty()||i>400)throw new IllegalArgumentException();
    SourceSpan last=spans.get(spans.size()-1);
    String key=n.getClass().getName()+parsed.substring(spans.get(0).getInputIndex(),last.getInputIndex()+last.getLength());
    if(key.contains(FormulaText.OPEN))key+=math.values.hashCode();
    if(i<l.getChildCount()&&key.equals(l.getChildAt(i).getTag())){i++;continue;}
    int offset=0;
    if(i<l.getChildCount()){
     View old=l.getChildAt(i);
     if(old instanceof LinearLayout)offset=horizontal((LinearLayout)old,null);
     l.removeViewAt(i);
    }
    LinearLayout group=a.box(true);group.setTag(key);
    group.setPadding(0,i==0?0:a.dp(n instanceof Heading?19:11),0,0);
    Document one=new Document();one.appendChild(n);blocks(group,one,0);
    l.addView(group,i++,new LinearLayout.LayoutParams(-1,-2));
    if(offset>0)horizontal(group,offset);
   }
   if(l.getChildCount()>i)l.removeViews(i,l.getChildCount()-i);
  }catch(RuntimeException|StackOverflowError e){l.removeAllViews();render(l,source);}
 }
 int horizontal(ViewGroup root,Integer pos){
  for(int i=0;i<root.getChildCount();i++){
   View v=root.getChildAt(i);
   if(v instanceof HorizontalScrollView){
    if(pos!=null)v.post(()->v.scrollTo(pos,0));
    return v.getScrollX();
   }
   if(v instanceof ViewGroup){int n=horizontal((ViewGroup)v,pos);if(n>0)return n;}
  }
  return 0;
 }
 void blocks(LinearLayout l,Node parent,int depth){
  if(depth>20)throw new IllegalArgumentException();
  for(Node n=parent.getFirstChild();n!=null;n=n.getNext()){
   if(n instanceof ThematicBreak){gap(l,16);a.line(l);a.gap(l,5);continue;}
   gap(l,n instanceof Heading?19:11);
   if(n instanceof Paragraph&&message!=null&&n.getFirstChild()==n.getLastChild()&&n.getFirstChild() instanceof Text){
    String marker=((Text)n.getFirstChild()).getLiteral().trim();
    if(marker.startsWith("\uE200visualize\uE202")&&marker.endsWith("\uE201")){
     Visualization.add(a,l,message,marker);continue;
    }
   }
   if(n instanceof Paragraph&&message!=null&&n.getFirstChild()==n.getLastChild()&&Clip.inline(a.media,l,message,n.getFirstChild(),placed))continue;
   if(n instanceof FencedCodeBlock){
    FencedCodeBlock f=(FencedCodeBlock)n;
    String lang=f.getInfo().trim().split("\\s+")[0].toLowerCase(Locale.ROOT);
    if(Arrays.asList("mermaid","math","latex","tex").contains(lang)&&f.getClosingFenceLength()!=null){
     a.figures.block(l,f.getLiteral().trim(),lang.equals("mermaid"));continue;
    }
    code(l,f.getInfo().trim().split("\\s+")[0],f.getLiteral());
   }else if(n instanceof IndentedCodeBlock)code(l,"",((IndentedCodeBlock)n).getLiteral());
   else if(n instanceof TableBlock)table(l,n);
   else if(n instanceof BlockQuote){
    LinearLayout quote=a.box(false);quote.setGravity(Gravity.TOP);
    View rail=new View(a);rail.setBackground(a.bg(a.ui.mix(a.WHITE,a.INK,.24f),3));a.add(quote,rail,3,-1);a.space(quote,13);
    LinearLayout inner=a.box(true);a.fill(quote,inner);blocks(inner,n,depth+1);a.add(l,quote,-1,-2);
   }else if(n instanceof ListBlock){
    boolean numbered=n instanceof OrderedList;
    int number=numbered?((OrderedList)n).getStartNumber():0;
    for(Node item=n.getFirstChild();item!=null;item=item.getNext()){
     if(item!=n.getFirstChild())a.gap(l,((ListBlock)n).isTight()?5:9);
     LinearLayout line=a.box(false);line.setGravity(Gravity.TOP);
     TextView marker=text(16);marker.setText(numbered?(number++)+".":depth>0?"◦":"•");marker.setGravity(Gravity.CENTER_HORIZONTAL);
     marker.setMinWidth(a.dp(numbered?28:21));a.add(line,marker,-2,-2);a.space(line,4);
     LinearLayout child=a.box(true);a.fill(line,child);blocks(child,item,depth+1);a.add(l,line,-1,-2);
    }
   }else{
    if(n instanceof Paragraph&&n.getFirstChild() instanceof Text&&n.getFirstChild()==n.getLastChild()){
     Matcher token=FormulaText.token.matcher(((Text)n.getFirstChild()).getLiteral().trim());
     if(token.matches()&&math.get(token)!=null){a.figures.block(l,math.get(token),false);continue;}
    }
    int h=n instanceof Heading?((Heading)n).getLevel():0;
    TextView t=text(h==0?16:h==1?24:h==2?21:h==3?18:16);
    if(h>0)t.setTypeface(Typeface.DEFAULT_BOLD);
    if(n instanceof HtmlBlock)t.setText(((HtmlBlock)n).getLiteral());
    else if(n instanceof Paragraph&&message!=null&&!files.names.isEmpty()){
     paragraph(l,n);continue;
    }else rich(t,n);
    a.add(l,t,-1,-2);
   }
  }
 }
 // Split styled text only at resolved image nodes. Do not mutate cached CommonMark trees.
 boolean paragraphMode;
 void paragraph(LinearLayout l,Node parent){
  SpannableStringBuilder s=new SpannableStringBuilder();
  paragraphMode=true;try{inline(parent,s,0);}finally{paragraphMode=false;}
  Photo[] photos=s.getSpans(0,s.length(),Photo.class);
  Arrays.sort(photos,Comparator.comparingInt(s::getSpanStart));
  int from=0;
  for(Photo photo:photos){
   int at=s.getSpanStart(photo);
   fragment(l,s,from,at);
   gap(l,9);
   a.media.attach(l,message,false,null,gallery,photo.index);
   from=at+1;
   if(from<s.length())a.gap(l,9);
  }
  fragment(l,s,from,s.length());
 }
 void fragment(LinearLayout l,SpannableStringBuilder s,int start,int end){
  while(start<end&&Character.isWhitespace(s.charAt(start)))start++;
  while(end>start&&Character.isWhitespace(s.charAt(end-1)))end--;
  if(start==end)return;
  TextView t=text(16);
  styled(t,new SpannableStringBuilder(s,start,end));a.add(l,t,-1,-2);
 }
 void rich(TextView view,Node parent){
  SpannableStringBuilder s=new SpannableStringBuilder();inline(parent,s,0);
  styled(view,s);
 }
 void styled(TextView view,SpannableStringBuilder s){
  ArrayList<Runnable> jobs=new ArrayList<>();
  Matcher token=FormulaText.token.matcher(s.toString());
  int offset=0;
  while(token.find()){
   String expr=math.get(token);if(expr==null)continue;
   int start=token.start()+offset,end=start+expr.length();
   s.replace(start,token.end()+offset,expr);offset+=expr.length()-token.group().length();
   jobs.add(()->a.figures.request("inline",expr,r->{
    if(r==null||r.w>390)return;
    s.setSpan(new Equation(r),start,end,33);view.setText(s);
   }));
  }
  view.setText(s);for(Runnable task:jobs)task.run();
  if(s.getSpans(0,s.length(),ClickableSpan.class).length>0){
   view.setLinksClickable(true);
   view.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
  }
 }
 static class Equation extends ReplacementSpan{
  final Figures.Result result;
  Equation(Figures.Result r){result=r;}
  public int getSize(Paint p,CharSequence s,int start,int end,Paint.FontMetricsInt fm){
   float factor=p.getTextSize()/17f;
   if(fm!=null){
    fm.ascent=fm.top=Math.min(fm.ascent,-(int)Math.ceil((result.h-result.depth)*factor));
    fm.descent=fm.bottom=Math.max(fm.descent,(int)Math.ceil(result.depth*factor));
   }
   return (int)Math.ceil(result.w*factor)+4;
  }
  public void draw(Canvas c,CharSequence s,int start,int end,float x,int top,int y,int bottom,Paint p){
   float factor=p.getTextSize()/17f;
   float b=y+(float)result.depth*factor;
   Paint ink=new Paint(Paint.FILTER_BITMAP_FLAG);
   if(Main.dark)ink.setColorFilter(new android.graphics.PorterDuffColorFilter(Main.INK,android.graphics.PorterDuff.Mode.SRC_IN));
   c.drawBitmap(result.bitmap,null,new RectF(x+2,b-(float)result.h*factor,x+2+(float)result.w*factor,b),ink);
  }
 }
 void inline(Node parent,SpannableStringBuilder s,int depth){
  if(depth>40)throw new IllegalArgumentException();
  for(Node n=parent.getFirstChild();n!=null;n=n.getNext()){
   int start=s.length();Object style=null;
   if(n instanceof Text){
    s.append(((Text)n).getLiteral());
    if(!(parent instanceof org.commonmark.node.Link))DevPreview.links(a,s,start);
   }
   else if(n instanceof SoftLineBreak||n instanceof HardLineBreak)s.append('\n');
   else if(n instanceof HtmlInline)s.append(((HtmlInline)n).getLiteral());
   else if(n instanceof Code){
    s.append(((Code)n).getLiteral());style=new TypefaceSpan("monospace");
    if(!(parent instanceof org.commonmark.node.Link))DevPreview.links(a,s,start);
    s.setSpan(new BackgroundColorSpan(Main.LIGHT),start,s.length(),33);
   }else{
    int index=(paragraphMode||n instanceof org.commonmark.node.Link)?files.resolve(n):-1;
    if(index>=0&&n instanceof Image){
     placed.add(index);s.append('\ufffc');s.setSpan(new Photo(index),start,start+1,33);continue;
    }
    if(n instanceof Image)s.append("〔图片〕");
    inline(n,s,depth+1);
    if(n instanceof StrongEmphasis)style=new StyleSpan(Typeface.BOLD);
    else if(n instanceof Emphasis)style=new StyleSpan(Typeface.ITALIC);
    else if(n instanceof Strikethrough)style=new StrikethroughSpan();
    else if(n instanceof org.commonmark.node.Link){
     String url=((org.commonmark.node.Link)n).getDestination();
     Uri uri=Uri.parse(url);
     if(index>=0&&s.length()>start){
      placed.add(index);
      org.json.JSONObject f=message.optJSONArray("files").optJSONObject(index);
      String name=f.optString("name");
      org.json.JSONObject b=Workspace.obj("id",a.thread,"pos",message.optLong("pos"),"index",index,"name",name,"webPath",f.optString("webPath"),"size",f.optLong("size"));
      style=new ClickableSpan(){
       public void updateDrawState(TextPaint p){p.setColor(accent);p.setUnderlineText(false);}
       public void onClick(View v){Ui.tap(v);a.media.fetch("/media",b,name,true);}
      };
     }else if(("https".equals(uri.getScheme())||"http".equals(uri.getScheme()))&&uri.getHost()!=null){
      style=new ClickableSpan(){
       public void updateDrawState(TextPaint p){p.setColor(accent);p.setUnderlineText(true);}
       public void onClick(View v){Ui.tap(v);if(DevPreview.local(uri)){DevPreview.open(a,a.thread,null,uri);return;}new Prompt(a).setTitle("在浏览器中打开？").setMessage(url)
        .setNegativeButton("取消",null).setPositiveButton("打开",(d,i)->{try{a.startActivity(new Intent(Intent.ACTION_VIEW,uri));}catch(Exception e){a.toast("无法打开链接");}}).show();}
      };
     }else style=new ClickableSpan(){
      public void updateDrawState(TextPaint p){p.setColor(accent);p.setUnderlineText(false);}
      public void onClick(View v){
       Ui.tap(v);
       new Prompt(a).setTitle("无法打开链接").setMessage("文件可能已移走、未共享，或链接格式不受支持。请刷新会话，或请对方重新提供文件。").setPositiveButton("知道了",null).show();
      }
     };
    }
   }
   if(style!=null&&s.length()>start)s.setSpan(style,start,s.length(),33);
  }
 }
 static final Pattern tokens=Pattern.compile("(?m)(//[^\\n]*|#[^\\n]*)|(\"[^\"\\n]*\"|'[^'\\n]*')|\\b(def|class|function|return|var|const|let|import|from|as|for|in|if|else|elif|while|try|except|true|false|null|None|True|False|public|private|void|new|async|await|print|int|String)\\b|\\b[0-9]+(?:[.][0-9]+)?\\b");
 void code(LinearLayout l,String lang,String raw){
  String value=raw.endsWith("\n")?raw.substring(0,raw.length()-1):raw;
  LinearLayout card=a.box(true);card.setBackground(a.ui.border(a.ui.soft,a.ui.line,16));a.pad(card,14,4);
  LinearLayout header=a.box(false);
  TextView label=a.txt(lang.isEmpty()?"代码":lang,13,muted,true);a.one(label);a.fill(header,label);
  Runnable expandCode=()->{
   android.app.Dialog d=new android.app.Dialog(a,android.R.style.Theme_Material_NoActionBar);
   if(!a.ws.get("lock").isEmpty())d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
   LinearLayout full=a.box(true);full.setBackgroundColor(a.WHITE);a.pad(full,12,24);
   a.add(full,a.button("返回",a.LIGHT,a.INK,d::dismiss),72,44);
   new TextPreview(a,full,value,false);d.setContentView(full);d.show();
  };
  a.add(header,a.ui.action("expand","全屏阅读代码",18,muted,expandCode),40,40);
  ImageView copy=a.ui.action("copy","复制代码",18,muted,()->a.copyText(value));a.add(header,copy,40,40);
  a.add(card,header,-1,40);a.line(card);a.gap(card,12);
  HorizontalScrollView sc=new HorizontalScrollView(a);
  TextView body=text(14);body.setTypeface(Typeface.MONOSPACE);body.setHorizontallyScrolling(true);body.setTextColor(a.INK);
  boolean longCode=value.length()>6000||value.split("\\n",42).length>40;
  String visible=longCode?value.substring(0,Math.min(4000,value.length())):value;
  if(longCode)body.setMaxLines(18);
  SpannableStringBuilder sb=new SpannableStringBuilder(visible);
  if(!lang.isEmpty()&&!longCode){
   Matcher m=tokens.matcher(value);
   while(m.find())sb.setSpan(new ForegroundColorSpan(Main.dark?(m.group(1)!=null?0xffa9b0ba:m.group(2)!=null?0xff86d9bd:m.group(3)!=null?0xffd0adff:0xff91bcff):m.group(1)!=null?0xff697971:m.group(2)!=null?0xff067455:m.group(3)!=null?0xff8144a2:0xff2258ad),m.start(),m.end(),33);
  }
  body.setText(sb);sc.addView(body);a.add(card,sc,-1,-2);if(longCode)a.add(card,a.button("查看完整代码",0,a.BLUE,expandCode),-1,44);a.gap(card,10);a.add(l,card,-1,-2);
 }
 void table(LinearLayout l,Node node){
  HorizontalScrollView sc=new HorizontalScrollView(a);sc.setFillViewport(true);
  TableLayout grid=new TableLayout(a);grid.setStretchAllColumns(true);
  int count=0;
  for(Node section=node.getFirstChild();section!=null;section=section.getNext()){
   for(Node r=section.getFirstChild();r!=null;r=r.getNext()){
    android.widget.TableRow row=new android.widget.TableRow(a);
    boolean head=section instanceof TableHead;
    row.setBackgroundColor(head?Main.LIGHT:a.WHITE);
    for(Node c=r.getFirstChild();c!=null;c=c.getNext()){
     if(++count>500)throw new IllegalArgumentException();
     TextView t=text(14);t.setMaxWidth(a.dp(240));a.pad(t,a.tablet.landscape()?6:12,10);
     if(head)t.setTypeface(Typeface.DEFAULT_BOLD);
     TableCell.Alignment align=((TableCell)c).getAlignment();
     if(align==TableCell.Alignment.RIGHT)t.setGravity(Gravity.END);
     if(align==TableCell.Alignment.CENTER)t.setGravity(Gravity.CENTER_HORIZONTAL);
     rich(t,c);row.addView(t);
    }
    grid.addView(row);a.line(grid);
   }
  }
  sc.addView(grid);a.add(l,sc,-1,-2);
 }
}
