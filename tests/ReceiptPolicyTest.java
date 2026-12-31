package lan.codex.mobile;

import static lan.codex.mobile.ReceiptPolicy.*;

public class ReceiptPolicyTest {
 public static void main(String[] args){
  assert resolve("pending","",3000)==WAIT;
  assert resolve("unknown","",89999)==WAIT;
  assert resolve("pending","",90000)==WAIT;
  assert resolve("","",100000)==WAIT;
  assert resolve("pending","",-1)==WAIT;
  assert resolve("delivered","",1000)==WAIT;
  assert resolve("delivered","turn",100000)==DELIVERED;
  assert resolve("notSent","",0)==REFUSED;
  assert resolve("unknown","",86400000)==WAIT;
  assert resolve("delivered","later",86400000)==DELIVERED;
  assert resolve("notSent","",86400000)==REFUSED;
  assert delay(90001)==10000&&delay(86400000)==60000;
  for(ReceiptPolicy state:values()){
   assert !state.clearDraft("old","edited",true,true);
   assert !state.clearDraft("old","old",true,false);
   assert !state.clearDraft("","",false,false);
   assert state.clearDraft("old","old",true,true)==(state==DELIVERED);
   assert state.clearDraft("old","old",false,false)==(state==DELIVERED);
  }
  System.out.println("ReceiptPolicy OK");
 }
}
