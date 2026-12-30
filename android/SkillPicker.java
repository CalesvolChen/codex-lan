package lan.codex.mobile;

import android.graphics.*;
import android.text.*;
import android.text.style.ReplacementSpan;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;
import static android.view.KeyEvent.*;

final class SkillPicker {
 final Composer owner;
 final Main a;
 final EditText editor;
 final ScrollView panel;
 final LinearLayout rows;
 final Map<String,String> skills=new HashMap<>();
 List<String> matches=Collections.emptyList();
 int selected,begin,end;
 String token="",project="";
 boolean loading,ready;
 long fetched;
 static final Pattern TAG=Pattern.compile("【技能·([^】\\r\\n]{1,160})】");
 SkillPicker(Composer owner){
  this.owner=owner;a=owner.a;editor=a.editor;
  panel=new ScrollView(a);panel.setVisibility(View.GONE);
  rows=a.box(true);panel.addView(rows);panel.setFocusable(false);
  owner.surface.addView(panel,0,new LinearLayout.LayoutParams(-1,-2));
  decorate();changed();
 }
 boolean live(){return a.composer==owner&&a.editor==editor&&editor.hasFocus()&&!owner.answering()
    &&!a.sending&&!a.ws.locked&&editor.isEnabled()&&owner.surface.getVisibility()==View.VISIBLE;}
 boolean close(){
  boolean open=panel.getVisibility()==View.VISIBLE;
  panel.setVisibility(View.GONE);token="";matches=Collections.emptyList();return open;
 }
 boolean pending;
 final Runnable update=()->{pending=false;refresh();};
 void changed(){pending=true;a.h.removeCallbacks(update);a.h.post(update);}
 int start(){
  if(!live()||editor.getSelectionEnd()!=editor.getSelectionStart())return -1;
  return SkillQuery.start(editor.getText(),editor.getSelectionEnd());
 }
 void refresh(){
  int i=start();
  if(i<0){close();return;}
  if(!project.equals(a.thread)){project=a.thread;ready=false;skills.clear();close();}
  int pos=editor.getSelectionEnd();
  String next=editor.getText().subSequence(i,pos).toString();
  if(next.equals(token)&&begin==i&&end==pos)return;
  token=next;begin=i;end=pos;selected=0;
  if("new:".equals(project)){message("请先选择项目，再引用本机技能");return;}
  if(ready&&android.os.SystemClock.elapsedRealtime()-fetched<60000){render();return;}
  message("正在读取本机技能…");
  if(loading)return;
  loading=true;
  String requested=project;
  a.ws.api("/inventory",Workspace.obj("id",requested),r->{
   loading=false;
   if(a.composer!=owner)return;
   if(!requested.equals(a.thread)){close();changed();return;}
   skills.clear();ready=r.optBoolean("native");
   JSONArray data=r.optJSONArray("rows");
   if(ready&&data!=null)for(int j=0;j<data.length();j++){
    JSONObject x=data.optJSONObject(j);
    if(x==null||!"skill".equals(x.optString("type"))||!x.optBoolean("enabled",true))continue;
    String name=x.optString("name");
    if(name.matches("[^】\\r\\n]{1,160}"))skills.put(name,skills.containsKey(name)?null:x.optString("description"));
   }
   skills.values().removeAll(Collections.singleton(null));
   fetched=android.os.SystemClock.elapsedRealtime();
   if(!token.isEmpty()&&live()){
    if(ready)render();else message("实时目录不可用，暂时无法引用技能");
   }
  },()->{loading=false;close();});
 }
 void show(int count){
  int cap=Math.max(a.dp(52),Math.min(a.dp(208),a.frame.getHeight()/4));
  panel.getLayoutParams().height=Math.min(cap,a.dp(52*count));
  panel.requestLayout();panel.setVisibility(View.VISIBLE);
 }
 void message(String text){
  matches=Collections.emptyList();rows.removeAllViews();
  TextView v=a.txt(text,14,a.GREY,false);a.pad(v,12,0);v.setGravity(Gravity.CENTER_VERTICAL);
  a.add(rows,v,-1,52);show(1);
 }
 void render(){
  matches=SkillQuery.matches(skills.keySet(),token.substring(1));
  if(matches.isEmpty()){message("没有匹配的技能");return;}
  rows.removeAllViews();
  for(String name:matches){
   LinearLayout row=a.box(true);row.setGravity(Gravity.CENTER_VERTICAL);a.pad(row,12,0);
   TextView title=a.txt("$"+name,15,a.INK,true);a.one(title);row.addView(title);
   String desc=skills.get(name);
   if(!desc.isEmpty()){TextView detail=a.txt(desc,12,a.GREY,false);a.one(detail);row.addView(detail);}
   row.setOnClickListener(v->choose(name));a.add(rows,row,-1,52);
  }
  show(matches.size());selected=0;highlight();panel.scrollTo(0,0);
 }
 void highlight(){
  for(int i=0;i<rows.getChildCount();i++){
   View row=rows.getChildAt(i);row.setSelected(i==selected);
   row.setBackground(a.ui.touch(i==selected?a.ui.mix(a.ui.panel,a.INK,.09f):0,12));
  }
  int top=selected*a.dp(52),bottom=top+a.dp(52);
  if(top<panel.getScrollY())panel.scrollTo(0,top);
  else if(bottom>panel.getScrollY()+panel.getHeight())panel.scrollTo(0,bottom-panel.getHeight());
 }
 void choose(String name){
  Editable s=editor.getText();
  if(start()!=begin||editor.getSelectionEnd()!=end||!project.equals(a.thread)||!matches.contains(name)
    ||!token.contentEquals(s.subSequence(begin,end))){close();return;}
  int limit=end;
  while(limit<s.length()&&SkillQuery.part(s.charAt(limit))&&s.charAt(limit)<128)limit++;
  String replacement="【技能·"+name+"】"+(limit<s.length()&&Character.isWhitespace(s.charAt(limit))?"":" ");
  close();a.tablet.enter.invalidate();
  android.view.inputmethod.BaseInputConnection.removeComposingSpans(s);
  s.replace(begin,limit,replacement);editor.setSelection(begin+replacement.length());
 }
 boolean key(KeyEvent e){
  if(!live()||!e.hasNoModifiers()||a.handoff.composing())return false;
  int k=e.getKeyCode();
  boolean accept=k==KEYCODE_ENTER||k==KEYCODE_NUMPAD_ENTER||k==KEYCODE_TAB;
  if(!accept&&k!=KEYCODE_ESCAPE&&k!=KEYCODE_DPAD_DOWN&&k!=KEYCODE_DPAD_UP)return false;
  if(accept&&e.getAction()==ACTION_DOWN&&pending){
   pending=false;a.h.removeCallbacks(update);refresh();
  }
  if(panel.getVisibility()!=View.VISIBLE)return false;
  if(e.getAction()!=ACTION_DOWN)return true;
  if(k==KEYCODE_ESCAPE){close();return true;}
  if(matches.isEmpty())return accept&&loading;
  if(accept){if(e.getRepeatCount()==0)choose(matches.get(selected));return true;}
  selected=Math.floorMod(selected+(k==KEYCODE_DPAD_DOWN?1:-1),matches.size());highlight();return true;
 }
 void decorate(){
  Editable s=editor.getText();
  for(Tag old:s.getSpans(0,s.length(),Tag.class))s.removeSpan(old);
  if(owner.answering())return;
  Matcher m=TAG.matcher(s);
  while(m.find())s.setSpan(new Tag("$"+m.group(1)),m.start(),m.end(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
 }
 final class Tag extends ReplacementSpan {
  final String text;
  Tag(String text){this.text=text;}
  int width(Paint p){return Math.min((int)Math.ceil(p.measureText(text))+a.dp(37),Math.max(a.dp(90),editor.getWidth()-editor.getTotalPaddingLeft()-editor.getTotalPaddingRight()));}
  public int getSize(Paint p,CharSequence s,int start,int end,Paint.FontMetricsInt fm){if(fm!=null)p.getFontMetricsInt(fm);return width(p);}
  public void draw(Canvas c,CharSequence s,int start,int end,float x,int top,int y,int bottom,Paint p){
   int old=p.getColor(),w=width(p);p.setColor(a.ui.mix(a.ui.panel,a.INK,.1f));
   c.drawRoundRect(x,top,x+w,bottom,a.dp(7),a.dp(7),p);p.setColor(a.INK);
   String label=TextUtils.ellipsize(text,new TextPaint(p),w-a.dp(37),TextUtils.TruncateAt.END).toString();
   c.drawText(label,x+a.dp(7),y,p);p.setColor(a.GREY);c.drawText("×",x+w-a.dp(21),y,p);p.setColor(old);
  }
 }
 Tag hit;
 boolean touch(MotionEvent e){
  if(e.getActionMasked()==MotionEvent.ACTION_DOWN)hit=at(e);
  if(hit==null)return false;
  if(e.getActionMasked()==MotionEvent.ACTION_UP){
   Editable s=editor.getText();
   if(at(e)==hit){
    int l=s.getSpanStart(hit),r=s.getSpanEnd(hit);
    if(l>=0){
     if(r<s.length()&&s.charAt(r)==' '&&(l==0||Character.isWhitespace(s.charAt(l-1))||r+1==s.length()))r++;
     s.delete(l,r);
    }
   }
   hit=null;
  }else if(e.getActionMasked()==MotionEvent.ACTION_CANCEL)hit=null;
  return true;
 }
 Tag at(MotionEvent e){
  Layout layout=editor.getLayout();if(layout==null||!editor.isEnabled())return null;
  float x=e.getX()+editor.getScrollX()-editor.getTotalPaddingLeft();
  float y=e.getY()+editor.getScrollY()-editor.getTotalPaddingTop();
  Editable s=editor.getText();
  for(Tag t:s.getSpans(0,s.length(),Tag.class)){
   int pos=s.getSpanStart(t),line=layout.getLineForOffset(pos);
   float right=layout.getPrimaryHorizontal(pos)+t.width(editor.getPaint());
   if(y>=layout.getLineTop(line)&&y<layout.getLineBottom(line)&&x>=right-a.dp(26)&&x<=right)return t;
  }
  return null;
 }
}
