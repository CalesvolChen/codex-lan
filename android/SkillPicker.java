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
 final Map<String,String> skills=new HashMap<>(),labels=new HashMap<>();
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
  // Keep the entire scroll viewport, including the thumb, inside the rounded composer.
  LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(-1,-2);
  bounds.setMargins(a.dp(7),a.dp(12),a.dp(7),a.dp(6));
  panel.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
  panel.setScrollBarSize(a.dp(3));panel.setOverScrollMode(View.OVER_SCROLL_NEVER);
  rows.setPadding(0,0,a.dp(7),0);
  owner.surface.addView(panel,0,bounds);
  owner.surface.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
   if(panel.getVisibility()==View.VISIBLE)fitRows();
  });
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
  if(a.restricted||!live()||editor.getSelectionEnd()!=editor.getSelectionStart())return -1;
  return SkillQuery.start(editor.getText(),editor.getSelectionEnd());
 }
 void refresh(){
  int i=start();
  if(i<0){close();return;}
  if(!project.equals(a.thread)){project=a.thread;ready=false;skills.clear();labels.clear();close();}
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
    rememberLabel(x);
    if(name.matches("[^】\\r\\n]{1,160}"))skills.put(name,skills.containsKey(name)?null:x.optString("description"));
   }
   skills.values().removeAll(Collections.singleton(null));
   fetched=android.os.SystemClock.elapsedRealtime();
   if(!token.isEmpty()&&live()){
    if(ready)render();else message("实时目录不可用，暂时无法引用技能");
   }
  },()->{loading=false;close();});
 }
 void fitRows(){
  int rowHeight=a.dp(52);
  int limit=Math.max(1,Math.min(4,Math.round(a.frame.getHeight()/(4f*rowHeight))));
  int h=Math.min(limit,rows.getChildCount())*rowHeight;
  if(panel.getLayoutParams().height!=h){
   panel.getLayoutParams().height=h;panel.requestLayout();
  }
 }
 void show(){
  fitRows();panel.setVisibility(View.VISIBLE);
 }
 void message(String text){
  matches=Collections.emptyList();rows.removeAllViews();
  TextView v=a.txt(text,14,a.GREY,false);a.pad(v,12,0);v.setGravity(Gravity.CENTER_VERTICAL);
  a.add(rows,v,-1,52);show();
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
  show();selected=0;highlight();panel.scrollTo(0,0);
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
 void rememberLabel(JSONObject x){
  String label=x.optString("displayName","").trim();
  String name=x.optString("name");
  if(x.has("displayName"))labels.put(name,label.isEmpty()?name:label);
 }
 void decorate(){
  armed=null;
  Editable s=editor.getText();
  for(Tag old:s.getSpans(0,s.length(),Tag.class))s.removeSpan(old);
  if(owner.answering())return;
  Matcher m=TAG.matcher(s);
  while(m.find()){
   String name=m.group(1);
   s.setSpan(new Tag(labels.getOrDefault(name,SkillQuery.label(name))),m.start(),m.end(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
  }
 }
 // Match the desktop inline reference. The icon doubles as a remove button
 // only after a tap, so arming it never changes the line break or caret.
 final class Tag extends ReplacementSpan {
  final String text;
  final Path mark=new Path();
  Tag(String text){
   this.text=text;
   mark.moveTo(4,6);mark.lineTo(11,2);mark.lineTo(16,5);mark.lineTo(16,14);
   mark.lineTo(9,18);mark.lineTo(4,15);mark.close();
   mark.moveTo(4,6);mark.lineTo(9,9);mark.lineTo(16,5);
   mark.moveTo(9,9);mark.lineTo(9,18);mark.moveTo(4,11);mark.lineTo(9,14);
  }
  TextPaint ink(Paint p){
   TextPaint t=new TextPaint(p);t.setColor(a.BLUE);
   t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return t;
  }
  int slot(Paint p){return Math.round(p.getTextSize())+a.dp(4);}
  int width(Paint p){
   int available=editor.getWidth()-editor.getTotalPaddingLeft()-editor.getTotalPaddingRight();
   int natural=slot(p)+(int)Math.ceil(ink(p).measureText(text))+a.dp(2);
   return available>0?Math.min(natural,available):natural;
  }
  public int getSize(Paint p,CharSequence s,int start,int end,Paint.FontMetricsInt fm){
   if(fm!=null)p.getFontMetricsInt(fm);return width(p);
  }
  public void draw(Canvas c,CharSequence s,int start,int end,float x,int top,int y,int bottom,Paint p){
   TextPaint t=ink(p);
   float em=p.getTextSize(),mid=y+(p.ascent()+p.descent())/2;
   if(armed==this){
    t.setColor(a.ui.mix(a.ui.panel,a.BLUE,.12f));
    c.drawRoundRect(x,top,x+width(p),bottom,a.dp(5),a.dp(5),t);t.setColor(a.BLUE);
   }
   String label=TextUtils.ellipsize(text,t,Math.max(0,width(p)-slot(p)),TextUtils.TruncateAt.END).toString();
   c.drawText(label,x+slot(p),y,t);
   c.save();c.translate(x,mid-em/2);c.scale(em/20,em/20);
   t.setStyle(Paint.Style.STROKE);t.setStrokeWidth(1.65f);
   t.setStrokeJoin(Paint.Join.ROUND);t.setStrokeCap(Paint.Cap.ROUND);
   if(armed==this){c.drawLine(5,5,15,15,t);c.drawLine(15,5,5,15,t);}
   else c.drawPath(mark,t);
   c.restore();
  }
 }
 Tag hit,armed;
 final Runnable disarm=this::clearSelection;
 void clearSelection(){armed=null;editor.invalidate();}
 boolean touch(MotionEvent e){
  int action=e.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN){
   hit=at(e,false);
   if(hit!=armed)disarm.run();
  }
  if(hit==null)return false;
  if(action==MotionEvent.ACTION_UP){
   Editable s=editor.getText();
   if(at(e,false)==hit){
    a.h.removeCallbacks(disarm);
    if(armed==hit&&at(e,true)==hit){
     int l=s.getSpanStart(hit),r=s.getSpanEnd(hit);
     if(l>=0){
      if(r<s.length()&&s.charAt(r)==' '&&(l==0||Character.isWhitespace(s.charAt(l-1))||r+1==s.length()))r++;
      s.delete(l,r);
     }
    }else if(armed==hit)disarm.run();
    else{armed=hit;editor.invalidate();a.h.postDelayed(disarm,4500);}
   }
   hit=null;
  }else if(action==MotionEvent.ACTION_CANCEL)hit=null;
  return true;
 }
 Tag at(MotionEvent e,boolean iconOnly){
  Layout layout=editor.getLayout();if(layout==null||!editor.isEnabled())return null;
  float x=e.getX()+editor.getScrollX()-editor.getTotalPaddingLeft();
  float y=e.getY()+editor.getScrollY()-editor.getTotalPaddingTop();
  Editable s=editor.getText();
  for(Tag t:s.getSpans(0,s.length(),Tag.class)){
   int pos=s.getSpanStart(t),line=layout.getLineForOffset(pos);
   float left=layout.getPrimaryHorizontal(pos);
   int width=iconOnly?Math.max(a.dp(30),t.slot(editor.getPaint())):t.width(editor.getPaint());
   if(y>=layout.getLineTop(line)&&y<layout.getLineBottom(line)&&x>=left&&x<=left+width)return t;
  }
  return null;
 }
}
