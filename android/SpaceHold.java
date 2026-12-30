package lan.codex.mobile;

import android.view.*;
import android.view.inputmethod.BaseInputConnection;
import android.widget.EditText;
import static android.view.KeyEvent.*;

// Consume one hardware press, including auto-repeat, until its matching release.
final class SpaceHold {
 static final int DELAY=350;
 final Main a;
 SpaceHold(Main a){this.a=a;}
 EditText field;
 boolean pending,focused;
 int device;
 boolean captured,observing;
 String original;
 int start,end;
 // Sogou keeps its candidates outside the composing span and may consume
 // even a plain space. Observe the first press but let the IME handle it.
 boolean beforeIme(KeyEvent e){
  if(e.getKeyCode()==KEYCODE_SPACE&&e.getAction()==ACTION_DOWN&&e.getRepeatCount()==0&&field==null){
   if(!handle(e))return false;
   start=field.getSelectionStart();end=field.getSelectionEnd();
   original=field.getText().toString();observing=true;
   return false;
  }
  return handle(e);
 }
 boolean imeSpace(){
  if(!observing||field==null||start<0||end<0)return false;
  int i=Math.min(start,end),j=Math.max(start,end);
  return (original.substring(0,i)+" "+original.substring(j)).contentEquals(field.getText());
 }
 final Runnable begin=this::begin;
 boolean eligible(){
  return a.tablet.tablet&&a.tablet.active&&a.tablet.connected&&a.resumed&&a.hasWindowFocus()
    &&!a.ws.locked&&a.screen.equals("chat")&&a.composer!=null&&!a.composer.queueing
    &&!a.sending&&!a.mobile.readonly&&a.editor!=null&&a.editor.isEnabled()
    &&BaseInputConnection.getComposingSpanStart(a.editor.getText())<0;
 }
 void clear(){
  a.h.removeCallbacks(begin);field=null;pending=false;observing=false;original=null;
 }
 void begin(){
  if(!pending)return;
  pending=false;
  if(field!=a.editor||!eligible()||a.dictation!=null||!a.tablet.physical())return;
  if(!field.hasFocus()&&!field.requestFocus())return;
  if(observing){
   // A selected candidate or other edit belongs to the user. Only undo
   // the single literal space from this press, at its original selection.
   if(!imeSpace())return;
   int i=Math.min(start,end),j=Math.max(start,end);
   field.getText().replace(i,i+1,original.substring(i,j));
   field.setSelection(start,end);
  }
  Dictation.hold(a);
 }
 void space(){
  a.h.removeCallbacks(begin);pending=false;
  if(observing){
   if(imeSpace()&&field==a.editor)a.composer.acceptPrediction();
   return;
  }
  if(!focused||field!=a.editor||!eligible()||!field.hasFocus())return;
  int i=field.getSelectionStart(),j=field.getSelectionEnd();
  if(i>=0&&j>=0)field.getText().replace(Math.min(i,j),Math.max(i,j)," ");
 }
 boolean handle(KeyEvent e){
  int key=e.getKeyCode();
  boolean down=e.getAction()==ACTION_DOWN;
  Dictation d=a.dictation;
  boolean recording=d!=null&&d.keyboard;
  if(key==KEYCODE_ESCAPE&&(recording||field!=null)){
   if(down)a.tablet.cancelVoice();
   return true;
  }
  if(key!=KEYCODE_SPACE){
   // A fast typist may press the next letter before lifting Space.
   if(pending&&down&&!isModifierKey(key))space();
   return false;
  }
  if((e.getFlags()&FLAG_SOFT_KEYBOARD)!=0||!e.isFromSource(InputDevice.SOURCE_KEYBOARD))return false;
  // Esc can clear the session while the keyboard still emits repeats.
  if(captured&&device==e.getDeviceId()&&field==null){
   if(e.getAction()==ACTION_UP){captured=false;return true;}
   if(e.getRepeatCount()>0)return true;
   captured=false;
  }
  if(field!=null&&device==e.getDeviceId()){
   // If the IME declined the first down it reaches Activity.dispatchKeyEvent.
   if(down&&e.getRepeatCount()==0)observing=false;
   if(e.isCanceled()){a.tablet.cancelVoice();return true;}
   if(e.getAction()==ACTION_UP){
    captured=false;
    if(pending)space();
    else if(recording&&!d.stop&&a.tablet.physical())d.finish(false);
    else if(recording&&!d.stop)d.cancel();
    clear();
   }
   return true;
  }
  if(!down||e.getRepeatCount()!=0||e.isCanceled()||!e.hasNoModifiers()||field!=null||
     a.dictation!=null||!eligible())return false;
  View current=a.getCurrentFocus();
  if(current!=null&&current!=a.editor&&current!=a.root&&current!=a.scroll)return false;
  captured=true;field=a.editor;focused=field.hasFocus();device=e.getDeviceId();pending=true;
  a.h.postAtTime(begin,e.getDownTime()+DELAY);
  return true;
 }
}
