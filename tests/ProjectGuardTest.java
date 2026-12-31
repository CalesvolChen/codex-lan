package lan.codex.mobile;

public class ProjectGuardTest {
 public static void main(String[] args){
  for(String s:new String[]{"请修改项目文件","修复 Bug","修改代码并打包","编译","重新构建项目","安装这个 APK","真机测试","提交并推送 Git 仓库","重启项目服务","部署后端服务","fix this bug"})
   assert ProjectGuard.development(s):s;
  for(String s:new String[]{"打包外卖","早安","讲解一下如何编译项目","安装 APK 有哪些风险？","什么是 Git 提交","讨论修改代码的利弊","这个 bug 怎么修复","不要修改项目文件","编译器是什么","构建信任","> 修改代码","how to deploy a service?"})
   assert !ProjectGuard.development(s):s;
  ProjectGuard.Confirmation once=new ProjectGuard.Confirmation();
  assert once.take();
  assert !once.take();
  assert new ProjectGuard.Confirmation().take();
  String s="修改代码";
  assert !ProjectGuard.selected("new:","",false);
  assert !ProjectGuard.selected("new:","none",true);
  assert ProjectGuard.selected("new:","none",false);
  assert ProjectGuard.inherit("none",false).isEmpty();
  assert ProjectGuard.inherit("p",true).isEmpty();
  assert ProjectGuard.inherit("p",false).equals("p");
  assert !ProjectGuard.available("p",false,java.util.Set.of());
  assert !ProjectGuard.available("",true,java.util.Set.of("p"));
  assert ProjectGuard.available("p",true,java.util.Set.of("p"));
  assert ProjectGuard.available("",false,java.util.Set.of());
  assert !ProjectGuard.warn("new:","",false,0,1,s);
  assert ProjectGuard.warn("new:","none",false,0,1,s);
  assert ProjectGuard.warn("t","none",false,0,1,s);
  assert !ProjectGuard.warn("new:p","",false,0,1,s);
  assert !ProjectGuard.warn("t","p",false,0,1,s);
  assert !ProjectGuard.warn("t","none",true,0,1,s);
  assert !ProjectGuard.warn("t","none",false,1,1000,s);
  assert ProjectGuard.warn("other","none",false,0,1000,s);
  assert ProjectGuard.warn("t","none",false,1,600001,s);
 }
}
