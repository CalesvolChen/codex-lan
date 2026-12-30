package lan.codex.mobile;

public final class Changes {
 public static String elapsed(long ms,long start,long end){
  if(ms<0&&start>0&&end>=start)ms=(end-start)*(start<100000000000L?1000:1);
  if(ms<0)return "";
  if(ms<1000)return "不到 1 秒";
  long s=ms/1000;
  return (s>=3600?s/3600+" 小时 ":"")+(s>=60?s/60%60+" 分 ":"")+s%60+" 秒";
 }
 public static String state(String turn,String status,String activity){
  if("approval".equals(activity)||"input".equals(activity))return turn+"|"+activity;
  if("running".equals(activity)||"inProgress".equals(status))return turn+"|running";
  return turn+("|"+("completed".equals(status)?"done":"quiet"));
 }
 public static boolean reminder(String state,long since,long now,boolean reminded){
  return !reminded&&since>0&&now-since>=300000L&&(state.endsWith("|approval")||state.endsWith("|input"));
 }
 public static String event(String prev,String next,boolean baseline){
  if(next.equals(prev)||next.startsWith("|"))return "";
  if(next.endsWith("|approval"))return "approval";
  if(next.endsWith("|input"))return "input";
  if(!baseline&&next.endsWith("|done"))return "done";
  return "";
 }
}
