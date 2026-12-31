package lan.codex.mobile;
import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import android.text.*;
import android.util.Base64;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.io.*;
import org.json.*;

final class Composer {
 final Main a;
 final SkillPicker picker;
 String id;
 ImageView plus,mic,directory;
 VoiceControl voice;
 SpaceRecorder recorder;
 boolean voiceDirect(){return "send".equals(a.ws.get("keyboardVoice"));}
 void voiceStatus(){if(voice!=null)voice.update();}
 // Keep live previews and quotes while switching chats. DraftFiles owns durable copies.
 static final class Extras {
  final ArrayList<Part> files;
  final String quote;
  Extras(Composer c){files=new ArrayList<>(c.files);quote=c.a.studio.reference;}
  void discard(){for(Part p:files)p.discard();}
 }
 void stash(){
  if(!files.isEmpty()||!a.studio.reference.isEmpty())a.extras.put(id,new Extras(this));
 }
 void restoreExtras(){
  Extras saved=a.extras.remove(id);
  if(saved==null){if(files.isEmpty())DraftFiles.restore(this);return;}
  files.addAll(saved.files);a.studio.quote(saved.quote);render();
 }
 final ArrayList<Part> files=new ArrayList<>();
 final LinearLayout row,surface;
 final ChatHeight motion;
 String asked="",prediction="";
 static final int PHOTO=41,FILE=42;
 static class Part {
  String sendId=java.util.UUID.randomUUID().toString();
  byte[] bytes;Uri uri;String name;boolean image;
  File cameraFile;
  void discard(){if(cameraFile!=null){cameraFile.delete();cameraFile=null;}}
  Part(Uri u,String n,boolean i){uri=u;name=n;image=i;}
 }
 Composer(Main a,LinearLayout surface,LinearLayout dock){
  this.a=a;this.surface=surface;id=a.thread;
  motion=new ChatHeight(a,surface);
  HorizontalScrollView strip=new HorizontalScrollView(a);
  row=a.box(false);strip.addView(row);
  if(a.tablet.tablet)surface.addView(strip,-1,-2);else a.root.addView(strip);
  plus=a.ui.action("plus","添加附件",23,a.INK,this::choose);
  dock.addView(plus,0,new LinearLayout.LayoutParams(a.dp(42),a.dp(42)));
  mic=a.ui.action("mic","听写",22,a.INK,()->{
   if(a.dictation!=null&&a.dictation.keyboard)a.dictation.cancel();else Dictation.begin(a);
  });
  if(a.tablet.tablet){
   recorder=new SpaceRecorder(a);a.add(surface,recorder,-1,56);
   voice=new VoiceControl(this);a.add(dock,voice,-2,44);}
  else a.add(dock,mic,44,44);
  picker=new SkillPicker(this);
  a.editor.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
   if(a.composer==this&&r-l!=or-ol)v.post(()->{if(a.composer==this)hint();});
  });
  a.editor.addTextChangedListener(new TextWatcher(){
   public void beforeTextChanged(CharSequence s,int start,int count,int after){}
   public void onTextChanged(CharSequence s,int start,int before,int count){}
   public void afterTextChanged(Editable s){
    if(a.composer==Composer.this){picker.decorate();picker.changed();a.tablet.enter.invalidate();state();resize();if(answering())a.questions.changed();if(a.handoff.applying)return;a.handoff.changed();}
    if(insertingDictation||insertingPrediction||answering())return;
    if("/".contentEquals(s)&&a.composer==Composer.this){s.clear();a.editor.post(()->{if(a.composer==Composer.this)a.mobile.commands();});return;}
    if(a.composer==Composer.this&&!a.tablet.spaceHold.observing)acceptPrediction();
   }
  });
 }
 boolean visiblePrediction(){
  if(a.composer!=this||a.editor.length()!=0||prediction.isEmpty()||!files.isEmpty()
     ||a.sending||queueing||a.mobile.readonly||a.dictation!=null||answering()
     ||!a.editor.isEnabled()||!"idle".equals(a.activity)||!asked.equals(a.turn))return false;
  String hint=!a.tablet.tablet&&!a.editor.hasFocus()?prediction:prediction+"  "+predictionKeys();
  return TextUtils.equals(hint,a.editor.getHint());
 }
 void fillVisiblePrediction(){
  if(visiblePrediction())fillPrediction(a.editor.getText());
 }
 boolean phonePrediction(){
  return !a.tablet.tablet&&visiblePrediction()&&id.equals(a.thread)&&!asked.isEmpty()
    &&"completed".equals(a.phase)&&a.liveKnown&&!a.prefs.contains("check:"+id);
 }
 boolean sendPrediction(){
  if(!phonePrediction()||!a.resumed||a.ws.locked||!a.hasWindowFocus()||!a.editor.isShown()
     ||a.handoff.composing())return false;
  fillPrediction(a.editor.getText());
  a.submit();
  return true;
 }
 boolean insertingPrediction;
 void acceptPrediction(){
  if(a.tablet.active&&a.tablet.connected)return;
  Editable s=a.editor.getText();
  if(" ".contentEquals(s)&&!prediction.isEmpty()&&files.isEmpty()){
   fillPrediction(s);
  }
 }
 void fillPrediction(Editable s){
  String text=prediction;prediction="";
  insertingPrediction=true;
  try{s.replace(0,s.length(),text);Selection.setSelection(s,s.length());}finally{insertingPrediction=false;}
  hint();
 }
 String predictionKeys(){
  if(!a.tablet.tablet)return "空格编辑 · 回车发送";
  return a.tablet.connected&&a.tablet.active?"Tab 编辑 · 回车发送":"空格";
 }
 // One full-width editor above a fixed bottom toolbar. Keep its IME connection intact.
 void layoutDock(){
  LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)surface.getLayoutParams();
  voiceStatus();hint();
  int margin=12;
  if(a.tablet.tablet&&a.mobile.panel==null){
   int width=a.mobile.width()-(a.sidebar==null?0:a.mobile.leftWidth());
   // Pad 7 Pro floating language switch reaches 71 dp in from the screen edge.
   // Keep the entire card clear even when touch mode was selected manually.
   if(a.tablet.connected)margin=Math.min(84,Math.max(12,(width-360)/2));
   if(a.tablet.landscape())margin=Math.max(margin,(width-760)/2);
  }
  int px=a.dp(margin);
  for(View item:new View[]{a.mobile.activityBox,a.mobile.continuity==null?null:a.mobile.continuity.bar,
    a.studio.quote,a.studio.progress,a.studio.receipt,
    a.questions==null?null:a.questions.banner,a.approvals==null?null:a.approvals.banner}){
   if(item==null)continue;
   LinearLayout.LayoutParams bar=(LinearLayout.LayoutParams)item.getLayoutParams();
   if(bar.leftMargin!=px||bar.rightMargin!=px){
    bar.leftMargin=bar.rightMargin=px;
    item.setLayoutParams(bar);
   }
  }
  if(lp.leftMargin!=px||lp.rightMargin!=px){
   lp.leftMargin=lp.rightMargin=px;surface.setLayoutParams(lp);
  }
 }
 boolean queueing,insertingDictation,marked;
 String action="";
 boolean answering(){return a.questions!=null&&a.questions.form!=null;}
 void state(){
  if(a.send==null||a.composer!=this)return;
  if(a.sidebar!=null&&marked!=DraftFiles.marked(a,id)){marked=!marked;a.sidebar.update();}
  boolean answering=answering();
  boolean reviewing=a.approvals!=null&&a.approvals.banner.getVisibility()==View.VISIBLE;
  boolean blocked=a.mobile.viewOnly||a.restricted&&a.thread.startsWith("new:")&&(!ProjectAccess.canCreate(a)||a.mobile.readonly);
  if(blocked&&a.editor.hasFocus()){a.hide();a.editor.clearFocus();}
  surface.setVisibility(blocked||reviewing||answering&&(!a.questions.customAllowed()||a.questions.listening!=null)?View.GONE:View.VISIBLE);
  if(directory!=null)directory.setVisibility(answering?View.GONE:View.VISIBLE);
  plus.setVisibility(answering||a.restricted?View.GONE:View.VISIBLE);
  row.setVisibility(answering?View.GONE:View.VISIBLE);
  if(voice!=null)voice.refreshMode();
  boolean running="running".equals(a.activity);
  boolean pending="input".equals(a.activity)||"approval".equals(a.activity);
  boolean stop=!a.restricted&&running&&a.editor.length()==0&&files.isEmpty();
  boolean predicted=phonePrediction();
  boolean enabled=!queueing&&!a.mobile.readonly&&!a.sending&&(stop||pending||predicted||!a.editor.getText().toString().trim().isEmpty()||!files.isEmpty());
  if(answering)enabled=!a.questions.offline&&!a.questions.posting&&!a.mobile.readonly&&!a.editor.getText().toString().trim().isEmpty();
  boolean empty=a.editor.length()==0&&files.isEmpty();
  (voice==null?mic:voice).setVisibility(a.sending?View.GONE:View.VISIBLE);
  a.send.setVisibility(!a.tablet.tablet&&empty&&!predicted&&!pending&&!running&&!a.sending?View.GONE:View.VISIBLE);
  boolean follow=running&&!stop&&!a.sending&&!queueing;
  Workspace.FollowUp modePref=follow?a.ws.followUp():Workspace.FollowUp.APPEND;
  String next=a.sending||queueing?"more":stop?"stop":pending?"right":modePref.icon;
  if(answering)next=a.questions.last()?"send":"right";
  String mode=next+(answering?"-answer":"")+(running?"-running":"")+(predicted?"-prediction":"");
  if(!action.equals(mode)||enabled!=a.send.isEnabled()){
   boolean changed=!action.equals(mode);
   action=mode;a.send.setEnabled(enabled);
   a.send.setImageDrawable(a.ui.icon(next,a.WHITE,22));
   if(changed&&a.send.isAttachedToWindow()&&android.animation.ValueAnimator.areAnimatorsEnabled()){
    a.send.setScaleX(.9f);a.send.setScaleY(.9f);a.send.animate().scaleX(1).scaleY(1).setInterpolator(Ui.EASE).setDuration(150);
   }
   String desc=a.sending||queueing?"正在发送":stop?"停止当前轮次":pending?"查看待处理请求":running?modePref.label:"发送消息";
   if(predicted)desc="发送预测内容";
   if(answering)desc=a.questions.last()?"发送自定义回答":"使用自定义回答并继续";
   a.send.setContentDescription(desc);
   a.send.setTooltipText(follow?null:desc);
   a.send.setOnLongClickListener(follow?v->{a.ui.from(v,a.studio::chooseFollowUp);return true;}:null);
   a.send.setLongClickable(follow);
   float opacity=enabled?1f:.28f;
   if(a.send.isAttachedToWindow())a.send.animate().alpha(opacity).setDuration(125);else a.send.setAlpha(opacity);
  }
 }
 void refresh(boolean idle){
  state();
  if(!idle||!asked.equals(a.turn)){
   String message="running".equals(a.activity)?a.ws.followUp().hint:"问问 Codex";
   if(!prediction.isEmpty()||!message.contentEquals(a.editor.getHint())){prediction="";hint();}
  }
  if(!idle||a.turn.isEmpty()||asked.equals(a.turn)||a.sending)return;
  String turn=asked=a.turn;Link l=a.link;
  a.io.execute(()->{
   try{
    String t=l.post("/predict",new JSONObject().put("id",id).put("turn",turn)).optString("text","").trim();
    a.h.post(()->{if(a.composer==Composer.this&&a.turn.equals(turn)&&"idle".equals(a.activity)&&!a.sending&&!t.isEmpty()){
     prediction=t;hint();
    }});
   }catch(Exception ignored){}
  });
 }
 android.animation.ValueAnimator growing;
 int targetHeight;
 void resize(){
  EditText e=a.editor;
  if(e==null||e.getWidth()<1||a.composer!=this)return;
  boolean predicted=e.length()==0&&(e.hasFocus()||!a.tablet.tablet)&&!prediction.isEmpty()&&files.isEmpty();
  CharSequence text=e.length()>0?e.getText():predicted?e.getHint():"";
  int width=e.getWidth()-e.getPaddingLeft()-e.getPaddingRight();
  if(width<1||text==null)return;
  int max=Math.max(2,Math.min(10,(a.frame.getHeight()/3-a.dp(18))/Math.max(1,e.getLineHeight())));
  if(e.getMaxLines()!=max)e.setMaxLines(max);
  StaticLayout layout=StaticLayout.Builder.obtain(text,0,text.length(),e.getPaint(),width)
    .setIncludePad(e.getIncludeFontPadding()).setMaxLines(max)
    .setLineSpacing(e.getLineSpacingExtra(),e.getLineSpacingMultiplier()).setBreakStrategy(e.getBreakStrategy()).build();
  int h=Math.max(a.dp(44),layout.getHeight()+e.getPaddingTop()+e.getPaddingBottom()+a.dp(predicted?12:2));
  if(h==targetHeight)return;
  targetHeight=h;
  if(growing!=null)growing.cancel();
  growing=android.animation.ValueAnimator.ofInt(e.getHeight(),h);growing.setDuration(160);
  growing.addUpdateListener(v->{
   if(a.composer!=this)return;
   ViewGroup.LayoutParams lp=e.getLayoutParams();lp.height=(int)v.getAnimatedValue();e.setLayoutParams(lp);
   if(e.length()==0)e.scrollTo(0,0);
  });
  growing.start();
 }
 void hint(){
  a.editor.post(()->{if(a.composer==this){resize();state();}});
  if(answering()){a.editor.setHint(a.questions.last()?"输入或听写回答":"输入或听写，继续下一题");return;}
  String shortText=prediction.trim();
  if(shortText.isEmpty()||!files.isEmpty()){
   String prompt="running".equals(a.activity)?a.ws.followUp().hint:"问问 Codex";
   a.editor.setHint(prompt);return;
  }
  if(!a.editor.hasFocus()){
   if(!a.tablet.tablet){a.editor.setHint(shortText);return;}
   int width=a.editor.getWidth()-a.editor.getPaddingLeft()-a.editor.getPaddingRight();
   if(width<=0){a.editor.setHint("问问 Codex");return;}
   a.editor.setHint(TextUtils.ellipsize(shortText.replace('\n',' '),a.editor.getPaint(),width,TextUtils.TruncateAt.END));return;
  }
  String keys=predictionKeys();
  SpannableString hint=new SpannableString(shortText+"  "+keys);
  boolean pairedKeys=!a.tablet.tablet||a.tablet.connected&&a.tablet.active;
  hint.setSpan(pairedKeys?new PredictionKeys(a):new android.text.style.ReplacementSpan(){
   public int getSize(android.graphics.Paint p,CharSequence t,int i,int j,android.graphics.Paint.FontMetricsInt fm){return (int)(p.measureText(keys)*.77f)+a.dp(12);}
   public void draw(android.graphics.Canvas c,CharSequence t,int i,int j,float x,int top,int y,int bottom,android.graphics.Paint p){
    android.graphics.Paint ink=new android.graphics.Paint(p);ink.setTextSize(p.getTextSize()*.77f);
    ink.setColor(a.LIGHT);c.drawRoundRect(x,y+ink.ascent()-a.dp(2),x+getSize(p,t,i,j,null),y+ink.descent()+a.dp(2),a.dp(5),a.dp(5),ink);
    ink.setColor(a.GREY);c.drawText(keys,x+a.dp(6),y,ink);
   }
  },hint.length()-keys.length(),hint.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
  a.editor.setHint(hint);
  a.editor.requestLayout();
 }
 void choose(){
  if(a.restricted||a.mobile.viewOnly){a.toast("协作设备仅支持文字消息");return;}
  if(a.sending)return;
  if(files.size()>=10){a.toast("最多选择 10 项");return;}
  AttachMenu.show(a,plus,index->{int i=new int[]{2,0,1}[index];if(i==2){a.media.camera();return;}
   Intent it;
   if(i==0){
    it=new Intent("android.provider.action.PICK_IMAGES").setType("image/*");
    if(files.size()<9)it.putExtra("android.provider.extra.PICK_IMAGES_MAX",10-files.size());
    try{a.startActivityForResult(it,PHOTO);return;}catch(ActivityNotFoundException ignored){}
    it=new Intent(Intent.ACTION_PICK,android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
   }else it=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
   try{a.startActivityForResult(it,i==0?PHOTO:FILE);}catch(Exception e){a.toast(i==0?"系统相册不可用":"系统文件选择器不可用");}
  });
 }
 void result(int code,Intent data){
  if(a.restricted||a.mobile.viewOnly){a.toast("协作设备不支持附件");return;}
  ClipData clip=data.getClipData();
  for(int n=0;n<(clip==null?1:clip.getItemCount());n++){
   Uri u=clip==null?data.getData():clip.getItemAt(n).getUri();
   if(u==null||!"content".equals(u.getScheme()))continue;
   if(files.size()>=10){a.toast("仅添加前 10 项");break;}
   String name=code==PHOTO?"image.jpg":"file";
   try(Cursor c=a.getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
    if(c!=null&&c.moveToFirst()&&!c.isNull(0))name=c.getString(0);
   }catch(Exception ignored){}
   files.add(new Part(u,name,code==PHOTO));
  }
  render();
 }
 void render(){
  DraftFiles.save(this);row.removeAllViews();hint();state();
  for(Part p:files){
   a.space(row,9);
   ImageView remove=a.ui.action("clear",p.image?"移除图片":"移除 "+p.name,17,p.image?0xffffffff:a.GREY,()->{if(!a.sending){files.remove(p);p.discard();render();}});
   if(p.image){
    FrameLayout tile=new FrameLayout(a);
    a.media.thumbnail(tile,p);
    remove.setBackground(a.ui.touch(0xb3222326,15));
    FrameLayout.LayoutParams corner=new FrameLayout.LayoutParams(a.dp(28),a.dp(28),Gravity.TOP|Gravity.END);
    tile.addView(remove,corner);
    tile.post(()->{android.graphics.Rect hit=new android.graphics.Rect();remove.getHitRect(hit);hit.inset(-a.dp(8),-a.dp(8));tile.setTouchDelegate(new TouchDelegate(hit,remove));});
    a.add(row,tile,82,82);
   }else{
    LinearLayout card=a.box(false);card.setBackground(a.bg(a.LIGHT,17));a.pad(card,5,4);
    a.add(card,a.ui.glyph("file",a.GREY,21),34,40);
    TextView name=a.txt(p.name,14,a.INK,false);name.setMaxWidth(a.dp(150));a.one(name);name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
    a.pad(name,6,0);a.add(card,name,-2,-2);
    a.add(card,remove,42,42);a.add(row,card,-2,-2);
   }
  }
  if(!files.isEmpty()){a.space(row,9);a.pad(row,3,5);}else a.pad(row,0,0);
 }
 JSONArray encode(ArrayList<Part> parts)throws Exception{
  JSONArray arr=new JSONArray();int total=0;
  for(Part p:parts){
   try(InputStream in=p.bytes==null?a.getContentResolver().openInputStream(p.uri):new ByteArrayInputStream(p.bytes);ByteArrayOutputStream buf=new ByteArrayOutputStream()){
    byte[] b=new byte[32768];int n;
    while((n=in.read(b))!=-1){if((total+=n)>8388608)throw new IOException("size");buf.write(b,0,n);}
    if(buf.size()==0)throw new IOException("empty");
    arr.put(new JSONObject().put("image",p.image).put("name",p.name).put("data",Base64.encodeToString(buf.toByteArray(),Base64.NO_WRAP)));
   }
  }
  return arr;
 }
 boolean remind(Runnable resume){
  String draft=a.editor.getText().toString(),thread=id,turn=a.turn,body=a.studio.text(draft);
  if(!ProjectGuard.warn(thread,a.conversationProject,a.prefs.getBoolean("quiet:"+id,false),
      a.prefs.getLong("warned:"+id,0),System.currentTimeMillis(),draft))return false;
  ArrayList<Part> parts=new ArrayList<>(files);
  CheckBox quiet=a.ui.checkBox();quiet.setText("本会话不再提醒");quiet.setTextColor(a.INK);
  boolean fresh=id.startsWith("new:");
  ProjectGuard.Confirmation confirmation=new ProjectGuard.Confirmation();
  new Prompt(a).setTitle("当前会话未关联项目")
   .setMessage("执行开发任务可能需要多次审批。").setView(quiet)
   .setPositiveButton(fresh?"选择项目":"返回编辑",(d,i)->{
    if(a.composer==this&&thread.equals(id)&&fresh)pick(a);
   }).setNegativeButton("继续发送",(d,i)->{
    if(!confirmation.take())return;
    if(a.composer!=this||!thread.equals(id)||!turn.equals(a.turn)||!a.resumed||a.ws.locked||
       !draft.contentEquals(a.editor.getText())||!parts.equals(files)||!body.equals(a.studio.text(draft))||
       !ProjectGuard.ordinary(thread,a.conversationProject)||answering()||a.sending||queueing){
     a.toast("会话或内容已变化，请重新核对");return;
    }
    a.prefs.edit().putBoolean("quiet:"+id,quiet.isChecked()).putLong("warned:"+id,System.currentTimeMillis()).apply();
    resume.run();
   }).show();
  return true;
 }
 static void fromConversation(Main a){
  String key=a.conversationProject;
  ProjectPicker.open(a,ProjectGuard.inherit(key,a.mobile.viewOnly),null);
 }
 static void projects(Main a){pick(a);}
 static void pick(Main a){ProjectPicker.open(a,"",null);}
 static void destination(Main a,String project,String name){ProjectPicker.open(a,project,null);}
 static void select(Main a,String project,String name){
  if(a.sending)return;
  if(a.prefs.contains("check:new:"+project)){a.toast("请先核对发送结果");a.delivery.scan();return;}
  String key="new:"+project;
  if(!a.thread.startsWith("new:")){
   a.save();a.projectName=name;
   a.chat(Workspace.obj("id",key,"title","新会话","projectKey",project.isEmpty()?"none":project));return;
  }
  if(a.prefs.contains("check:"+a.thread)){a.toast("请先核对发送结果");return;}
  if(key.equals(a.thread)){
   a.projectName=name;a.conversationProject=project.isEmpty()?"none":project;
   a.mobile.readonly=false;a.composer.state();a.showProject();a.tablet.remember();
   a.body.removeAllViews();new Welcome(a).chat();return;
  }
  if((a.extras.containsKey(key)||DraftFiles.has(a,key))&&(!a.composer.files.isEmpty()||!a.studio.reference.isEmpty()||a.editor.length()>0)){
   a.toast("目标已有草稿，请先处理当前输入");return;
  }
  String saved=a.ws.get("draft"+key);
  if(!saved.isEmpty()&&(a.editor.length()>0||!a.composer.files.isEmpty()||!a.studio.reference.isEmpty())){a.toast("目标已有草稿，请先清空当前输入再切换");return;}
  if(a.restricted){
   boolean allowed=false;
   for(int j=0;a.projectRows!=null&&j<a.projectRows.length();j++){
    JSONObject p=a.projectRows.optJSONObject(j);
    if(project.equals(a.key(p))&&!p.optBoolean("viewOnly"))allowed=true;
   }
   if(!allowed){a.toast("请先选择可协作项目");return;}
   a.mobile.readonly=false;a.composer.state();
  }
  android.content.SharedPreferences.Editor move=a.prefs.edit().remove("draft"+a.thread);
  if(a.thread.equals("new:"))move.remove("quiet:new:").remove("warned:new:");
  if(saved.isEmpty()&&!a.extras.containsKey(key))for(String field:new String[]{"model","effort","fast"}){
   if(a.prefs.contains(field+a.thread))move.putString(field+key,a.ws.get(field+a.thread)).remove(field+a.thread);
  }
  move.putString("draft"+key,saved.isEmpty()?a.editor.getText().toString():saved).apply();
  a.conversationProject=project.isEmpty()?"none":project;
  DraftFiles.move(a,key);a.composer.id=a.thread=key;a.composer.picker.changed();a.projectName=name;a.status.setText("");a.showProject();a.tablet.remember();a.composer.state();
  if(!saved.isEmpty()){a.editor.setText(saved);a.editor.setSelection(saved.length());}
  a.composer.restoreExtras();a.studio.updateModel(a.ws.row(key));a.save();a.body.removeAllViews();new Welcome(a).chat();
 }
}
