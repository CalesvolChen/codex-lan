package lan.codex.mobile;

import static lan.codex.mobile.ReceiptPolicy.*;

public class ReceiptPolicyTest {
 public static void main(String[] args){
  assert resolve("pending","",3000)==WAIT;
  assert resolve("unknown","",89999)==WAIT;
  assert resolve("pending","",90000)==EXPIRED;
  assert resolve("","",100000)==EXPIRED;
  assert resolve("pending","",-1)==EXPIRED;
  assert resolve("delivered","",1000)==WAIT;
  assert resolve("delivered","turn",100000)==DELIVERED;
  assert resolve("notSent","",0)==REFUSED;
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
