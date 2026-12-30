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
 final String thread;
 ContentPane(Main a,String name){
  this.a=a;thread=a.thread;
  Studio s=a.studio;
  MenuWindow current=s.sheet instanceof MenuWindow?(MenuWindow)s.sheet:null;
  if(current!=null&&(current.picking!=null||current.wide()))win=current;
  else{s.close();a.hide();win=new MenuWindow(s);s.sheet=win;}
  LinearLayout box=a.box(true);a.pad(box,10,8);
  bar=a.box(false);a.add(box,bar,-1,46);
  ImageView back=a.ui.action("back","返回上一级",20,a.INK,win::back);
  if(win.path.isEmpty())back.setVisibility(View.GONE);
  a.add(bar,back,42,46);
  title=a.ui.heading(name,17);a.pad(title,6,9);a.one(title);a.fill(bar,title);
  body=a.box(true);a.fill(box,body);
  page=new MenuWindow.Page(box,a.box(true),back);page.wide=true;
  win.push(page);
  message("正在加载…");
 }
 boolean live(){return win.isShowing()&&!win.closing()&&win.path.contains(page)&&java.util.Objects.equals(thread,a.thread);}
 void message(String text){
  body.removeAllViews();TextView t=a.txt(text,15,a.GREY,false);t.setGravity(Gravity.CENTER);a.fill(body,t);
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
  if(!live())return;
  title.setText(name);body.removeAllViews();
  if(labels.length==0){message("暂无记录");return;}
  LinearLayout list=page.rows;list.removeAllViews();
  if(list.getParent()!=null)((ViewGroup)list.getParent()).removeView(list);
  ScrollView sc=new ScrollView(a);sc.addView(list);
  TextView empty=a.txt("没有匹配项",15,a.GREY,false);empty.setGravity(Gravity.CENTER);
  if(filter)search("搜索",q->{
   int count=0;
   for(int i=0;i<labels.length;i++){
    boolean visible=labels[i].toLowerCase(java.util.Locale.ROOT).contains(q.toLowerCase(java.util.Locale.ROOT));
    list.getChildAt(i).setVisibility(visible?View.VISIBLE:View.GONE);if(visible)count++;
   }
   empty.setVisibility(count==0?View.VISIBLE:View.GONE);sc.scrollTo(0,0);
  });
  for(int n=0;n<labels.length;n++){
   int i=n;TextView row=a.txt(labels[i],15,a.INK,false);
   row.setMinHeight(a.dp(50));row.setGravity(Gravity.CENTER_VERTICAL);row.setMaxLines(5);
   row.setEllipsize(TextUtils.TruncateAt.END);a.pad(row,12,12);
   row.setBackground(a.ui.touch(0,12));
   row.setOnClickListener(v->{if(live())a.ui.from(v,()->pick.accept(i));});
   a.add(list,row,-1,-2);
  }
  empty.setVisibility(View.GONE);a.add(list,empty,-1,80);a.fill(body,sc);
 }
 static void options(View anchor,String[] labels,Consumer<Integer> pick){
  PopupMenu menu=new PopupMenu(anchor.getContext(),anchor);
  for(int i=0;i<labels.length;i++)menu.getMenu().add(0,i,0,labels[i]);
  menu.setOnMenuItemClickListener(item->{pick.accept(item.getItemId());return true;});
  menu.show();
 }
}
