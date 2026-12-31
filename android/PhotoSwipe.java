package lan.codex.mobile;

// Work in viewport pixels; the caller scales the velocity threshold by density.
final class PhotoSwipe {
 static float drag(float x,float span,boolean available){
  if(!available)return x*.32f/(1+Math.abs(x)/span);
  return Math.max(-span,Math.min(span,x));
 }
 static boolean commit(float offset,float vx,int width,int slop,int fling){
  float distance=Math.abs(offset),speed=Math.signum(offset)*vx;
  return speed>-fling&&(distance>width*.27f||distance>slop&&speed>fling);
 }
 static int duration(float remaining,float vx,int width){
  float fraction=Math.abs(remaining)/Math.max(1,width);
  float speed=Math.abs(vx)/Math.max(1,width);
  int ms=Math.round((150+145*fraction)/(1+Math.min(1,speed/5)*.8f));
  return Math.max(110,Math.min(300,ms));
 }
}
