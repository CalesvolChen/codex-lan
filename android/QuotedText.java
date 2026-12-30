package lan.codex.mobile;

import org.commonmark.node.*;
import org.commonmark.parser.Parser;

final class QuotedText {
 final String quote,body;
 private QuotedText(String quote,String body){this.quote=quote;this.body=body;}
 static QuotedText split(String text){
  if(!text.startsWith("> "))return new QuotedText("",text);
  String normalized=text.replace("\r\n","\n");
  int end=normalized.indexOf("\n\n");
  if(end<0||normalized.substring(end+2).trim().isEmpty())return new QuotedText("",text);
  StringBuilder value=new StringBuilder();
  for(String line:normalized.substring(0,end).split("\n")){
   if(!line.startsWith("> ")&&!line.equals(">"))return new QuotedText("",text);
   if(value.length()>0)value.append('\n');
   if(line.length()>1)value.append(line.substring(2));
  }
  if(value.toString().trim().isEmpty())return new QuotedText("",text);
  return new QuotedText(value.toString(),normalized.substring(end+2).trim());
 }
 private static final Parser parser=Parser.builder().build();
 static String plain(String source){
  StringBuilder out=new StringBuilder();
  Node root=parser.parse(source);
  for(Node node=root.getFirstChild();node!=null;){
   if(node instanceof Text)out.append(((Text)node).getLiteral());
   else if(node instanceof Image)out.append("〔图片〕");
   else if(node instanceof Code)out.append(((Code)node).getLiteral());
   else if(node instanceof SoftLineBreak||node instanceof HardLineBreak)out.append('\n');
   else if(node instanceof FencedCodeBlock)out.append(((FencedCodeBlock)node).getLiteral());
   else if(node instanceof IndentedCodeBlock)out.append(((IndentedCodeBlock)node).getLiteral());
   else if(node instanceof HtmlInline)out.append(((HtmlInline)node).getLiteral());
   else if(node instanceof HtmlBlock)out.append(((HtmlBlock)node).getLiteral());
   if(node.getFirstChild()!=null&&!(node instanceof Image)){node=node.getFirstChild();continue;}
   while(node!=root&&node.getNext()==null)node=node.getParent();
   if(node==root)break;
   if(node instanceof Block)out.append('\n');
   node=node.getNext();
  }
  return out.toString().trim();
 }
 static String preview(String source){
  String value=plain(source).replaceAll("\\s+"," ").trim();
  if(value.isEmpty())return "引用内容";
  return value.codePointCount(0,value.length())>34?value.substring(0,value.offsetByCodePoints(0,34))+"…":value;
 }
}
