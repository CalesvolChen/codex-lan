package lan.codex.mobile;

// Resolve a refresh before touching the editor. Network loss must never turn
// the current answer into an ordinary chat message.
final class AnswerState {
 enum Action { PAUSE, CLOSE, KEEP, OPEN }
 static Action refresh(String current,String formTurn,String incoming,String nextTurn,String turn,
                       String activity,boolean live,boolean readonly,String finished){
  if(readonly||"approval".equals(activity))return Action.CLOSE;
  if(!live&&current!=null&&formTurn.equals(turn))return Action.PAUSE;
  if(!live||!"input".equals(activity)||incoming.isEmpty()||!turn.equals(nextTurn)||finished.equals(incoming))
   return Action.CLOSE;
  return incoming.equals(current)?Action.KEEP:Action.OPEN;
 }
 static boolean restore(String key,String saved,int size,int answers,int custom){
  return !key.isEmpty()&&key.equals(saved)&&size>0&&answers==size&&custom==size;
 }
}
