package lan.codex.mobile;

enum ReceiptPolicy {
 WAIT, DELIVERED, REFUSED;
 static ReceiptPolicy resolve(String state,String turn,long age){
  if("delivered".equals(state)&&!turn.isEmpty())return DELIVERED;
  if("notSent".equals(state))return REFUSED;
  return WAIT;
 }
 static long delay(long age){
  return age<30000?3000:age<120000?10000:60000;
 }
 boolean clearDraft(String expected,String saved,boolean active,boolean unchanged){
  return this==DELIVERED&&!expected.isEmpty()&&expected.equals(saved)&&(!active||unchanged);
 }
}
