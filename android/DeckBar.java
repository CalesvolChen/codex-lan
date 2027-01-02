package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.JSONObject;
import static lan.codex.mobile.Main.*;

// The strip belongs to the window. All conversation actions belong to the page
// displayed under that strip, independent of which editor has keyboard focus.
final class DeckBar {
 final ChatDeck deck;
 final Map<String,TextView> labels=new HashMap<>();
 DeckBar(ChatDeck deck){this.deck=deck;}
 void build(LinearLayout column,ChatTabs.Group group,Main page,boolean first){
  Main a=deck.a;
  LinearLayout top=a.box(false);a.pad(top,4,0);a.add(column,top,-1,48);
  top.setBaselineAligned(false);
  if(first&&(deck.collapsed||deck.floating()))
   a.add(top,a.ui.action("sidebar","展开侧栏",20,INK,deck::toggleSide),44,44);
  if(deck.solo!=null)a.add(top,a.ui.action("back","返回分栏",20,INK,deck::back),44,44);
  // Two tabs share the available strip after reserving the close button.
  // Longer groups stay scrollable rather than squeezing titles into a few pixels.
  List<TextView> titles=new ArrayList<>();
  boolean close=deck.rows.size()>1;
  HorizontalScrollView strip=new HorizontalScrollView(a){
   protected void onMeasure(int width,int height){
    int room=MeasureSpec.getSize(width)-(close?a.dp(40):0);
    int count=Math.min(titles.size(),Math.max(2,room/a.dp(100)));
    int share=Math.max(a.dp(76),room/Math.max(1,count));
    for(TextView t:titles){
     int max=Math.min(share,a.dp(t.isSelected()?240:162));
     if(t.getMaxWidth()!=max)t.setMaxWidth(max);
    }
    super.onMeasure(width,height);
   }
  };
  strip.setHorizontalScrollBarEnabled(false);
  LinearLayout names=a.box(false);strip.addView(names);a.fill(top,strip);
  for(String id:group.tabs){
   boolean selected=id.equals(group.selected);
   LinearLayout tab=a.box(false);
   TextView t=a.txt(deck.title(id),selected?15:14,selected?INK:GREY,selected);
   labels.put(id,t);a.one(t);t.setGravity(Gravity.CENTER_VERTICAL);a.pad(t,11,0);
   t.setSelected(selected);titles.add(t);a.add(tab,t,-2,48);
   update(id,null);
   Ui.click(t,v->{
    if(!selected){deck.select(id);return;}
    if(page.sending&&!page.transit.active.isEmpty())page.transit.show();
    else if(id.startsWith("new:"))Composer.pick(page);
    else page.ws.conversationInfo();
   });
   deck.drag.bind(t,deck.rows.get(id),()->t.performClick());
   if(selected&&close)
    a.add(tab,a.ui.action("clear","关闭标签 "+deck.title(id),15,GREY,()->deck.close(id)),40,44);
   FrameLayout cell=new FrameLayout(a);
   cell.addView(tab,-2,-1);
   if(selected){
    View line=new View(a);line.setBackground(a.bg(a.BLUE,2));
    FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,a.dp(2),Gravity.BOTTOM);
    lp.leftMargin=lp.rightMargin=a.dp(6);cell.addView(line,lp);
    strip.addOnLayoutChangeListener((v,l,y,r,b,ol,oy,or,ob)->{
     strip.post(()->strip.scrollTo(Math.max(0,cell.getRight()-strip.getWidth()),0));
    });
   }
   a.add(names,cell,-2,48);
  }
  a.add(top,page.ui.action("more","更多操作",21,INK,page.ws::options),44,44);
  View rule=new View(a);rule.setBackgroundColor(a.ui.line);
  column.addView(rule,new LinearLayout.LayoutParams(-1,1));
 }
 void update(String id,JSONObject latest){
  TextView t=labels.get(id);if(t==null||!deck.active()||!deck.rows.containsKey(id))return;
  Main a=deck.a,p=id.equals(deck.base)?a:deck.page(id);
  String title=latest==null?deck.title(id):latest.optString("title",deck.title(id));
  if(!title.contentEquals(t.getText())){
   t.setText(title);
   if(p!=null)p.title=title;
   if(latest!=null)deck.rows.put(id,latest);
  }
  String state=latest!=null&&!deck.visible(id)?a.state(latest):p!=null?p.activity:a.state(deck.rows.get(id));
  String mark="approval".equals(state)?"待审批":"input".equals(state)?"待回复":"running".equals(state)?"执行中":"";
  boolean temp=deck.tabs.temporary.contains(id);
  if(mark.isEmpty()&&p!=null&&p.status!=null&&p.status.isClickable())mark="需处理";
  String desc=title+(temp?" · 临时":"")+(mark.isEmpty()?"":" · "+mark);
  if(desc.equals(t.getContentDescription()))return;
  t.setContentDescription(desc);
  if(!mark.isEmpty()){
   String icon="input".equals(state)?"chat":"running".equals(state)?"dot":"approval";
   a.ui.lead(t,icon,"需处理".equals(mark)?a.AMBER:a.color(state),"dot".equals(icon)?9:15,6);
  }
  else if(temp)a.ui.lead(t,"clock",GREY,14,6);
  else t.setCompoundDrawables(null,null,null,null);
 }
 void actions(Main p,Studio.Menu menu){
  String id=p.thread;ChatTabs.Group g=deck.tabs.owner(id);
  if(g==null)return;
  if(p.status!=null&&p.status.isClickable())menu.add("running",p.status.getText().toString(),()->p.status.performClick());
  if(!p.mobile.viewOnly&&p.timeline!=null){
   if(p.questions.form==null)menu.add("queue","问题目录",()->p.timeline.directory.show());
   menu.add("compose","新对话",()->Composer.fromConversation(p));
  }
  menu.add("plus","打开会话",()->deck.choose(g));
  if(deck.tabs.temporary.contains(id))menu.add("pin","固定标签",()->{deck.tabs.temporary.remove(id);deck.layout();});
  if(deck.tabs.groups.size()>1){
   if(deck.solo==null)menu.add("fullscreen","单独查看",()->deck.enter(id));
   else menu.add("restore","返回分栏",deck::back);
   menu.add("columns","合并为一栏",()->{deck.tabs.merge(1);deck.select(id);});
  }
 }
}
