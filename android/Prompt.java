package lan.codex.mobile;
import android.content.DialogInterface;
import android.view.*;
import android.widget.*;
import static lan.codex.mobile.Main.*;

final class Prompt {
 final Main a;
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
 Panel show(){
  if(a.isFinishing()||a.isDestroyed()||a.ws.locked)return null;
  a.studio.close();Panel panel=new Panel(a,title);a.studio.sheet=panel;
  LinearLayout b=a.box(true);a.pad(b,10,9);
  if(message.length()>0){
   TextView t=a.txt(message.toString(),16,GREY,false);t.setLineSpacing(a.dp(5),1.08f);
   b.addView(t);
  }
  if(content!=null){
   if(content instanceof EditText){content.setBackground(a.bg(LIGHT,16));a.pad(content,15,14);}
   b.addView(content);
  }
  a.gap(b,18);
  for(int index:new int[]{0,2,1}){
   if(names[index]==null)continue;
   boolean danger=names[index].matches(".*(解除配对|清除|删除).*")||index==0&&message.toString().matches(".*(删除|清除|停止当前).*");
   TextView button=a.button(names[index],index==0?danger?a.ui.danger:INK:index==2?LIGHT:0,index==0?WHITE:danger?a.ui.danger:INK,()->{
    panel.dismiss();if(actions[index]!=null)actions[index].onClick(panel,-1-index);
   });
   button.setMinHeight(a.dp(48));button.setMaxLines(2);button.setGravity(Gravity.CENTER);
   a.pad(button,12,10);a.add(b,button,-1,-2);a.gap(b,6);
  }
  panel.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
  panel.showBody(b,false);return panel;
 }
}
