package lan.codex.mobile;

public class KeyboardSwipeTest {
 public static void main(String[] args){
  KeyboardSwipe s=new KeyboardSwipe();
  s.start(100,200);
  assert !s.move(99,196,8,24,false);
  assert !s.move(102,187,8,24,false);
  assert s.move(101,176,8,24,false);
  assert !s.move(101,125,8,24,false);
  s.start(100,200);
  assert !s.move(102,212,8,24,false);
  assert s.move(101,224,8,24,false);
  assert !s.move(101,290,8,24,false);
  for(int[] point:new int[][]{{130,192},{100,220},{120,180},{70,198}}){
   s.start(100,200);
   assert !s.move(point[0],point[1],8,24,false);
   assert !s.move(100,140,8,24,false);
  }
  s.start(100,200);
  assert !s.move(100,150,8,24,true);
  s.start(100,200);
  s.cancel();
  assert !s.move(100,140,8,24,false);
  s.start(100,200);
  assert s.move(110,110,8,24,false);
 }
}
