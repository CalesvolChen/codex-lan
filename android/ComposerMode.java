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
  hints.setFocusable(false);hints.setBackgroundColor(a.ui.panel);
  hints.addView(preview,-1,-2);
  preview.setOnClickListener(v->focus());
  field=new FrameLayout(a){
   protected void onMeasure(int width,int height){
    // Use the animated, inset-adjusted column. A floating IME need not consume any height.
    int cap=Math.max(a.dp(44),Math.round(available*.4f)-a.dp(62));
    int limit=full?MeasureSpec.getSize(height):Math.min(cap,MeasureSpec.getSize(height));
    int spec=MeasureSpec.makeMeasureSpec(limit,full?MeasureSpec.EXACTLY:MeasureSpec.AT_MOST);
    boolean overlay=hints.getVisibility()==VISIBLE;
    View content=overlay?hints:e;
    content.measure(width,spec);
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
  display();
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
   count.setText((predicted?"预测 · ":"")+Character.codePointCount(text,0,text.length())+" 字");
  }
  field.requestLayout();
 }
 void columns(){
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
  if(!full&&a.composer==owner&&a.editor.hasFocus()){a.root.requestFocus();a.hide();}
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
