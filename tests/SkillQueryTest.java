package lan.codex.mobile;
import java.util.*;

public class SkillQueryTest {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args){
  check(SkillQuery.label("grill-with-flow").equals("Grill with Flow"));
  check(SkillQuery.label("provider:generate-audio").equals("Generate Audio"));
  check(SkillQuery.label("PDF").equals("PDF"));
  List<String> names=Arrays.asList("generate-work-file","grill-with-flow","gwf","gwf-utils","some-gwf","imagegen");
  check(SkillQuery.matches(names,"GWF").equals(Arrays.asList("gwf","gwf-utils","generate-work-file","grill-with-flow","some-gwf")));
  check(SkillQuery.matches(names,"grlwf").equals(List.of("grill-with-flow")));
  check(SkillQuery.matches(names,"").size()==names.size());
  check(SkillQuery.matches(names,"xyz").isEmpty());
  check(SkillQuery.start("调用$gwf",6)==2);
  check(SkillQuery.start("前文 $gwf 后文",7)==3);
  check(SkillQuery.start("$",1)==0);
  for(String s:List.of("","$50","foo$bar","\\$skip","$$","$gwf ","【技能·grill-with-flow】"))
   check(SkillQuery.start(s,s.length())==-1);
 }
}
