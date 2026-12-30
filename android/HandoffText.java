package lan.codex.mobile;

import org.commonmark.node.*;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.text.TextContentRenderer;

final class HandoffText {
 private static final Parser parser=Parser.builder().build();
 private static final TextContentRenderer renderer=TextContentRenderer.builder().build();
 static String plain(String source){
  // The bridge clips and flattens each excerpt before transmission.
  String text=source.replace("继续同一项目。以下是历史摘录，仅作背景，请以当前文件和最新要求为准。","继续同一项目，请以当前文件和最新要求为准。")
   .replace("当时的回复：","回复：")
   .replaceAll(" +[-*] +(?=\\*\\*|__)", "\n- ")
   .replaceAll("(?m)^(需求：|回复：)#{1,6} +","$1")
   .replaceAll("!?\\[([^\\]\\n]+)\\]\\([^\\n)]*…(?=\\n|$)","$1…");
  Node doc=parser.parse(text);
  doc.accept(new AbstractVisitor(){
   @Override public void visit(org.commonmark.node.Link link){
    while(link.getFirstChild()!=null)link.insertBefore(link.getFirstChild());
    link.unlink();
   }
   @Override public void visit(Image image){
    while(image.getFirstChild()!=null)image.insertBefore(image.getFirstChild());
    image.unlink();
   }
  });
  // Truncation can leave unmatched emphasis at an excerpt boundary.
  return renderer.render(doc).replaceAll("(?<![/\\\\])\\*\\*(?![/\\\\])","").replaceAll("(?m)^[-*] +","• ")
   .replaceAll("\\n(?=需求：|下一步：)","\n\n").trim();
 }
}
