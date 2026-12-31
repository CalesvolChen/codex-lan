package lan.codex.mobile;

import java.util.regex.Pattern;

final class ProjectGuard {
 private static final Pattern CONSULT=Pattern.compile(
  "如何|怎么|请问|会不会|是否|有什么|能不能解释|能否说明|能否介绍|有什么区别|为什么|什么是|是什么|原理|区别|讲解|解释|举例|示例|讨论|教程|什么意思|有哪些|不要|不用|无需|别执行|只说|只分析|吗[？?]?$|[？?]$|^(?:how|why|what|explain|discuss)\\b",Pattern.CASE_INSENSITIVE);
 private static final Pattern ACTION=Pattern.compile(
  "(?:修改|改动|更正|更改|重构|删除|新增|编辑|更新|调整|补充|修复|修好|解决|修一下).{0,24}(?:代码|源码|项目|文件|配置|接口|函数|测试|bug|错误|故障|崩溃|闪退|报错|缺陷|\\.java|\\.py|\\.m?js|\\.kt|\\.tsx?)"
  +"|(?:代码|文件|bug|项目|配置|服务|apk).{0,16}(?:改一下|修复|修好|提交|推送|部署|重启|安装|编译|打包|构建)"
  +"|(?:编译|打包|构建)\\s*(?:一下|并|后|项目|应用|客户端|安卓|安装包|代码|程序|apk|release|debug|版本|$)"
  +"|安装.{0,15}apk|真机(?:测试|验收|调试)|(?:提交|推送).{0,18}(?:git|仓库|分支|代码|改动|修改|main)|git\\s*(?:提交|推送|push|commit)"
  +"|(?:部署|重启).{0,18}(?:服务|项目|应用|后端|前端)|(?:执行|运行|跑).{0,10}(?:测试|回归|构建|编译)"
  +"|\\b(?:fix|modify|edit|build|compile|deploy|restart|install|run)\\b.{0,24}\\b(?:bug|code|files?|app|project|service|server|tests?|apk)\\b",Pattern.CASE_INSENSITIVE);
 // The UI can receive a second click while a panel is closing.
 static final class Confirmation {
  private boolean used;
  boolean take(){
   if(used)return false;
   used=true;return true;
  }
 }
 static boolean development(String text){
  for(String part:text.replaceAll("(?s)\u0060{3}.*?\u0060{3}"," ").split("[\\n。；;！!]")){
   String s=part.trim();
   if(s.startsWith(">")||CONSULT.matcher(s).find())continue;
   if(ACTION.matcher(s).find())return true;
  }
  return false;
 }
 // An empty draft key is also used for the initial tablet pane. Only an explicit
 // ordinary choice sets "none". A missing project must never take this branch.
 static boolean selected(String id,String key,boolean restricted){
  return !id.equals("new:")||!restricted&&"none".equals(key);
 }
 static boolean available(String key,boolean restricted,java.util.Set<String> writable){
  return key.isEmpty()?!restricted:writable.contains(key);
 }
 static String inherit(String key,boolean viewer){
  return viewer||"none".equals(key)||"null".equals(key)?"":key;
 }
 static boolean ordinary(String id,String key){
  return "none".equals(key)&&(!id.startsWith("new:")||id.equals("new:"));
 }
 static boolean warn(String id,String key,boolean muted,long last,long now,String text){
  return ordinary(id,key)&&!muted&&(last<=0||now<last||now-last>=600000)&&development(text);
 }
}
