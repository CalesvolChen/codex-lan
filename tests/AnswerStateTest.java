package lan.codex.mobile;

import static lan.codex.mobile.AnswerState.*;
import static lan.codex.mobile.AnswerState.Action.*;

public final class AnswerStateTest {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args){
  check(refresh(null,"","q","t","t","input",true,false,"")==OPEN);
  check(refresh("q","t","","","t","unknown",false,false,"")==PAUSE);
  check(refresh("q","t","q","t","t","input",true,false,"")==KEEP);
  check(refresh("q","t","","","t","approval",true,false,"")==CLOSE);
  check(refresh("q","t","q","t","t","input",true,true,"")==CLOSE);
  check(refresh("q","t","q","t","next","input",true,false,"")==CLOSE);
  check(refresh("q","t","q","t","t","input",true,false,"q")==CLOSE);
  check(refresh("q","t","new","t","t","input",true,false,"q")==OPEN);
  check(refresh("q","t","","","t","idle",true,false,"")==CLOSE);
  check(restore("q","q",3,3,3)&&!restore("q","new",3,3,3)&&!restore("q","q",3,1,3));
  String pending=Changes.state("t","completed","input"),done=Changes.state("t","completed","idle");
  check(Changes.reminder(pending,1,300002,false)&&!Changes.reminder(done,1,300002,false));
  check("done".equals(Changes.event(pending,done,false)));
  System.out.println("PASS offline, reconnect, draft identity, competing requests and reminders");
 }
}
