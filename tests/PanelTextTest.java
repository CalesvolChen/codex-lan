package lan.codex.mobile;
public class PanelTextTest {
 public static void main(String[] args){
  assert PanelText.summary("<heartbeat><automation_id>abc").isEmpty();
  assert PanelText.summary("<heartbeat automation-id=abc").isEmpty();
  assert PanelText.summary("已完成 ::inbox-item{title=").equals("已完成");
  assert PanelText.summary("正常内容").equals("正常内容");
  assert PanelText.excerpt("开头 abc","ABC").equals("开头 abc");
  assert PanelText.excerpt("1234567890123456789目标","目标").equals("…0123456789目标");
  assert PanelText.excerpt("1234😀123456789ABC","abc").equals("…😀123456789ABC");
 }
}
