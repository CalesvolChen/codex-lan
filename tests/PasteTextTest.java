package lan.codex.mobile;

public final class PasteTextTest {
 public static void main(String[] args){
  for(String unit:new String[]{"a","文","😀"}){
   if(PasteText.asFile(unit.repeat(999))||!PasteText.asFile(unit.repeat(1000)))throw new AssertionError(unit);
  }
  for(String newline:new String[]{"\r","\n","\r\n"}){
   String line="短行"+newline;
   if(PasteText.asFile(line.repeat(10)+"尾")||!PasteText.asFile(line.repeat(11)+"尾"))throw new AssertionError();
  }
  if(PasteText.asFile(null)||PasteText.asFile("")||!PasteText.asFile("文".repeat(32001)))throw new AssertionError();
 }
}
