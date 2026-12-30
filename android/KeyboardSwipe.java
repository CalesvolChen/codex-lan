package lan.codex.mobile;

// Lock the direction after touch slop. A long press belongs to text selection.
final class KeyboardSwipe {
 private float x,y;
 private boolean pending,up;
 void start(float x,float y){this.x=x;this.y=y;pending=true;up=false;}
 void cancel(){pending=false;}
 boolean move(float x,float y,int slop,int threshold,boolean longPress){
  if(!pending)return false;
  float dx=Math.abs(x-this.x),dy=this.y-y;
  if(!up){
   if(longPress){cancel();return false;}
   if(Math.max(dx,Math.abs(dy))<=slop)return false;
   up=dy>dx*1.35f;
  }
  if(!up||dy<0||dx>Math.max(slop,dy)){cancel();return false;}
  if(dy<threshold)return false;
  cancel();return true;
 }
}
