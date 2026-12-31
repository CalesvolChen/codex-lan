package lan.codex.mobile;
import org.commonmark.node.Image;
class ReplyFilesTest {
 public static void main(String[] args){
  ReplyFiles files=new ReplyFiles();
  files.add("board.png","<C:/sample/board.png>");
  files.add("other.png","");
  check(files,"C:/sample/board.png",0);
  check(files,"/C:/sample/board.png",0);
  check(files,"D:/sample/board.png",-1);
  check(files,"C:/sample/other.png",-1);
  check(files,"https://host/other.png",-1);
  check(files,"other.png",1);
  files.used.add(0);
  check(files,"C:/sample/board.png",-1);
 }
 static void check(ReplyFiles files,String dest,int expected){
  if(files.resolve(new Image(dest,""))!=expected)throw new AssertionError(dest);
 }
}
