package lan.codex.mobile;
public class FileFilterTest {
 public static void main(String[] args){
  assert FileFilter.matches("测试.PNG",1,"测试");
  assert FileFilter.matches("a.MKV",2,"mkv");
  assert FileFilter.matches("a.mp4.txt",3,"");
  assert FileFilter.matches("a.b/readme",3,"readme");
  assert !FileFilter.matches("a.jpeg",2,"");
  assert !FileFilter.matches("a.gif",0,"b");
 }
}
