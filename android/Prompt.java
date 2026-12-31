package lan.codex.mobile;
import android.content.DialogInterface;
import android.view.*;
import android.widget.*;
import static lan.codex.mobile.Main.*;

final class Prompt {
 final Main a;
 android.app.Dialog parent;
 Prompt over(android.app.Dialog owner){parent=owner;return this;}
 String title="确认操作";
 CharSequence message="";
 View content;
 final String[] names=new String[3];
 final DialogInterface.OnClickListener[] actions=new DialogInterface.OnClickListener[3];
 Prompt(Main a){this.a=a;}
 Prompt setTitle(String text){title=text;return this;}
 Prompt setMessage(CharSequence text){message=text;return this;}
 Prompt setView(View v){content=v;return this;}
 Prompt setPositiveButton(String label,DialogInterface.OnClickListener cb){names[0]=label;actions[0]=cb;return this;}
 Prompt setNegativeButton(String label,DialogInterface.OnClickListener cb){names[1]=label;actions[1]=cb;return this;}
 Prompt setNeutralButton(String label,DialogInterface.OnClickListener cb){names[2]=label;actions[2]=cb;return this;}
 static String glyph(String name,int index){
  switch(name){
   case "停止当前轮次":return "stop";
   case "解除配对":return "lock";
   case "取消":case "取消下载":case "关闭":return "clear";
   case "返回":case "返回对比":return "back";
   case "复制脱敏报告":case "全部复制":return "copy";
   case "搜索":return "search";
   case "保存":case "下载 APK":return "save";
   case "重试":case "刷新":case "重新连接":return "refresh";
   case "连接诊断":case "采用电脑版":return "monitor";
   case "后台通知":case "开启提醒":case "关闭提醒":case "通知设置":
   case "恢复全部提醒":case "本机仅提醒审批和问答":return "bell";
   case "系统设置":return "tools";
   case "暂停并稍后续传":return "pause";
   case "稍后处理":case "稍后再查":return "clock";
   case "核对回执":case "查看记录":return "file";
   case "打开":case "定位会话":return "right";
   case "保留本机版":return "edit";
   case "取消本机优先":case "设为优先设备":return "pin";
   default:return index==1?"back":"check";
  }
 }
 Panel show(){return show(a.ui.origin!=null);}
 Panel show(boolean dismissOnOutside){
  if(a.isFinishing()||a.isDestroyed()||a.ws.locked)return null;
  MenuWindow host=a.studio.sheet instanceof MenuWindow?(MenuWindow)a.studio.sheet:null;
  boolean nested=host!=null&&host.isShowing()&&!host.closing();
  if(!nested&&parent==null)a.studio.close();
  Panel panel=new Panel(a,title);
  if(nested){
   if(host.child!=null)host.child.dismiss();
   host.child=panel;
  }else if(parent instanceof SettingsPanel)((SettingsPanel)parent).child=panel;
  else a.studio.sheet=panel;
  boolean compact=content==null&&message.length()<180;
  panel.box.setBackground(a.bg(a.ui.panel,23));
  LinearLayout b=a.box(true);
  if(message.length()>0){
   TextView t=a.txt(message.toString(),16,GREY,false);t.setLineSpacing(a.dp(4),1.04f);a.pad(t,11,4);
   b.addView(t);
  }
  if(content!=null){
   if(content instanceof EditText){content.setBackground(a.bg(LIGHT,16));a.pad(content,15,14);}
   b.addView(content);
  }
  if(message.length()>0||content!=null){
   a.gap(b,10);
   View divider=new View(a);divider.setBackgroundColor(a.ui.line);
   LinearLayout.LayoutParams rule=a.ui.inset(-2,11,0);rule.height=Math.max(1,a.dp(1)/2);b.addView(divider,rule);
   a.gap(b,4);
  }
  for(int index:new int[]{0,2,1}){
   if(names[index]==null)continue;
   String name=names[index],icon=glyph(name,index);
   boolean clear=index==0&&"确定".equals(name)&&message.toString().startsWith("清除");
   boolean danger=clear||"停止当前轮次".equals(name)||"解除配对".equals(name);
   TextView button=a.ui.menuRow(name,clear?"trash":icon,danger?a.ui.danger:INK,()->{
    if(!panel.isShowing())return;
    if(index==1&&"取消".equals(name)&&actions[index]==null&&dismissOnOutside){panel.cancel();return;}
    panel.dismiss();if(actions[index]!=null)actions[index].onClick(panel,-1-index);
   });
   a.add(b,button,-1,-2);
  }
  panel.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
  boolean actionsOnly=title.isEmpty()&&content==null&&message.length()==0;
  if(actionsOnly)a.pad(panel.box,8,7);
  panel.showBody(b,dismissOnOutside,actionsOnly?212:compact?380:520,nested?0f:.16f);return panel;
 }
}
