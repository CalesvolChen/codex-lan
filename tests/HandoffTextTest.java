package lan.codex.mobile;
public class HandoffTextTest {
 public static void main(String[] args){
  String result=HandoffText.plain("需求：## 看一下\n当时的回复：**已完成** [说明](https://example.com) 和 `file_name.java` - **第一项** - **第二项**\n\n下一步：");
  if(HandoffText.plain("回复：**未结束的重点…").contains("**"))throw new AssertionError();
  if(!HandoffText.plain("src/**/file").contains("**"))throw new AssertionError();
  System.out.println(result);
  if(!result.contains("\n\n下一步：")||!result.contains("已完成")||!result.contains("说明")||!result.contains("file_name.java")||result.matches("(?s).*(https:|\\*\\*|`|##).*"))throw new AssertionError();
 }
}
