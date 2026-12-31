package lan.codex.mobile;
import static lan.codex.mobile.NoticePolicy.Route.*;

public class NoticePolicyTest {
 static void check(boolean value){if(!value)throw new AssertionError();}
 public static void main(String[] args){
  for(String kind:new String[]{"done","approval","input"}){
   NoticePolicy p=new NoticePolicy();
   check(p.route("pc","id","a",kind,false,0,true,true)==IGNORE);
   check(p.route("pc","id","a",kind,false,1,true,false)==BANNER);
   check(p.route("pc","id","a",kind,false,2,false,false)==IGNORE);
   check(p.route("pc","id","b",kind,false,3,false,false)==SYSTEM);
   check(p.route("pc","id","b",kind,false,4,true,false)==IGNORE);
   check(p.route("other","id","b",kind,false,5,true,false)==BANNER);
   check(p.route("pc","id","b",kind,true,6,false,false)==SYSTEM);
   check(p.route("pc","id","b",kind,false,15003,true,false)==BANNER);
  }
  NoticePolicy p=new NoticePolicy();
  check(p.route("pc","id","a","input",false,1,true,false)==BANNER);
  check(p.route("pc","id","a","approval",false,2,true,false)==BANNER);
  check(p.route("pc","id","a","done",false,3,false,false)==SYSTEM);
 }
}
