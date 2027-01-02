package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import static lan.codex.mobile.Main.*;

final class VoiceControl extends LinearLayout {
 final Composer owner;
 final Main a;
 final LinearLayout group;
 final ImageView arrow;
 final Shortcut compactHint,hint;
 final class Shortcut extends LinearLayout {
  final TextView mode;
  Shortcut(){
   super(VoiceControl.this.getContext());
   setGravity(Gravity.CENTER_VERTICAL);
   addView(a.txt("长按",12,GREY,false));a.space(this,4);
   TextView key=a.txt("空格",11,GREY,true);
   key.setBackground(a.ui.border(a.ui.soft,a.ui.line,4));a.pad(key,5,1);
   addView(key);a.space(this,4);addView(a.txt("说话 · ",12,GREY,false));
   mode=a.txt("",12,a.BLUE,true);addView(mode);
   setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
   for(int i=0;i<getChildCount();i++)getChildAt(i).setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
  }
  void showMode(boolean direct){
   mode.setText(direct?"直发":"回填");
   setContentDescription("长按空格说话，"+(direct?"直接发送":"回填到输入框"));
  }
 }
 final View divider;
 PopupWindow popup;
 VoiceControl(Composer c){
  super(c.a);owner=c;a=c.a;setGravity(Gravity.CENTER_VERTICAL);
  compactHint=new Shortcut();a.pad(compactHint,12,3);c.surface.addView(compactHint,-1,-2);
  hint=new Shortcut();a.pad(hint,4,0);
  a.add(this,hint,-2,38);a.space(this,7);
  c.surface.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
   if(or==ol||((r-l<a.dp(500))!=(or-ol<a.dp(500))))
    v.post(()->{if(a.composer==owner){update();owner.hint();}});
  });
  group=a.box(false);group.setGravity(Gravity.CENTER_VERTICAL);a.add(this,group,-2,38);
  a.add(group,c.mic,40,38);
  divider=new View(a);divider.setBackgroundColor(a.ui.line);a.add(group,divider,1,16);
  arrow=a.ui.action("down","键盘听写设置",16,GREY,this::options);a.add(group,arrow,34,38);
  update();
 }
 boolean narrow(){return owner.surface.getWidth()<a.dp(500);}
 boolean shownDirect;
 boolean willSend(){return owner.voiceDirect()&&Dictation.canSend(a,owner);}
 void refreshMode(){
  if(a.tablet.active&&a.tablet.connected&&a.dictation==null&&(shownDirect!=willSend()||a.sending!=(getVisibility()==GONE)))update();
 }
 void update(){
  boolean enabled=a.tablet.connected&&a.tablet.active;
  Dictation d=a.dictation;
  boolean busy=enabled&&d!=null&&d.keyboard;
  boolean direct=enabled&&(busy?d.sendOnRelease:willSend());
  shownDirect=direct;
  owner.recorder.update(busy?d:null);
  Shortcut visibleHint=narrow()?compactHint:hint;
  visibleHint.showMode(direct);
  boolean show=enabled&&!busy&&!a.sending;
  hint.setVisibility(show&&visibleHint==hint?VISIBLE:GONE);
  compactHint.setVisibility(show&&visibleHint==compactHint?VISIBLE:GONE);
  if(!enabled&&popup!=null)popup.dismiss();
  setPadding(0,0,a.dp(enabled?8:4),0);
  group.setBackground(enabled?a.bg(busy?a.ui.shade(a.BLUE):LIGHT,20):null);
  arrow.setVisibility(enabled?VISIBLE:GONE);divider.setVisibility(enabled?VISIBLE:GONE);
  arrow.setImageDrawable(a.ui.icon(busy?"clear":"down",busy?a.BLUE:GREY,16));
  String desc=busy?"取消听写":"键盘听写设置，当前"+(direct?"直接发送":"回填到输入框");
  arrow.setContentDescription(desc);arrow.setTooltipText(desc);
  owner.mic.setImageDrawable(a.ui.icon(busy?"transcript":"mic",busy?a.BLUE:INK,enabled?20:22));
  owner.mic.setContentDescription(busy?"取消听写":"听写");
  owner.mic.setTooltipText(busy?"Esc 取消":"听写");
 }
 void options(){
  if(a.dictation!=null){a.tablet.cancelVoice();return;}
  if(popup!=null)return;
  LinearLayout body=a.box(true);a.pad(body,6,6);
  PopupWindow p=new PopupWindow(body,a.dp(264),-2,true);
  popup=p;p.setOnDismissListener(()->popup=null);
  p.setBackgroundDrawable(a.ui.border(a.ui.panel,a.ui.line,16));p.setElevation(a.dp(8));
  p.setOutsideTouchable(true);p.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
  TextView title=a.txt("长按空格说话 · 默认操作",13,GREY,true);a.pad(title,12,8);body.addView(title);
  for(int i=0;i<2;i++){
   boolean send=i==1,on=owner.voiceDirect()==send;
   TextView option=a.button(send?"直接发送":"回填到输入框",on?a.ui.shade(a.BLUE):0,on?a.BLUE:INK,()->{
    p.dismiss();if(a.composer!=owner||a.ws.locked)return;
    a.ws.put("keyboardVoice",send?"send":"draft");update();a.tablet.focusEditor();
   });
   option.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);option.setTextSize(15);a.pad(option,12,6);
   option.setFocusable(true);option.setSelected(on);option.setCompoundDrawablePadding(a.dp(10));
   option.setCompoundDrawablesRelativeWithIntrinsicBounds(a.ui.icon(send?"send":"edit",on?a.BLUE:GREY,18),
     null,on?a.ui.icon("check",a.BLUE,17):null,null);
   a.add(body,option,-1,44);
  }
  TextView note=a.txt("已有草稿、附件或引用时，只回填文字。",12,GREY,false);a.pad(note,12,9);body.addView(note);
  // Give Android the measured height so a bottom-edge anchor opens upwards.
  body.measure(MeasureSpec.makeMeasureSpec(p.getWidth(),MeasureSpec.EXACTLY),
    MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
  p.setHeight(body.getMeasuredHeight());
  p.showAsDropDown(group,0,-a.dp(8),Gravity.END);
 }
 @Override protected void onDetachedFromWindow(){
  if(popup!=null)popup.dismiss();
  super.onDetachedFromWindow();
 }
}
