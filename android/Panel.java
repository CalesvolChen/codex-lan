package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import static lan.codex.mobile.Main.*;

// A pinned, draggable header above either a scrolling list or compact controls.
final class Panel extends PopupDialog {
 final Main a;
 final LinearLayout box,top,header;
 final ImageView close;
 boolean verticalOnly;
 Panel(Main a,String title){
  super(a);this.a=a;requestWindowFeature(Window.FEATURE_NO_TITLE);
  box=a.box(true);box.setBackground(a.bg(WHITE,28));a.pad(box,12,10);
  top=a.box(true);top.setGravity(Gravity.CENTER_HORIZONTAL);
  if(a.ui.origin==null&&!a.tablet.desktop()){View grip=new View(a);grip.setBackground(a.bg(a.ui.mix(WHITE,INK,.19f),2));a.add(top,grip,36,4);a.gap(top,6);}
  header=a.box(false);a.space(header,10);
  TextView label=a.ui.heading(title,20);label.setMaxLines(2);label.setEllipsize(android.text.TextUtils.TruncateAt.END);
  label.setContentDescription(title);a.fill(header,label);
  close=a.ui.action("clear","关闭",21,INK,this::cancel);a.add(header,close,44,44);
  if(a.ui.origin!=null){close.setVisibility(View.GONE);header.setPadding(0,a.dp(5),a.dp(10),a.dp(5));}
  a.add(top,header,-1,-2);if(!title.isEmpty()){box.addView(top);a.gap(box,6);}
 }
 void showList(){
  // Only a flexible results list needs the full height. Keep short choices scrollable.
  for(int i=0;i<box.getChildCount();i++){
   if(((LinearLayout.LayoutParams)box.getChildAt(i).getLayoutParams()).weight>0){
    ActionSheet.present(a,this,box,top,.87f,true,true);return;
   }
  }
  LinearLayout body=a.box(true);
  int first=box.indexOfChild(top)+1;
  while(box.getChildCount()>first){
   View row=box.getChildAt(first);box.removeViewAt(first);body.addView(row);
  }
  showBody(body,true,380,.28f);
 }
 void showBody(View body,boolean dismissOnOutside){
  showBody(body,dismissOnOutside,520,.28f);
 }
 void showBody(View body,boolean dismissOnOutside,int maxWidth,float dim){
  ScrollView scroll=new ScrollView(a);scroll.setVerticalScrollBarEnabled(false);
  scroll.addView(body);a.add(box,scroll,-1,-2);ActionSheet.present(a,this,box,top,.91f,false,dismissOnOutside,maxWidth,dim);
 }
}
