package lan.codex.mobile;

import android.content.pm.PackageManager;
import android.media.*;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import org.json.JSONObject;

final class Dictation {
 static final int HOLD_REQUEST=784, REQUEST=78, RATE=16000, LIMIT=RATE*2*60, BLOCK=1600;
 enum Phase {IDLE,STARTING,LIVE,STOPPING,UPLOADING}
 final Main a;
 final Composer owner;
 final int start,end;
 final String original,thread,answerContext;
 String capturedTurn="",capturedActivity="";
 boolean direct,sendOnRelease;
 boolean eligible(){
  return thread.equals(a.thread)&&original.isEmpty()&&canSend(a,owner);
 }
 static boolean canSend(Main a,Composer owner){
  String thread=a.thread;
  return a.editor!=null&&a.editor.length()==0&&owner.files.isEmpty()&&a.studio.reference.isEmpty()&&!owner.queueing&&
    !a.mobile.readonly&&!a.sending&&!a.ws.locked&&a.resumed&&
    (thread.startsWith("new:")||a.liveKnown&&!a.turn.isEmpty()&&("idle".equals(a.activity)||"running".equals(a.activity)||"input".equals(a.activity)&&owner.answering()&&a.questions.customAllowed()&&!a.questions.posting));
 }
 void background(){sendOnRelease=false;if(!uploading)cancel();}
 void select(boolean send){
  if(view.holding||phase!=Phase.IDLE)return;
  direct=send;a.ws.put("dictationAction",send?"send":"draft");view.update();
 }
 final Link link;
 final VoicePanel view;
 final ByteArrayOutputStream pcm=new ByteArrayOutputStream();
 volatile boolean stop,cancelled;
 boolean uploading,drop;
 int size,peak;
 String error="";
 Phase phase=Phase.IDLE;
 final boolean keyboard;
 static void hold(Main a){
  if(a.sending||a.composer==null||a.dictation!=null||a.composer.queueing)return;
  if(a.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
   a.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},HOLD_REQUEST);return;
  }
  a.dictation=new Dictation(a,true);a.dictation.capture();
 }
 Dictation(Main a,boolean keyboard){
  this.keyboard=keyboard;answerContext=a.questions==null?"":a.questions.context();
  this.a=a;thread=a.thread;owner=a.composer;direct=keyboard?owner.voiceDirect():"send".equals(a.ws.get("dictationAction"));link=a.link;original=a.editor.getText().toString();
  int i=Math.max(0,a.editor.getSelectionStart()),j=Math.max(0,a.editor.getSelectionEnd());
  start=Math.min(i,j);end=Math.max(i,j);view=keyboard?null:new VoicePanel(this);
 }
 static void begin(Main a){
  if(a.sending||a.composer==null||a.dictation!=null)return;
  if(a.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
   a.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},REQUEST);return;
  }
  a.dictation=new Dictation(a,false);a.dictation.open();
 }

 void open(){
  a.hide();view.show();
 }
 void phase(Phase p){phase=p;uploading=p==Phase.UPLOADING;
  if(!keyboard)view.update();
  else if(p==Phase.IDLE){cancel();if(!error.isEmpty())a.toast(error);}
  else owner.voiceStatus();}
 void cancel(){
  if(cancelled)return;
  cancelled=true;stop=true;
  if(a.dictation==this)a.dictation=null;
  if(keyboard){owner.voiceStatus();return;}
  if(view.panel.isShowing())view.panel.dismiss();
 }
 void capture(){
  if(cancelled||phase!=Phase.IDLE)return;
  capturedTurn=a.turn;capturedActivity=a.activity;sendOnRelease=direct&&eligible();
  pcm.reset();size=peak=0;stop=drop=false;error="";phase(Phase.STARTING);
  new Thread(this::record,"LanRecorder").start();
 }
 void finish(boolean discard){
  if(cancelled||uploading)return;
  drop=discard;
  if(phase==Phase.IDLE){complete();return;}
  stop=true;phase(Phase.STOPPING);
 }
 void complete(){
  if(drop){error="";phase(Phase.IDLE);}
  else if(size<RATE/2||peak<60){error=size<RATE/2?"请按住说话，时间稍长一点":"没有听清，请再次按住说话";phase(Phase.IDLE);}
  else upload();
 }
 void record(){
  AudioRecord r=null;boolean failed=false;
  try{
   int min=AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
   if(min<=0)throw new IllegalStateException();
   r=new AudioRecord(MediaRecorder.AudioSource.MIC,RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min*2,16000));
   if(cancelled)return;
   r.startRecording();
   if(r.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
   a.h.post(()->{if(!cancelled&&!stop)phase(Phase.LIVE);});
   byte[] b=new byte[BLOCK];
   while(!stop&&pcm.size()<LIMIT){
    int n=r.read(b,0,Math.min(b.length,LIMIT-pcm.size()));
    if(n<=0)throw new IllegalStateException();
    if(stop&&pcm.size()==0)break;
    pcm.write(b,0,n);
    int max=0;
    for(int i=1;i<n;i+=2)max=Math.max(max,Math.abs((b[i]<<8)|(b[i-1]&255)));
    int level=max,bytes=pcm.size();
    a.h.post(()->sample(bytes,level));
   }
  }catch(Exception e){failed=true;}
  finally{if(r!=null)r.release();}
  boolean problem=failed;
  a.h.post(()->finished(problem));
 }
 void sample(int bytes,int level){
  if(cancelled)return;
  size=bytes;peak=Math.max(peak,level);
  if(keyboard){owner.recorder.sample(this,level);return;}
  if(view.holding&&!view.discard&&bytes%(RATE*2)==0)view.note.setText("上滑取消  ·  "+bytes/(RATE*2)+" / 60 秒");
 }
 void finished(boolean failed){
  if(cancelled)return;
  if(failed){if(!keyboard)view.holding=false;error="麦克风不可用，请检查权限";phase(Phase.IDLE);return;}
  if(keyboard&&!stop){cancel();a.toast("听写超过 60 秒，已取消");return;}
  if(!keyboard&&view.holding){
   phase=Phase.IDLE;view.label.setText("已录满 60 秒，"+view.releaseLabel());
  }else complete();
 }
 void upload(){
  error="";phase(Phase.UPLOADING);
  new Thread(()->{
   try{
    String data=Base64.encodeToString(pcm.toByteArray(),Base64.NO_WRAP);
    JSONObject reply=link.post("/dictate",new JSONObject().put("pcm",data));
    String text=reply.opt("text") instanceof String?reply.getString("text"):"";
    a.h.post(()->{
     if(cancelled)return;
     if(text.trim().isEmpty()){failedUpload("未听清，请重新按住说话");return;}
     if(owner!=a.composer||!answerContext.equals(a.questions==null?"":a.questions.context())||a.link!=link||!original.equals(a.editor.getText().toString())){
      cancel();a.toast("草稿已变化，未覆盖原文");return;
     }
     boolean send=sendOnRelease&&(keyboard?a.hasWindowFocus()&&a.editor.hasFocus():view.panel.isShowing())&&eligible()&&capturedTurn.equals(a.turn)&&capturedActivity.equals(a.activity);
     cancel();
     owner.insertingDictation=true;
     try{a.editor.getText().replace(start,end,text);a.editor.setSelection(start+text.length());}
     finally{owner.insertingDictation=false;}
     a.save();
     if(send&&text.contentEquals(a.editor.getText()))a.studio.send();
     else if(sendOnRelease&&a.resumed)a.toast("会话状态已变化，听写已填入草稿");
    });
   }catch(Exception e){a.h.post(()->failedUpload("识别失败，请重新按住说话"));}
  },"LanDictation").start();
 }
 void failedUpload(String msg){
  if(cancelled)return;
  error=msg;phase(Phase.IDLE);
 }
}
