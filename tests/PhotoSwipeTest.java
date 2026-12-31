package lan.codex.mobile;

class PhotoSwipeTest {
 static void check(boolean value){if(!value)throw new AssertionError();}
 public static void main(String[] args){
  for(int width:new int[]{1080,1440,3200})for(int sign:new int[]{-1,1}){
   check(PhotoSwipe.commit(sign*width*.32f,0,width,24,1560));
   check(!PhotoSwipe.commit(sign*width*.19f,0,width,24,1560));
   check(PhotoSwipe.commit(sign*70,sign*2100,width,24,1560));
   check(!PhotoSwipe.commit(sign*8,sign*2300,width,24,1560));
   check(!PhotoSwipe.commit(sign*width*.52f,-sign*2100,width,24,1560));
   check(PhotoSwipe.drag(sign*100,width,true)==sign*100);
   check(PhotoSwipe.drag(sign*width*2,width,true)==sign*width);
   check(Math.abs(PhotoSwipe.drag(sign*width,width,false))<width*.2f);
   check(PhotoSwipe.duration(width,sign*4500,width)<PhotoSwipe.duration(width,0,width));
  }
  System.out.println("54 photo swipe checks passed");
 }
}
