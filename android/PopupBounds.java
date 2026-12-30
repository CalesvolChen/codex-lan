package lan.codex.mobile;

// Coordinates are relative to the visible window, excluding system bars and IME.
final class PopupBounds {
 final int x,y,height;
 static int clamp(int value,int low,int high){return Math.max(low,Math.min(value,high));}
 PopupBounds(int w,int h,int left,int top,int right,int bottom,int width,int desired,int pad,int gap){
  this(w,h,left,top,right,bottom,width,desired,pad,gap,true);
 }
 PopupBounds(int w,int h,int left,int top,int right,int bottom,int width,int desired,int pad,int gap,boolean allowSide){
  int above=top-gap-pad,below=h-pad-bottom-gap;
  int before=left-gap-pad,after=w-pad-right-gap;
  if(allowSide&&Math.max(above,below)<desired&&Math.max(before,after)>=width){
   x=after>=before?right+gap:left-gap-width;
   height=Math.max(1,Math.min(desired,h-2*pad));
   y=clamp((top+bottom-height)/2,pad,h-pad-height);
   return;
  }
  x=clamp(left+right<=w?left:right-width,pad,w-pad-width);
  int room=Math.max(above,below);
  // A large message can occupy the entire viewport. Keep its menu usable.
  height=Math.max(1,Math.min(desired,Math.min(h-2*pad,Math.max(room,h/3))));
  y=clamp(above>=below?top-gap-height:bottom+gap,pad,h-pad-height);
 }
}
