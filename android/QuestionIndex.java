package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import java.util.Map;
import org.json.*;
import static lan.codex.mobile.Main.*;
import static lan.codex.mobile.Workspace.obj;

// Navigate the existing timeline so the editor, quote and pending files stay intact.
final class QuestionIndex {
 final Main a;
 final Timeline page;
 long back=-1;
 int offset;
 boolean bottom;
 QuestionIndex(Main a,Timeline page){this.a=a;this.page=page;}
 long current(){
  if(page.stick)return page.prompts.isEmpty()?-1:page.prompts.last();
  int y=page.scroll.getScrollY()+a.dp(12);
  for(Long key:page.prompts.descendingSet()){
   View v=page.rows.get(key);
   if(v!=null&&v.getTop()<=y)return key;
  }
  return -1;
 }
 void jump(long key){jump(key,0);}
 void jump(long key,int fraction){
  if(page!=a.timeline||key<0)return;
  bottom=page.stick;back=-1;
  int y=page.scroll.getScrollY();
  for(Map.Entry<Long,View> e:page.rows.entrySet()){
   View v=e.getValue();
   if(v.getBottom()>y){back=e.getKey();offset=y-v.getTop();break;}
  }
  locate(key,0,fraction);
 }
 void locate(long key,int delta,int fraction){
  a.composer.mode.readChat();
  page.navigation++;page.cancelTarget();page.cancelWork();
  page.explicitJump=true;page.reading.touched=true;page.reading.fraction=fraction;
  page.stick=false;a.ws.offset=delta;a.ws.target=key;a.ws.locate();
 }
 void restore(){
  if(bottom)page.latest();else if(back>=0)locate(back,offset,0);
  back=-1;bottom=false;
 }
 void previous(){
  long at=current();
  if(at<0&&!page.rows.isEmpty())at=page.rows.firstKey();
  Long key=page.prompts.lower(at);
  if(key!=null){jump(key);return;}
  int ticket=page.navigation;
  JSONObject q=obj("id",a.thread,"directory",true,"cursor",a.thread,"before",at);
  a.ws.api("/find",q,r->{
   if(page!=a.timeline||ticket!=page.navigation)return;
   JSONObject first=r.optJSONArray("matches").optJSONObject(0);
   if(first!=null)jump(first.optLong("pos"));else a.toast("没有更早的提问");
  });
 }
 void show(){
  if(page!=a.timeline)return;
  a.studio.close();a.hide();
  Panel p=new Panel(a,"问题目录");a.studio.sheet=p;
  LinearLayout shortcuts=a.box(false);a.pad(shortcuts,4,0);
  a.fill(shortcuts,a.button("上一条提问",a.LIGHT,INK,()->{p.dismiss();previous();}));
  if(back>=0||bottom){
   a.space(shortcuts,8);a.fill(shortcuts,a.button("返回原位置",a.LIGHT,INK,()->{p.dismiss();restore();}));
  }
  else if(page.reading.initial>=0){
   a.space(shortcuts,8);a.fill(shortcuts,a.button("上次阅读",a.LIGHT,INK,()->{
    p.dismiss();jump(page.reading.initial,page.reading.initialFraction);
   }));
  }
  for(int i=0;i<shortcuts.getChildCount();i++)shortcuts.getChildAt(i).setMinimumHeight(a.dp(44));
  a.add(p.box,shortcuts,-1,46);a.gap(p.box,8);
  ScrollView sc=new ScrollView(a);LinearLayout rows=a.box(true);
  sc.addView(rows);a.fill(p.box,sc);
  TextView more=a.button("正在加载…",0,GREY,()->{});
  a.add(rows,more,-1,48);
  p.showList();
  if(a.ui.origin==null&&a.tablet.split()){
   Window w=p.getWindow();w.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
   w.setLayout(Math.min(a.dp(394),a.frame.getWidth()/2),(int)(a.frame.getHeight()*.9f));
   w.setDimAmount(.15f);a.ui.intro(p.box,34,0);
  }
  load(p,rows,more,obj("id",a.thread,"directory",true),current());
 }
 void load(Panel p,LinearLayout rows,TextView more,JSONObject query,long selected){
  more.setEnabled(false);more.setText("正在加载…");
  Ui.click(more,v->load(p,rows,more,query,selected));
  a.ws.api("/find",query,r->{
   if(page!=a.timeline||!p.isShowing())return;
   JSONArray items=r.optJSONArray("matches");
   for(int i=0;i<items.length();i++){
    JSONObject m=items.optJSONObject(i);long key=m.optLong("pos");
    boolean active=key==selected;
    LinearLayout line=a.box(false);line.setGravity(Gravity.CENTER_VERTICAL);
    a.pad(line,12,12);line.setBackground(a.ui.touch(active?a.ui.shade(a.BLUE):0,14));
    LinearLayout labels=a.box(true);
    String date=android.text.format.DateFormat.format("MM-dd  HH:mm",m.optLong("time")).toString();
    labels.addView(a.txt((active?"当前  ·  ":"")+date,12,active?a.BLUE:GREY,active));
    a.gap(labels,4);
    TextView title=a.txt(m.optString("text").replaceAll("\\s+"," ").trim(),15,INK,active);
    title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
    labels.addView(title);a.fill(line,labels);a.space(line,10);
    a.add(line,a.ui.glyph("right",active?a.BLUE:GREY,15),18,20);
    line.setFocusable(true);line.setSelected(active);
    Ui.click(line,v->{p.dismiss();jump(key);});
    rows.addView(line,rows.getChildCount()-1);
   }
   JSONObject next=r.optJSONObject("next");
   if(next==null){
    more.setText(rows.getChildCount()==1?"暂无提问":"已到最早的提问");return;
   }
   more.setText("更早的问题");more.setEnabled(true);
   Ui.click(more,v->load(p,rows,more,obj("id",a.thread,"directory",true,
    "cursor",next.optString("cursor"),"before",next.optLong("before")),selected));
  },()->{more.setEnabled(true);more.setText("重新加载");});
 }
}
