package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import static lan.codex.mobile.Main.*;

final class VoiceControl extends LinearLayout {
 final Composer owner;
 final Main a;
 final LinearLayout group;
 final ImageView arrow;
 final TextView state;
 final View divider;
 PopupWindow popup;
 VoiceControl(Composer c){
  super(c.a);owner=c;a=c.a;setGravity(Gravity.CENTER_VERTICAL);
  group=a.box(false);group.setGravity(Gravity.CENTER_VERTICAL);a.add(this,group,-2,38);
  a.add(group,c.mic,40,38);
  state=a.button("",0,a.BLUE,this::options);state.setTextSize(13);
  state.setGravity(Gravity.CENTER);a.one(state);a.add(group,state,-2,38);
  divider=new View(a);divider.setBackgroundColor(a.ui.line);a.add(group,divider,1,16);
  arrow=a.ui.action("down","键盘听写设置",16,GREY,this::options);a.add(group,arrow,34,38);
  update();
 }
 void update(){
  boolean enabled=a.tablet.connected&&a.tablet.active;
  Dictation d=a.dictation;
  boolean busy=enabled&&d!=null&&d.keyboard;
  boolean direct=enabled&&(busy?d.sendOnRelease:owner.voiceDirect());
  if(!enabled&&popup!=null)popup.dismiss();
  setPadding(0,0,a.dp(enabled?8:4),0);
  group.setBackground(enabled?a.bg(busy||direct?a.ui.shade(a.BLUE):LIGHT,20):null);
  arrow.setVisibility(enabled?VISIBLE:GONE);divider.setVisibility(enabled?VISIBLE:GONE);
  arrow.setImageDrawable(a.ui.icon(busy?"clear":"down",busy||direct?a.BLUE:GREY,16));
  String desc=busy?"取消听写":"键盘听写设置，当前"+(direct?"直接发送":"回填到输入框");
  arrow.setContentDescription(desc);arrow.setTooltipText(desc);
  owner.mic.setImageDrawable(a.ui.icon(busy?"transcript":"mic",busy||direct?a.BLUE:INK,enabled?20:22));
  owner.mic.setContentDescription(busy?"取消听写":"听写");
  owner.mic.setTooltipText(busy?"Esc 取消":enabled?"听写 · 按住 Ctrl + M 说话":"听写");
  state.setVisibility(busy||direct?VISIBLE:GONE);
  state.setText(busy?(d.uploading?"识别中":d.stop?"处理中":("录音 "+d.size/(Dictation.RATE*2)+"s"))+(direct?" · 发送":" · 回填"):"");
  state.setCompoundDrawablesRelativeWithIntrinsicBounds(!busy&&direct?a.ui.icon("send",a.BLUE,15):null,null,null,null);
  state.setPadding(0,0,a.dp(9),0);
 }
 void options(){
  if(a.dictation!=null){a.tablet.cancelVoice();return;}
  if(popup!=null)return;
  LinearLayout body=a.box(true);a.pad(body,6,6);
  PopupWindow p=new PopupWindow(body,a.dp(264),-2,true);
  popup=p;p.setOnDismissListener(()->popup=null);
  p.setBackgroundDrawable(a.ui.border(a.ui.panel,a.ui.line,16));p.setElevation(a.dp(8));
  p.setOutsideTouchable(true);p.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
  TextView title=a.txt("按住 Ctrl + M 说话",13,GREY,true);a.pad(title,12,8);body.addView(title);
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
