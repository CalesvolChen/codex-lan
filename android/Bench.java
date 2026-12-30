package lan.codex.mobile;
import android.widget.Space;
import org.json.JSONArray;

final class Bench {
 static void run(Main a){
  if(!a.screen.equals("list"))return;
  a.reset("bench");a.phase="completed";a.turn="";
  a.add(a.bar,a.button("返回",a.LIGHT,a.INK,a::home),70,42);
  a.status=a.txt("本地自检",14,a.INK,true);a.fill(a.bar,a.status);
  Timeline t=new Timeline(a);a.timeline=t;
  t.scroll.post(()->batch(a,t,34));
 }
 static void batch(Main a,Timeline t,int n){
  if(a.timeline!=t)return;
  if(n>0){
   JSONArray msgs=new JSONArray();
   for(int k=n*30-29;k<=n*30;k++)msgs.put(Workspace.obj("pos",k,"user",k%2==1,"text",k%2==1?"本地自检 · 样本 "+k:"**本地示例 "+k+"**  ·  仅供滚动测试\n\n这条消息只在当前页面显示。"));
   t.sync(Workspace.obj("messages",msgs),t.first);
   a.status.setText("加载本地样本 "+t.rows.size()+" / 1020");
   t.scroll.postDelayed(()->batch(a,t,n-1),220);return;
  }
  t.stick=false;t.scroll.scrollTo(0,0);
  t.scroll.postDelayed(()->{
   if(a.timeline!=t)return;
   t.window();boolean top=!(t.rows.get(1L) instanceof Space)&&t.scroll.getScrollY()==0;
   t.scroll.scrollTo(0,t.body.getHeight());
   t.scroll.postDelayed(()->{
    if(a.timeline!=t)return;
    t.window();int count=0;for(android.view.View v:t.rows.values())if(v instanceof Space)count++;
    boolean ok=top&&count>0&&t.rows.size()==1020&&!(t.rows.get(1020L) instanceof Space)&&t.distance()<a.dp(5);
    a.status.setText((ok?"自检通过":"请重试")+" · 1020 条 · 离屏占位 "+count);
   },600);
  },600);
 }
}
