package lan.codex.mobile;

import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.hardware.input.InputManager;
import android.view.*;
import android.view.inputmethod.BaseInputConnection;
import android.widget.*;
import static android.view.KeyEvent.*;
import static lan.codex.mobile.Main.*;

// The Pad's pogo keyboard is reported as internal. Do not filter by isExternal().
final class Tablet implements InputManager.InputDeviceListener {
 final Main a;
 final SpaceHold spaceHold;
 final EnterGate enter=new EnterGate();
 Tablet(Main owner){a=owner;spaceHold=new SpaceHold(a);}
 InputManager inputs;
 SharedPreferences settings;
 boolean tablet,connected,active;
 ImageView button;
 TextView connection;
 final Runnable rescan=this::refresh;
 void init(){
  tablet=a.getResources().getConfiguration().smallestScreenWidthDp>=600;
  if(!tablet)return;
  settings=a.getSharedPreferences("tablet",0);
  inputs=a.getSystemService(InputManager.class);
  refresh();
 }
 boolean split(){return tablet&&a.mobile.wide();}
 void remember(){
  if(!split()||a.thread.isEmpty())return;
  a.ws.put("tablet.last",Workspace.obj("id",a.thread,"title",a.title,
    "project",a.projectName,"projectKey",a.conversationProject).toString());
 }
 void resumeChat(){
  org.json.JSONObject row=null;
  try{row=new org.json.JSONObject(a.ws.get("tablet.last"));}catch(org.json.JSONException ignored){}
  if(row==null||row.optString("id").isEmpty())
   row=Workspace.obj("id","new:","title","新会话","project","常规会话");
  a.projectName=row.optString("project");a.chat(row);
 }
 boolean landscape(){
  Configuration c=a.getResources().getConfiguration();
  return tablet&&c.orientation==Configuration.ORIENTATION_LANDSCAPE&&c.screenWidthDp>=840;
 }
 boolean desktop(){return active&&landscape();}
 void start(){
  if(!tablet)return;
  inputs.registerInputDeviceListener(this,a.h);
  refresh();
 }
 void stop(){
  if(!tablet)return;
  inputs.unregisterInputDeviceListener(this);
  a.h.removeCallbacks(rescan);
 }
 void changed(){
  if(!tablet||!a.resumed)return;
  a.h.removeCallbacks(rescan);a.h.postDelayed(rescan,200);
 }
 public void onInputDeviceAdded(int id){changed();}
 public void onInputDeviceRemoved(int id){if(spaceHold.field!=null&&spaceHold.device==id)cancelVoice();changed();}
 public void onInputDeviceChanged(int id){changed();}
 boolean physical(){
  for(int id:inputs.getInputDeviceIds()){
   InputDevice d=inputs.getInputDevice(id);
   if(d!=null&&!d.isVirtual()&&d.isEnabled()&&d.getKeyboardType()==InputDevice.KEYBOARD_TYPE_ALPHABETIC)
    return true;
  }
  return false;
 }
 int preference(){return settings.getInt("mode",0);}
 void refresh(){
  boolean was=active,old=connected;
  connected=physical();
  active=preference()==0?connected:preference()==1;
  if(a.root==null)return;
  if(was!=active){
   if(a.screen.equals("chat")){
    a.mobile.applyLayout();
    if(active&&connected&&(a.getCurrentFocus()==null||a.getCurrentFocus()==a.root))focusEditor();
   }
   if(a.screen.equals("list"))a.library.keyHints();
  }
  if(!active||!connected)cancelVoice();
  if(old!=connected&&active&&connected&&a.hasWindowFocus()&&a.editor!=null&&
     (a.getCurrentFocus()==null||a.getCurrentFocus()==a.root))focusEditor();
  if((old!=connected||was!=active)&&a.composer!=null)a.composer.layoutDock();
  if(a.editor!=null&&old!=connected&&a.editor.hasFocus()&&!a.ws.locked&&a.hasWindowFocus()){
   if(connected&&active)a.hide();
   else if(!connected)a.editor.post(()->{
    if(a.editor!=null&&a.editor.hasFocus()&&!connected&&a.hasWindowFocus()&&!a.ws.locked)
     a.getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(a.editor,0);
   });
  }
  paint();
 }
 void header(){
  if(!tablet||a.mobile.width()<600)return;
  button=a.ui.action("keyboard","交互模式",23,GREY,this::show);
  a.add(a.bar,button,46,48);paint();
 }
 void paint(){
  if(connection!=null){
   connection.setText((connected?"已连接实体键盘":"未连接实体键盘")+"    ·    当前为"+(active?"键盘模式":"触控模式"));
   a.ui.lead(connection,"keyboard",active?a.BLUE:GREY,20,9);
  }
  if(button==null)return;
  button.setImageDrawable(a.ui.icon("keyboard",active?a.BLUE:GREY,23));
  String label=(active?"键盘模式":"触控模式")+(preference()==0?" · 自动":" · 手动");
  button.setContentDescription(label+"，切换模式与快捷键");
  button.setTooltipText(label+"  Ctrl+/");
 }
 void focusEditor(){
  EditText e=a.editor;
  if(e==null||a.ws.locked)return;
  e.requestFocus();
 }
 void entered(){
  if(active&&connected&&a.editor!=null&&!a.ws.locked)focusEditor();
 }
 void show(){
  if(!tablet||a.ws.locked||a.isFinishing())return;
  a.studio.close();a.hide();
  Panel p=new Panel(a,"平板交互");a.studio.sheet=p;
  LinearLayout body=a.box(true);a.pad(body,12,4);
  TextView info=connection=a.txt("",14,GREY,false);p.setOnDismissListener(d->{if(connection==info)connection=null;});
  paint();info.setGravity(Gravity.CENTER_VERTICAL);
  a.add(body,info,-1,36);a.gap(body,8);
  TabSwipe modes=new TabSwipe(a);modes.pages(3,this::preference,i->modes.getChildAt(i).performClick(),null);
  modes.setBackground(a.bg(LIGHT,16));a.pad(modes,4,4);
  for(int i=0;i<3;i++){
   int value=i;boolean on=preference()==i;
   TextView t=a.button(new String[]{"自动切换","键盘模式","触控模式"}[i],on?INK:0,on?WHITE:INK,()->{
    p.dismiss();settings.edit().putInt("mode",value).apply();refresh();
   });
   t.setSelected(on);t.setTextSize(15);t.setFocusable(true);t.setMinimumHeight(a.dp(44));a.fill(modes,t);
  }
  a.add(body,modes,-1,-2);a.gap(body,10);
  body.addView(a.txt("自动切换会跟随实体键盘的连接状态。手动选择的模式会保留到下次更改。",13,GREY,false));
  a.gap(body,16);a.line(body);a.gap(body,12);
  body.addView(a.ui.heading("键盘模式快捷键",16));a.gap(body,5);
  String[][] keys={{"问题目录","Ctrl + J"},{"上一个问题","Ctrl + Shift + J"},{"切换会话","Ctrl + P"},{"新对话","Ctrl + N"},{"聚焦输入框","Ctrl + L"},
    {"应用预测","Tab"},{"实体键盘发送","Enter"},{"换行","Ctrl / Shift + Enter"},{"按住说话，松开识别","长按空格"},{"取消听写","Esc"},{"搜索正文","Ctrl + F"},{"快捷指令","Ctrl + K"},
    {"聚焦会话搜索","Ctrl + B"},{"显示或收起本轮详情","Ctrl + Shift + B"},
    {"翻阅消息","PgUp / PgDn"},{"回到最新消息","Ctrl + End"},{"切换模式与快捷键","Ctrl + /"}};
  for(String[] pair:keys){
   if((!connected||!active)&&(pair[1].equals("Tab")||pair[1].equals("长按空格")||pair[0].equals("取消听写")))continue;
   LinearLayout line=a.box(false);a.fill(line,a.txt(pair[0],14,INK,false));
   TextView key=a.txt(pair[1],13,GREY,true);key.setBackground(a.ui.border(a.ui.soft,a.ui.line,7));a.pad(key,9,3);
   line.addView(key);a.add(body,line,-1,32);
  }
  a.gap(body,8);body.addView(a.txt("在会话列表里点按触控板右键可管理会话。分栏快捷键仅在窗口足够宽时生效。",13,GREY,false));
  p.showBody(body,true);
 }
 void cancelVoice(){
  enter.invalidate();tabHeld=false;
  spaceHold.clear();
  if(a.dictation!=null&&a.dictation.keyboard)a.dictation.cancel();
 }
 boolean tabHeld;
 boolean predictionKey(KeyEvent e){
  if(e.getKeyCode()!=KEYCODE_TAB||!active||!connected||!e.hasNoModifiers()||a.ws.locked||!a.resumed
     ||!a.hasWindowFocus()||a.editor==null||!a.editor.hasFocus()||a.composer==null)return false;
  if(e.getAction()==ACTION_UP){boolean held=tabHeld;tabHeld=false;return held;}
  if(e.getRepeatCount()!=0)return tabHeld;
  tabHeld=false;
  if(e.getAction()!=ACTION_DOWN||e.isCanceled()||a.editor.length()!=0
     ||BaseInputConnection.getComposingSpanStart(a.editor.getText())>=0)return false;
  a.composer.fillVisiblePrediction();
  return tabHeld=a.editor.length()>0;
 }
 boolean voiceKey(KeyEvent e){return tablet&&spaceHold.handle(e);}
 boolean dispatch(KeyEvent e){
  if(!tablet||a.ws.locked||!a.resumed||!a.hasWindowFocus()||(!a.screen.equals("chat")&&!a.screen.equals("list")))return false;
  boolean down=e.getAction()==ACTION_DOWN;
  boolean fire=down&&e.getRepeatCount()==0&&!e.isCanceled();
  boolean chat=a.editor!=null;
  int k=e.getKeyCode();
  if(e.hasModifiers(META_CTRL_ON)&&k==KEYCODE_SLASH){if(fire)show();return true;}
  if(!active)return false;
  if(chat&&k==KEYCODE_TAB)return predictionKey(e);
  if(chat&&a.timeline!=null&&k==KEYCODE_J&&(e.hasModifiers(META_CTRL_ON)||e.hasModifiers(META_CTRL_ON|META_SHIFT_ON))){
   if(a.handoff.composing()||a.composer.answering())return false;
   if(fire){if(e.isShiftPressed())a.timeline.directory.previous();else a.timeline.directory.show();}
   return true;
  }
  if(chat&&a.editor.hasFocus()&&(k==KEYCODE_ENTER||k==KEYCODE_NUMPAD_ENTER)){
   boolean newline=e.hasModifiers(META_CTRL_ON)||e.hasModifiers(META_SHIFT_ON);
   if(!newline&&(!connected||!e.hasNoModifiers()))return false;
   boolean composing=BaseInputConnection.getComposingSpanStart(a.editor.getText())>=0;
   boolean virtual=e.getDeviceId()==KeyCharacterMap.VIRTUAL_KEYBOARD||(e.getFlags()&FLAG_SOFT_KEYBOARD)!=0;
   if(!newline){
    if(virtual){
     if(!fire||!enter.forwarded(e.getEventTime(),composing))return false;
    }else{
     if(!e.isFromSource(InputDevice.SOURCE_KEYBOARD))return false;
     if(fire&&!enter.accept(e.getDownTime(),e.getDeviceId(),composing))return true;
    }
   }
   if(composing)return false;
   if(fire){
    if(newline){
     int x=a.editor.getSelectionStart(),y=a.editor.getSelectionEnd();
     if(x>=0&&y>=0)a.editor.getText().replace(Math.min(x,y),Math.max(x,y),"\n");
    }else{
     if(a.composer!=null&&a.editor.length()==0&&physical())a.composer.fillVisiblePrediction();
     submit();
    }
   }
   return true;
  }
  if(e.hasModifiers(META_CTRL_ON)){
   switch(k){
    case KEYCODE_P:if(fire)new ThreadPicker(a).show();return true;
    case KEYCODE_N:
     if(fire&&!a.sending){
      if(a.composer!=null&&!a.composer.files.isEmpty())a.toast("请先处理当前附件");
      else if(a.timeline!=null)Composer.fromConversation(a);
      else if(!chat)Composer.projects(a);
      else focusEditor();
     }
     return true;
    case KEYCODE_L:if(fire){if(chat)focusEditor();else a.eSearch.requestFocus();}return true;
    case KEYCODE_F:
     if(fire){if(a.timeline!=null)a.ws.search(a.thread);else if(!chat){a.eSearch.requestFocus();a.eSearch.selectAll();}}
     return true;
    case KEYCODE_K:if(fire&&a.timeline!=null)a.mobile.commands();return true;
    case KEYCODE_B:
     if(fire&&chat){
      if(a.sidebar!=null){a.sidebar.search.requestFocus();a.sidebar.search.selectAll();}
      else a.ws.panel();
     }
     return true;
    case KEYCODE_MOVE_END:
     if(a.timeline==null||editing())return false;
     if(fire)a.bottom();return true;
   }
  }
  if(chat&&k==KEYCODE_B&&e.hasModifiers(META_CTRL_ON|META_SHIFT_ON)){
   if(fire)a.mobile.toggle(true);return true;
  }
  if(e.hasNoModifiers()){
   if(k==KEYCODE_ESCAPE&&a.getCurrentFocus() instanceof EditText){
    if(fire){EditText field=(EditText)a.getCurrentFocus();
     if(field!=a.editor&&field.length()>0)field.setText("");
     else if(field!=a.editor&&chat&&connected)focusEditor();
     else{a.root.requestFocus();a.hide();}
    }
    return true;
   }
   if((k==KEYCODE_PAGE_UP||k==KEYCODE_PAGE_DOWN)&&a.scroll!=null&&!editing()){
    if(down&&a.timeline!=null){a.timeline.reading.touched=true;a.timeline.reading.moved=true;a.timeline.reading.schedule();}
    if(down)a.scroll.smoothScrollBy(0,(k==KEYCODE_PAGE_UP?-1:1)*a.scroll.getHeight()*4/5);
    return true;
   }
  }
  return false;
 }
 boolean editing(){return a.getCurrentFocus() instanceof EditText&&((EditText)a.getCurrentFocus()).length()>0;}
 void submit(){
  if(a.editor==null||a.composer==null||a.sending||a.composer.queueing||a.ws.locked)return;
  if(BaseInputConnection.getComposingSpanStart(a.editor.getText())>=0)return;
  // Do not invoke the Stop action shared by the send button on empty running turns.
  if(a.editor.getText().toString().trim().isEmpty()&&a.composer.files.isEmpty())return;
  a.studio.send();
 }
 void row(View v,org.json.JSONObject o){
  if(!tablet)return;
  v.setOnContextClickListener(view->{if(!active||a.ws.locked)return false;a.ws.manage(o);return true;});
  v.setOnHoverListener((view,e)->{
   if(e.getActionMasked()==MotionEvent.ACTION_HOVER_EXIT)view.setForeground(null);
   else if(active&&e.getActionMasked()==MotionEvent.ACTION_HOVER_ENTER)
    view.setForeground(a.bg((a.BLUE&0xffffff)|0x16000000,13));
   return false;
  });
 }
}
