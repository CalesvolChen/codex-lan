package lan.codex.mobile;

// Lock the direction after touch slop. A long press belongs to text selection.
final class KeyboardSwipe {
 private float x,y;
 private boolean pending;
 private int direction;
 void start(float x,float y){this.x=x;this.y=y;pending=true;direction=0;}
 void cancel(){pending=false;}
 boolean move(float x,float y,int slop,int threshold,boolean longPress){
  if(!pending)return false;
  float dx=Math.abs(x-this.x),dy=this.y-y;
  if(direction==0){
   if(longPress){cancel();return false;}
   if(Math.max(dx,Math.abs(dy))<=slop)return false;
   if(Math.abs(dy)<=dx*1.35f){cancel();return false;}
   direction=dy>0?1:-1;
  }
  dy*=direction;
  if(dy<0||dx>Math.max(slop,dy)){cancel();return false;}
  if(dy<threshold)return false;
  cancel();return true;
 }
}
