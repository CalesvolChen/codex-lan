package lan.codex.mobile;

enum ReceiptPolicy {
 WAIT, DELIVERED, REFUSED, EXPIRED;
 static ReceiptPolicy resolve(String state,String turn,long age){
  if("delivered".equals(state)&&!turn.isEmpty())return DELIVERED;
  if("notSent".equals(state))return REFUSED;
  return age>=0&&age<90000?WAIT:EXPIRED;
 }
 boolean clearDraft(String expected,String saved,boolean active,boolean unchanged){
  return this==DELIVERED&&!expected.isEmpty()&&expected.equals(saved)&&(!active||unchanged);
 }
}
