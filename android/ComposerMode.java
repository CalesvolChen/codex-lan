package lan.codex.mobile;

import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

// Keep one EditText and input connection while switching between reading and writing.
final class ComposerMode {
 final Composer owner;
 final Main a;
 final LinearLayout entry;
 final ImageView toggle;
 final TextView preview,count;
 int restoreY=-1;
 boolean cleared;
 boolean tracking,scrolling;
 float startX,startY;
 int caret,initialScroll;
 void remember(){
  EditText e=a.editor;
  if(e==null||owner.answering())return;
  String key="caret:"+owner.id;
  if(e.length()==0){a.prefs.edit().remove(key).apply();return;}
  int start=e.getSelectionStart(),end=e.getSelectionEnd();
  int y=e.hasFocus()?e.getScrollY():Math.max(0,restoreY);
  a.prefs.edit().putString(key,SendRecovery.digest(e.getText().toString())+":"+start+":"+end+":"+y).apply();
 }
 void restore(){
  EditText e=a.editor;
  String[] pos=a.prefs.getString("caret:"+owner.id,"").split(":");
  if(e.length()==0||pos.length!=4||!pos[0].equals(SendRecovery.digest(e.getText().toString())))return;
  try{
   int l=Integer.parseInt(pos[1]),r=Integer.parseInt(pos[2]);
   if(Math.min(l,r)<0||Math.max(l,r)>e.length())return;
   e.setSelection(r);restoreY=Integer.parseInt(pos[3]);
  }catch(NumberFormatException ignored){}
 }
 void changed(){
  tracking=false;
  restoreY=-1;
  if(a.editor.length()>0)cleared=false;
  else if(!owner.answering()&&!a.handoff.applying)cleared=true;
 }
 void focusChanged(boolean focused){
  EditText e=a.editor;
  if(!focused){
   restoreY=e.getScrollY();
   if(e.hasSelection())e.setSelection(e.getSelectionEnd());
  }else if(restoreY>=0){
   int y=restoreY;
   e.post(()->{
    if(a.composer!=owner||!e.hasFocus()||restoreY!=y||e.getLayout()==null)return;
    restoreY=-1;
    e.scrollTo(0,Math.min(y,Math.max(0,e.getLayout().getHeight()+e.getCompoundPaddingTop()+e.getCompoundPaddingBottom()-e.getHeight())));
    e.bringPointIntoView(e.getSelectionEnd());
   });
  }
 }
 final ScrollView hints;
 final FrameLayout field;
 boolean full;
 int available;
 int savedY,savedHintY;
 String savedText;
 float downX,downY;

 ComposerMode(Composer c){
  owner=c;a=c.a;
  EditText e=a.editor;
  entry=a.box(false);entry.setGravity(Gravity.TOP);
  preview=a.txt("",16,a.GREY,false);
  preview.setIncludeFontPadding(e.getIncludeFontPadding());
  preview.setLineSpacing(e.getLineSpacingExtra(),e.getLineSpacingMultiplier());
  a.pad(preview,12,10);
  hints=new ScrollView(a);
  hints.setFocusable(false);
  hints.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
  hints.addView(preview,-1,-2);
  preview.setOnClickListener(v->focus());
  field=new FrameLayout(a){
   // Keep the input connection, but paint only the preview over the rounded surface.
   @Override protected boolean drawChild(android.graphics.Canvas canvas,View child,long time){
    if(child==e&&hints.getVisibility()==VISIBLE)return false;
    return super.drawChild(canvas,child,time);
   }
   // Intercept before EditText can interpret a vertical drag as a selection.
   // Leave taps, holds, existing selections and non-finger input to Android.
   final int slop=ViewConfiguration.get(a).getScaledTouchSlop();
   boolean collapsedTouch,tap;
   public boolean dispatchTouchEvent(MotionEvent event){
    int action=event.getActionMasked();
    if(action==MotionEvent.ACTION_DOWN){
     scrolling=false;
     collapsedTouch=tap=!full&&!e.hasFocus()&&hints.getVisibility()==VISIBLE
       &&event.getToolType(0)==MotionEvent.TOOL_TYPE_FINGER;
     tracking=e.hasFocus()&&e.isEnabled()&&e.length()>0&&!e.hasSelection()
       &&event.getToolType(0)==MotionEvent.TOOL_TYPE_FINGER&&hints.getVisibility()!=VISIBLE;
     startX=event.getX();startY=event.getY();
     caret=e.getSelectionEnd();initialScroll=e.getScrollY();
    }
    // A collapsed preview has no scroll range. A tap anywhere in its bounds
    // should edit immediately, even when keyboard navigation owns focus.
    if(collapsedTouch){
     if(event.getPointerCount()!=1||Math.hypot(event.getX()-startX,event.getY()-startY)>slop)tap=false;
     if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
      collapsedTouch=false;
      if(action==MotionEvent.ACTION_UP&&tap&&event.getEventTime()-event.getDownTime()<ViewConfiguration.getLongPressTimeout())
       preview.performClick();
     }
     return true;
    }
    if(event.getPointerCount()!=1||!e.hasFocus())tracking=false;
    if(tracking&&action==MotionEvent.ACTION_MOVE){
     float dx=Math.abs(event.getX()-startX),dy=Math.abs(event.getY()-startY);
     if(event.getEventTime()-event.getDownTime()>=ViewConfiguration.getLongPressTimeout())tracking=false;
     else if(Math.max(dx,dy)>slop){
      tracking=false;
      if(dy>dx*1.35f&&e.getLayout()!=null&&caret>=0){
       scrolling=true;
       MotionEvent cancel=MotionEvent.obtain(event);
       cancel.setAction(MotionEvent.ACTION_CANCEL);
       try{super.dispatchTouchEvent(cancel);}finally{cancel.recycle();}
       if(caret<=e.length()&&(e.hasSelection()||e.getSelectionEnd()!=caret))e.setSelection(caret);
      }
     }
    }
    if(scrolling){
     if(action==MotionEvent.ACTION_MOVE&&event.getPointerCount()==1&&e.getLayout()!=null){
      int max=e.getLayout().getHeight()+e.getCompoundPaddingTop()+e.getCompoundPaddingBottom()-e.getHeight();
      e.scrollTo(0,Math.max(0,Math.min(max,initialScroll+Math.round(startY-event.getY()))));
     }
     if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)scrolling=false;
     return true;
    }
    return super.dispatchTouchEvent(event);
   }
   protected void onMeasure(int width,int height){
    // Use the animated, inset-adjusted column. A floating IME need not consume any height.
    int cap=Math.max(a.dp(44),Math.round(available*.4f)-a.dp(62));
    int limit=full?MeasureSpec.getSize(height):Math.min(cap,MeasureSpec.getSize(height));
    int spec=MeasureSpec.makeMeasureSpec(limit,full?MeasureSpec.EXACTLY:MeasureSpec.AT_MOST);
    boolean overlay=hints.getVisibility()==VISIBLE;
    View content=overlay?hints:e;
    content.measure(width,spec);
    if(overlay&&!full){
     // Allow the last line (including shortcut labels) to fit before scrolling.
     int natural=preview.getMeasuredHeight();
     if(natural>limit&&natural<=limit+preview.getLineHeight()&&natural<=MeasureSpec.getSize(height))
      hints.measure(width,MeasureSpec.makeMeasureSpec(natural,MeasureSpec.EXACTLY));
    }
    int h=Math.max(a.dp(44),content.getMeasuredHeight());
    if(overlay)e.measure(width,MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY));
    setMeasuredDimension(MeasureSpec.getSize(width),h);
   }
  };
  field.addView(e,-1,-1);field.addView(hints,-1,-1);
  entry.addView(field,new LinearLayout.LayoutParams(0,-2,1));
  toggle=a.ui.action("fullscreen","全屏编辑",19,a.GREY,()->{if(full)leave();else open();});
  a.add(entry,toggle,40,44);
  count=a.txt("",13,a.GREY,false);count.setGravity(Gravity.CENTER);
  count.setVisibility(View.GONE);a.add(c.surface,count,-1,26);
  hints.setFillViewport(true);
  restore();display();
 }
 void focus(){
  if(a.composer!=owner||!a.editor.isEnabled())return;
  a.editor.requestFocus();
  if(!a.tablet.connected||!a.tablet.active)
   a.getSystemService(InputMethodManager.class).showSoftInput(a.editor,0);
 }
 void display(){
  EditText e=a.editor;
  boolean editing=full||e.hasFocus();
  boolean predicted=e.length()==0&&!owner.prediction.isEmpty()&&owner.files.isEmpty()&&!owner.answering();
  boolean overlay=predicted||!editing&&e.length()>0;
  hints.setVisibility(overlay?View.VISIBLE:View.GONE);
  e.setImportantForAccessibility(overlay&&!editing?View.IMPORTANT_FOR_ACCESSIBILITY_NO:View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
  if(overlay){
   preview.setTextColor(predicted?a.GREY:a.INK);
   preview.setMaxLines(editing?Integer.MAX_VALUE:2);
   preview.setEllipsize(editing?null:TextUtils.TruncateAt.END);
   CharSequence text=predicted?e.getHint():e.getText().toString();
   if(!TextUtils.equals(preview.getText(),text)){preview.setText(text);hints.scrollTo(0,0);}
   if(!editing)hints.scrollTo(0,0);
  }
  if(full){
   CharSequence text=predicted?owner.prediction:e.getText();
   count.setText(Character.codePointCount(text,0,text.length())+" 字");
  }
  field.requestLayout();
 }
 void columns(){
  if(a.deck.active()&&a.deck.wide()){a.deck.sidebar();return;}
  for(View view:new View[]{a.sidebar,a.mobile.divider,a.mobile.panel})
   if(view!=null)view.setVisibility(full?View.GONE:View.VISIBLE);
 }
 void size(boolean expand){
  full=expand;
  columns();
  a.root.setVisibility(full?View.GONE:View.VISIBLE);
  for(View v:new View[]{owner.surface,entry}){
   LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)v.getLayoutParams();
   lp.height=full?0:-2;lp.weight=full?1:0;v.setLayoutParams(lp);
  }
  count.setVisibility(full?View.VISIBLE:View.GONE);
  toggle.setImageDrawable(a.ui.icon(full?"restore":"fullscreen",a.GREY,19));
  toggle.setContentDescription(full?"收起全屏编辑":"全屏编辑");
  toggle.setTooltipText(toggle.getContentDescription());
  owner.layoutDock();
 }
 void open(){
  if(a.composer!=owner||owner.answering())return;
  savedHintY=hints.getScrollY();savedY=a.editor.getScrollY();savedText=a.editor.hasFocus()?a.editor.getText().toString():null;
  size(true);focus();
 }
 void leave(){
  if(!full)return;
  size(false);
  EditText e=a.editor;
  if(savedText!=null&&savedText.contentEquals(e.getText())){
   int y=savedY;
   e.addOnLayoutChangeListener(new View.OnLayoutChangeListener(){
    public void onLayoutChange(View v,int l,int t,int r,int b,int x,int z,int w,int h){
     v.removeOnLayoutChangeListener(this);
     if(!full&&a.composer==owner&&hints.isShown())hints.scrollTo(0,savedHintY);
     if(!full&&a.composer==owner&&e.getLayout()!=null)
      e.scrollTo(0,Math.min(y,Math.max(0,e.getLayout().getHeight()+e.getCompoundPaddingTop()+e.getCompoundPaddingBottom()-e.getHeight())));
    }
   });
  }
  savedText=null;
 }
 void sent(){
  if(full){leave();a.root.requestFocus();a.hide();}
 }
 boolean back(){
  if(!full)return false;
  if(owner.motion.keyboardVisible())a.hide();else leave();
  return true;
 }
 void readChat(){
  if(full||a.composer!=owner||!a.editor.hasFocus()||a.dictation!=null||a.tablet.spaceHold.pending)return;
  focusChanged(false);
  a.root.requestFocus();a.hide();
 }
 void chatTouch(MotionEvent event){
  if(full||!a.editor.hasFocus())return;
  int action=event.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN){downX=event.getRawX();downY=event.getRawY();}
  if(action==MotionEvent.ACTION_UP&&event.getEventTime()-event.getDownTime()<ViewConfiguration.getLongPressTimeout()
    &&Math.hypot(event.getRawX()-downX,event.getRawY()-downY)<ViewConfiguration.get(a).getScaledTouchSlop()){
   android.graphics.Rect rect=new android.graphics.Rect();
   if(a.scroll.getGlobalVisibleRect(rect)&&rect.contains((int)downX,(int)downY))readChat();
  }
 }
}
