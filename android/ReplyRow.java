package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import org.json.JSONObject;

// A turn can contain several user messages. Folding hides only the work between them.
final class ReplyRow extends LinearLayout {
 final Timeline timeline;
 final Main a;
 final String flow;
 final boolean progress,user,questionOnly,lightweight;
 final long pos,first,last;
 final LinearLayout content;
 TextView disclosure;
 CommandGroup commands;
 String label;
 static int font(Main a){return a.tablet.tablet?14:15;}
 static void leading(Main a,TextView v){
  float step=v.getTextSize()*1.6f+a.dp(a.studio.leading);
  v.setLineSpacing(Math.max(0,step-v.getPaint().getFontSpacing()),1f);
 }
 static String elapsed(long ms){
  long seconds=ms/1000;
  if(seconds<1)return "不到 1秒";
  return (seconds>=3600?seconds/3600+"小时 ":"")+(seconds>=60?seconds/60%60+"分钟 ":"")+seconds%60+"秒";
 }
 ReplyRow(Timeline timeline,JSONObject message,String stamp){
  super(timeline.a);this.timeline=timeline;a=timeline.a;setOrientation(VERTICAL);setTag(stamp);
  String source=message.optString("text");
  lightweight=(message.optJSONArray("files")==null||message.optJSONArray("files").length()==0)
   &&!source.contains("mermaid")&&!source.contains("visualize")&&!source.contains("〔图片〕")&&!source.contains("〔视频〕");
  questionOnly=message.optBoolean("questionOnly");
  flow=message.optString("flow");progress=message.optBoolean("progress");user=message.optBoolean("user");
  pos=message.optLong("pos");first=message.optLong("flowStart",-1);last=message.optLong("flowEnd",-1);
  if(message.has("workMs")){
   label="用时 "+elapsed(message.optLong("workMs"));disclosure=a.txt(label,14,a.GREY,false);
   disclosure.setGravity(Gravity.CENTER_VERTICAL);
   if(first>=0){
    disclosure.setFocusable(true);disclosure.setBackground(a.ui.touch(0,8));
    Ui.click(disclosure,v->timeline.toggleWork(this));
   }
   a.add(this,disclosure,-2,36);
  }
  int count=message.optInt("commands");
  if(count>0){
   commands=new CommandGroup(this,count,message.optLong("commandEnd"));
   a.add(this,commands,-1,-2);
  }
  if(progress&&!user){
   content=new LinearLayout(a){
    final android.graphics.Paint pen=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    @Override protected void dispatchDraw(android.graphics.Canvas canvas){
     pen.setColor(a.ui.mix(a.WHITE,a.GREY,.36f));
     float w=a.dp(2),y=a.dp(11);
     if(getHeight()>2*y)canvas.drawRoundRect(0,y,w,getHeight()-y,w,w,pen);
     super.dispatchDraw(canvas);
    }
   };
   content.setOrientation(VERTICAL);
  }else content=a.box(true);
  content.setGravity(user?Gravity.END:Gravity.START);
  content.setPadding(progress?a.dp(14):0,a.dp(8),0,a.dp(user?34:8));
  if(!questionOnly&&!user&&!progress&&pos==last&&first>=0){
   TextView result=a.txt("最终回复",12,a.GREEN,true);
   result.setGravity(Gravity.CENTER_VERTICAL);a.ui.lead(result,"check",a.GREEN,15,5);
   a.add(content,result,-2,26);a.gap(content,3);
  }
  a.add(this,content,-1,-2);paint();
 }
 Runnable deferred;
 void paint(){
  boolean open=first<0||timeline.expanded.contains(flow);
  JSONObject stats=open?timeline.failures.get(flow):null;
  if(disclosure!=null&&first>=0){
   int fail=stats==null?0:stats.optInt("fail");
   String title=label+(fail>0?"  ·  "+fail+" 步异常":"");
   if(!title.contentEquals(disclosure.getText()))disclosure.setText(title);
   disclosure.setVisibility(pos==first||(!timeline.rows.containsKey(first)&&pos==last)?VISIBLE:GONE);
   if(disclosure.getVisibility()==VISIBLE)a.ui.trail(disclosure,open?"down":"right",a.GREY,12);
   disclosure.setContentDescription(disclosure.getText()+(open?"，收起过程":"，展开过程"));
  }
  if(commands!=null){
   commands.setVisibility(open?VISIBLE:GONE);
   JSONObject groups=stats==null?null:stats.optJSONObject("groups");
   commands.markFailures(groups==null?0:groups.optInt(Long.toString(pos)));
  }
  Long next=timeline.prompts.higher(pos),prev=timeline.rows.lowerKey(pos);
  boolean preview=next!=null&&next<last&&(pos==first||prev!=null&&timeline.prompts.contains(prev));
  boolean visible=!questionOnly&&(open||user||pos==last||preview);
  if(visible&&deferred!=null){
   Runnable render=deferred;deferred=null;render.run();
  }
  content.setVisibility(visible?VISIBLE:GONE);
 }
 @Override protected void onMeasure(int widthSpec,int heightSpec){
  DeckMotion resize=a.workspaceDeck().resize;
  if(resize!=null&&resize.moving&&getHeight()>0&&timeline.positioning<0){
   int top=timeline.scroll.getScrollY(),h=timeline.scroll.getHeight();
   // Keep the entire old subtree (including its display list) outside the
   // viewport. Leave extra rows ready for a change in wrapping at either edge.
   int margin=h/3;
   if(h>0&&(getBottom()<top-margin||getTop()>top+h+margin)){
    resize.deferred.add(this);
    setMeasuredDimension(getWidth(),getHeight());return;
   }
  }
  if(user){
   int width=MeasureSpec.getSize(widthSpec);
   int inset=Math.round(width*(width>=a.dp(560)?.30f:.14f));
   if(a.deck.expanded)inset=Math.max(Math.round(width*.14f),Math.min(Math.round(width*.30f),width-a.dp(440)));
   if(content.getPaddingLeft()!=inset)content.setPadding(inset,content.getPaddingTop(),0,content.getPaddingBottom());
  }
  super.onMeasure(widthSpec,heightSpec);
 }
}
