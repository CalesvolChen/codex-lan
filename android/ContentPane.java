package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import android.text.*;
import java.util.function.Consumer;

// Browsable content lives in the same window and back stack as its launch menu.
final class ContentPane {
 final Main a;
 final MenuWindow win;
 final MenuWindow.Page page;
 final LinearLayout bar,body;
 final TextView title;
 TextView metadata;
 final String thread;
 ContentPane(Main a,String name){
  this.a=a;thread=a.thread;
  Studio s=a.studio;
  MenuWindow current=s.sheet instanceof MenuWindow?(MenuWindow)s.sheet:null;
  if(current!=null&&(current.picking!=null||current.wide()))win=current;
  else{s.close();a.hide();win=new MenuWindow(s);s.sheet=win;}
  LinearLayout box=a.box(true);a.pad(box,10,8);
  bar=a.box(false);bar.setGravity(Gravity.CENTER_VERTICAL);a.add(box,bar,-1,48);
  ImageView back=a.ui.action("back","返回上一级",20,a.INK,win::back);
  if(win.path.isEmpty())back.setVisibility(View.GONE);
  a.add(bar,back,44,48);
  title=a.ui.heading(name,17);a.pad(title,6,0);a.one(title);a.fill(bar,title);
  body=a.box(true);a.fill(box,body);
  page=new MenuWindow.Page(box,a.box(true),back);page.wide=true;
  win.push(page);
  message("正在加载…");
 }
 boolean live(){return win.isShowing()&&!win.closing()&&win.path.contains(page)&&java.util.Objects.equals(thread,a.thread);}
 // Remeasure only after content updates. Never continually resize during scrolling.
 void fit(){
  body.removeCallbacks(layout);body.post(layout);
 }
 final Runnable layout=this::measure;
 void measure(){if(live()&&win.last()==page)win.render(0);}
 final class Empty extends LinearLayout {
  final ImageView icon;
  final TextView label;
  Empty(String glyph,String text){
   super(a);setOrientation(VERTICAL);setGravity(Gravity.CENTER);setMinimumHeight(a.dp(150));
   icon=new ImageView(a);a.add(this,icon,28,28);a.gap(this,10);
   label=a.txt(text,14,a.GREY,false);label.setGravity(Gravity.CENTER);a.add(this,label,-1,-2);
   state(glyph,text);
  }
  void setText(String text){label.setText(text);}
  void state(String glyph,String text){
   setText(text);icon.setImageDrawable(a.ui.icon(glyph,a.ui.hint,28));
  }
 }
 Empty empty(String glyph,String text){return new Empty(glyph,text);}
 void message(String text){
  body.removeAllViews();a.fill(body,empty(text.contains("加载")?"refresh":"file",text));fit();
 }
 void metadata(String text){
  if(metadata==null){
   metadata=a.txt("",12,a.GREY,false);a.pad(metadata,6,0);a.one(metadata);bar.addView(metadata);
  }
  metadata.setText(text);
 }
 void failed(){if(live())message("加载失败，请返回重试");}
 EditText search(String hint,Consumer<String> input){
  EditText field=a.input(hint);field.setSingleLine();
  a.add(body,a.ui.search(field,()->field.setText("")),-1,44);
  field.addTextChangedListener(new TextWatcher(){
   public void beforeTextChanged(CharSequence s,int start,int count,int after){}
   public void onTextChanged(CharSequence s,int start,int before,int count){}
   public void afterTextChanged(Editable s){input.accept(s.toString().trim());}
  });
  return field;
 }
 void rows(String name,String[] labels,boolean filter,Consumer<Integer> pick){
  rows(name,labels,filter,labels.length,-1,pick);
 }
 // Keep one child per source item, including hidden rows, for queue drag indices.
 void rows(String name,String[] labels,boolean filter,int records,int danger,Consumer<Integer> pick){
  if(!live())return;
  expanded=null;title.setText(name);body.removeAllViews();
  if(labels.length==0){
   if(name.startsWith("没有"))title.setText("搜索结果");
   message(name.startsWith("没有")?name:"暂无记录");return;
  }
  LinearLayout list=page.rows;list.removeAllViews();
  if(list.getParent()!=null)((ViewGroup)list.getParent()).removeView(list);
  ScrollView sc=new ScrollView(a);sc.addView(list);sc.setVerticalScrollBarEnabled(false);
  Empty empty=empty("search","没有匹配项");
  if(filter&&records>0)search("搜索",q->{
   int count=0;
   for(int i=0;i<labels.length;i++){
    boolean visible=i>=records?q.isEmpty():labels[i].toLowerCase(java.util.Locale.ROOT).contains(q.toLowerCase(java.util.Locale.ROOT));
    list.getChildAt(i).setVisibility(visible?View.VISIBLE:View.GONE);if(visible)count++;
   }
   empty.setVisibility(count==0?View.VISIBLE:View.GONE);sc.scrollTo(0,0);
  });
  for(int n=0;n<labels.length;n++){
   int i=n;boolean destructive=i==danger;
   LinearLayout group=a.box(true),row=a.box(true);
   if(i==records||destructive){
    if(i>0){a.gap(group,6);a.line(group);a.gap(group,6);}
    if(i==0){a.add(body,empty("clock","暂无历史草稿"),-1,-2);a.line(body);}
   }
   row.setMinimumHeight(a.dp(50));row.setGravity(Gravity.CENTER_VERTICAL);a.pad(row,11,11);
   String[] parts=labels[i].split("\n",2);
   TextView label=a.txt(parts[0],15,destructive?a.ui.danger:a.INK,parts.length==2);
   label.setMaxLines(2);label.setEllipsize(TextUtils.TruncateAt.END);
   if(destructive)a.ui.lead(label,"trash",a.ui.danger,18,8);
   a.add(row,label,-1,-2);
   if(parts.length==2&&!parts[1].isEmpty()){
    TextView detail=a.txt(parts[1].replace('\n',' '),13,a.GREY,false);
    detail.setMaxLines(2);detail.setEllipsize(TextUtils.TruncateAt.END);detail.setLineSpacing(a.dp(2),1);
    a.gap(row,4);a.add(row,detail,-1,-2);
   }
   group.setBackground(a.ui.touch(0,12));
   Ui.click(group,v->{if(live())a.ui.from(v,()->pick.accept(i));});
   a.add(group,row,-1,-2);a.add(list,group,-1,-2);
  }
  FrameLayout area=new FrameLayout(a);area.addView(sc,-1,-1);
  empty.setVisibility(View.GONE);area.addView(empty,-1,-1);a.fill(body,area);fit();
 }
 LinearLayout expanded;
 void options(int index,String[] labels,Consumer<Integer> pick){
  LinearLayout list=page.rows;
  LinearLayout group=(LinearLayout)list.getChildAt(index);
  boolean collapse=group==expanded;
  if(expanded!=null)expanded.removeViewAt(expanded.getChildCount()-1);
  expanded=collapse?null:group;
  if(!collapse){
   LinearLayout buttons=a.box(false);a.pad(buttons,0,4);group.addView(buttons);
   for(int n=0;n<labels.length;n++){
    if(n>0)a.space(buttons,6);
    int i=n;
    TextView button=a.button(labels[i],a.LIGHT,a.INK,()->pick.accept(i));
    button.setTextSize(13);a.pad(button,0,6);button.setMinHeight(a.dp(44));a.fill(buttons,button);
   }
   buttons.post(()->buttons.requestRectangleOnScreen(new android.graphics.Rect(0,0,buttons.getWidth(),buttons.getHeight())));
  }
  fit();
 }
}
