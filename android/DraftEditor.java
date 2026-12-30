package lan.codex.mobile;

import android.view.*;
import android.widget.*;
import static lan.codex.mobile.Main.*;

final class DraftEditor {
 static void show(Main a){
  if(a.editor==null||a.ws.locked||a.sending||a.composer.answering())return;
  a.studio.close();
  EditText original=a.editor;
  String id=a.thread,start=original.getText().toString();
  Panel panel=new Panel(a,"编辑草稿");a.studio.sheet=panel;
  EditText e=a.input("继续写消息");
  e.setSingleLine(false);e.setInputType(original.getInputType());
  e.setGravity(Gravity.TOP|Gravity.START);a.pad(e,12,12);
  e.setLineSpacing(a.dp(3),1.08f);e.setText(start);e.setSelection(Math.max(0,original.getSelectionStart()));
  LinearLayout bar=a.box(false);a.add(panel.box,bar,-1,48);
  for(int action:new int[]{android.R.id.undo,android.R.id.redo}){
   a.fill(bar,a.button(action==android.R.id.undo?"撤销":"重做",0,INK,()->{
    if(!e.onTextContextMenuItem(action))a.toast("暂无可用操作");
   }));
  }
  a.fill(bar,a.button("历史",0,INK,()->{
   org.json.JSONArray history=a.ws.array("versions:"+id);
   if(history.length()==0){a.toast("暂无历史草稿");return;}
   String[] names=new String[history.length()];
   for(int i=0;i<names.length;i++){
    String text=history.optString(i);names[i]=text.substring(0,Math.min(text.length(),64));
   }
   android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(a).setTitle("恢复草稿")
    .setItems(names,(d,i)->{e.getText().replace(0,e.length(),history.optString(i));e.setSelection(e.length());}).create();
   if(!a.ws.get("lock").isEmpty())dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
   dialog.show();
  }));
  a.fill(bar,a.button("完成",INK,WHITE,panel::dismiss));
  for(int i=0;i<bar.getChildCount();i++)bar.getChildAt(i).setMinimumHeight(a.dp(44));
  a.fill(panel.box,e);
  panel.setOnDismissListener(d->{
   String text=e.getText().toString();
   if(text.equals(start))return;
   if(!id.equals(a.thread)||a.editor!=original||a.composer.answering()||!start.contentEquals(original.getText())||a.sending){
    if(id.equals(a.thread)){a.handoff.archive(id,text);a.toast("输入内容已变化，编辑内容已存入草稿历史");}
    return;
   }
   a.handoff.archive(id,start);
   a.composer.insertingDictation=true;
   try{original.getText().replace(0,original.length(),text);original.setSelection(Math.min(text.length(),Math.max(0,e.getSelectionStart())));}
   finally{a.composer.insertingDictation=false;}
   a.save();
  });
  panel.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
  panel.showList();e.requestFocus();
 }
}
