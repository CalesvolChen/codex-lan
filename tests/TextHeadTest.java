package lan.codex.mobile;
import java.nio.charset.StandardCharsets;
public final class TextHeadTest {
 public static void main(String[] args){
  if(!TextHead.supported("中文.MD")||TextHead.supported("data.pdf"))throw new AssertionError();
  for(String tail:new String[]{"中","😀","ä"}){
   for(int j=1;j<tail.getBytes(StandardCharsets.UTF_8).length;j++){
    String prefix="a".repeat(TextHead.LIMIT-j);
    if(!TextHead.decode((prefix+tail+"x").getBytes(StandardCharsets.UTF_8)).equals(prefix))throw new AssertionError();
   }
  }
  System.out.println("PASS large text UTF-8 boundaries");
 }
}