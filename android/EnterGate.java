package lan.codex.mobile;

// Observe hardware Enter before the IME. Only an unconsumed, unchanged press
// reaching Activity.dispatchKeyEvent afterwards may submit.
final class EnterGate {
 private long down=-1;
 private int device;
 private boolean pending;
 void observe(long time,int source,boolean composing){
  down=time;device=source;pending=!composing;
 }
 void invalidate(){pending=false;}
 boolean accept(long time,int source,boolean composing){
  if(time!=down||source!=device)return false;
  boolean ok=pending&&!composing;
  pending=false;
  return ok;
 }
}
