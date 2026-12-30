package lan.codex.mobile;

import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import org.json.*;

// One independent disclosure per command group, scoped to the current message.
final class CommandGroup extends LinearLayout {
 final ReplyRow owner;
 final Main a;
 final int count;
 final long end;
 final TextView header;
 final LinearLayout list;
 boolean expanded,requested;
 CommandGroup(ReplyRow owner,int count,long end){
  super(owner.a);this.owner=owner;this.a=owner.a;this.count=count;this.end=end;
  setOrientation(VERTICAL);
  header=a.txt("已运行 "+count+" 条命令",13,a.GREY,false);
  a.pad(header,10,0);
  header.setGravity(Gravity.CENTER_VERTICAL);header.setFocusable(true);
  header.setBackground(a.ui.touch(a.LIGHT,12));header.setCompoundDrawablePadding(a.dp(8));
  a.add(this,header,-2,36);
  list=a.box(true);list.setBackground(a.ui.border(a.ui.soft,a.ui.line,12));
  a.pad(list,6,4);a.add(this,list,-1,-2);
  header.setOnClickListener(v->{
   preservePosition();
   expanded=!expanded;paint();
   if(expanded&&!requested){requested=true;load(list,0,null);}
  });
  paint();
 }
 // Keep the viewport stable through both the placeholder and asynchronous result.
 void preservePosition(){
  Timeline t=owner.timeline;
  t.stick=false;
  int y=t.scroll.getScrollY();
  t.scroll.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
   public boolean onPreDraw(){
    t.scroll.getViewTreeObserver().removeOnPreDrawListener(this);
    if(a.timeline==t&&!t.dragging&&isAttachedToWindow()){
     t.stick=false;t.scroll.scrollTo(0,y);
    }
    return true;
   }
  });
 }
 int failedCount;
 void markFailures(int failures){
  if(failures==failedCount)return;
  failedCount=failures;
  header.setText("已运行 "+count+" 条命令"+(failures>0?" · "+failures+" 条异常":""));
  header.setTextColor(failures>0?a.AMBER:a.GREY);
  paint();
 }
 void paint(){
  list.setVisibility(expanded?VISIBLE:GONE);
  header.setCompoundDrawablesRelativeWithIntrinsicBounds(a.ui.icon("terminal",a.GREY,16),null,
    a.ui.icon(expanded?"down":"right",a.GREY,12),null);
  header.setContentDescription(header.getText()+(expanded?"，收起命令":"，展开命令"));
 }
 void load(LinearLayout box,int offset,Long detail){
  JSONObject b=Workspace.obj("id",a.thread,"flow",owner.flow,"group",owner.pos,"count",count,"end",end);
  try{
   if(detail==null)b.put("skip",offset);else b.put("detail",detail).put("offset",offset);
  }catch(JSONException invalid){return;}
  TextView info=a.button("加载中…",0,a.GREY,()->{});
  info.setTextSize(13);info.setEnabled(false);a.add(box,info,-1,36);
  Runnable more=()->{box.removeView(info);load(box,offset,detail);};
  Runnable retry=()->{
   info.setText("加载失败，点按重试");info.setEnabled(true);info.setOnClickListener(v->more.run());
  };
  a.ws.api("/tasks",b,response->{
   if(a.timeline!=owner.timeline||!isAttachedToWindow())return;
   if(response.optLong("commandGroup",-1)!=owner.pos||!response.has("more")||detail==null&&!response.has("steps")||detail!=null&&!response.has("text")){
    retry.run();return;
   }
   if(box.isShown())preservePosition();
   box.removeView(info);
   int next;
   if(detail==null){
    JSONArray steps=response.optJSONArray("steps");
    for(int i=0;i<steps.length();i++){
     if(offset+i>0)a.line(list);
     addCommand(steps.optJSONObject(i));
    }
    next=offset+steps.length();
   }else{
    String value=response.optString("text");
    TextView output=a.txt(value,12,a.INK,false);
    output.setTypeface(Typeface.MONOSPACE);output.setTextIsSelectable(true);
    a.pad(output,10,9);a.add(box,output,-1,-2);next=offset+value.length();
   }
   if(response.optBoolean("more")&&next>offset){
    TextView button=a.button(detail==null?"显示更多命令":"继续查看输出",0,a.BLUE,()->{});
    button.setTextSize(13);button.setOnClickListener(v->{box.removeView(button);load(box,next,detail);});
    a.add(box,button,-1,38);
   }
  },retry);
 }
 void addCommand(JSONObject command){
  String title=command.optString("title").trim().replaceAll("\\s+"," ");
  TextView line=a.txt(title,13,a.INK,false);line.setTypeface(Typeface.MONOSPACE);
  line.setMaxLines(2);line.setEllipsize(TextUtils.TruncateAt.END);line.setFocusable(true);
  line.setBackground(a.ui.touch(0,8));line.setGravity(Gravity.CENTER_VERTICAL);
  line.setMinimumHeight(a.dp(40));a.pad(line,9,8);line.setCompoundDrawablePadding(a.dp(8));
  boolean failed="failed".equals(command.optString("state"))||command.optInt("exit")!=0;
  boolean done="completed".equals(command.optString("state"));
  LinearLayout details=a.box(true);details.setVisibility(GONE);
  Runnable render=()->{
   boolean open=details.getVisibility()==VISIBLE;
   line.setCompoundDrawablesRelativeWithIntrinsicBounds(
    a.ui.icon(failed?"clear":done?"check":"terminal",failed?a.ui.danger:done?a.GREEN:a.GREY,14),
    null,a.ui.icon(open?"down":"right",a.GREY,12),null);
  };
  line.setOnClickListener(v->{
   preservePosition();
   boolean open=details.getVisibility()!=VISIBLE;
   details.setVisibility(open?VISIBLE:GONE);render.run();
   if(open&&details.getChildCount()==0)load(details,0,command.optLong("pos"));
  });
  render.run();a.add(list,line,-1,-2);a.add(list,details,-1,-2);
 }
}
