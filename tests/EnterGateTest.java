package lan.codex.mobile;

public final class EnterGateTest {
 static void check(boolean value){if(!value)throw new AssertionError();}
 public static void main(String[] args){
  EnterGate gate=new EnterGate();
  check(!gate.accept(1,8,false)); // no pre-IME pass
  gate.observe(2,8,true);
  check(!gate.accept(2,8,false)); // composing span cleared by IME
  gate.observe(3,8,false);
  gate.invalidate(); // external candidate committed text
  check(!gate.accept(3,8,false));
  gate.observe(4,8,false);
  check(!gate.accept(4,8,true));
  gate.observe(5,8,false); // consumed by IME, no dispatch
  gate.observe(6,8,false);
  check(!gate.accept(5,8,false));
  check(!gate.accept(6,9,false));
  check(gate.accept(6,8,false));
  check(!gate.accept(6,8,false)); // same press replayed
  gate.observe(7,8,false);
  check(gate.accept(7,8,false));
  System.out.println("PASS 9 Enter / IME cases");
 }
}
