package lan.codex.mobile;

import android.app.Dialog;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import android.content.res.ColorStateList;

// Main thread only. Keep the composer and its delivery status independent.
final class NetworkNotice {
 private static NetworkNotice current;
 private final Main a;
 private LinearLayout pill;
 private long shown;
 private int revision;
 private NetworkNotice(Main a){this.a=a;}
 static void start(Main a){
  if(current!=null&&current.a==a){current.revision++;return;}
  if(current!=null)current.remove();
  NetworkNotice n=current=new NetworkNotice(a);
  a.h.postDelayed(n::show,300);
  a.h.postDelayed(n::remove,9000);
 }
 static void connected(Main a){
  NetworkNotice n=current;
  if(n==null||n.a!=a)return;
  if(n.pill==null)n.remove();
  else {int rev=n.revision;a.h.postDelayed(()->{if(n.revision==rev)n.remove();},Math.max(0,500-SystemClock.elapsedRealtime()+n.shown));}
 }
 private void show(){
  if(current!=this||!a.resumed||a.ws.locked||a.isDestroyed())return;
  Dialog d=a.studio.sheet;
  Window w=d!=null&&d.isShowing()?d.getWindow():a.getWindow();
  if(w==null)return;
  ViewGroup root=w.findViewById(android.R.id.content);
  if(!(root instanceof FrameLayout))return;
  shown=SystemClock.elapsedRealtime();
  pill=a.box(false);pill.setBackground(a.bg(Main.INK,20));pill.setElevation(a.dp(5));
  a.pad(pill,14,9);
  ProgressBar p=new ProgressBar(a,null,android.R.attr.progressBarStyleSmall);
  p.setIndeterminateTintList(ColorStateList.valueOf(Main.WHITE));
  pill.addView(p,a.dp(16),a.dp(16));
  TextView label=new TextView(a);label.setTextColor(Main.WHITE);label.setTextSize(13);
  label.setPadding(a.dp(8),0,0,0);label.setText("正在切换网络…");
  pill.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
  pill.addView(label);
  FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
  lp.topMargin=a.dp(w==a.getWindow()?70:12);
  pill.setAlpha(0);root.addView(pill,lp);pill.animate().alpha(1).setDuration(120);
  a.h.postDelayed(()->{if(current==this)label.setText("正在重新连接电脑…");},3000);
 }
 private void remove(){
  if(current!=this)return;
  current=null;
  if(pill!=null&&pill.getParent() instanceof ViewGroup)((ViewGroup)pill.getParent()).removeView(pill);
 }
}
