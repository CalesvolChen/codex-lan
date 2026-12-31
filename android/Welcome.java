package lan.codex.mobile;

import android.graphics.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import static lan.codex.mobile.Main.*;

final class Welcome {
 final Main a;final Ui ui;
 Welcome(Main main){a=main;ui=a.ui;}
 LinearLayout center(int width){
  a.body.setGravity(Gravity.CENTER);a.pad(a.body,24,18);
  LinearLayout b=a.box(true);b.setGravity(Gravity.CENTER_HORIZONTAL);
  a.add(a.body,b,-1,-2);
  a.body.addOnLayoutChangeListener((v,l,t,r,bt,ol,ot,or,ob)->{
   int max=Math.max(0,Math.min(a.dp(width),r-l-v.getPaddingLeft()-v.getPaddingRight()));
   if(max>0&&b.getLayoutParams().width!=max){ViewGroup.LayoutParams lp=b.getLayoutParams();lp.width=max;b.setLayoutParams(lp);}
  });
  return b;
 }
 void pair(){
  a.bar.setVisibility(View.GONE);
  if(a.link!=null){
   a.bar.setVisibility(View.VISIBLE);
   a.add(a.bar,ui.action("back","返回",23,INK,a::onBackPressed),48,48);
  }
  LinearLayout b=center(372);
  a.add(b,new Devices(),-1,188);a.gap(b,18);
  TextView title=ui.heading("连接你的电脑",28);title.setGravity(Gravity.CENTER);b.addView(title);a.gap(b,14);
  a.add(b,ui.center("让此设备和电脑连上同一局域网。\n打开电脑托盘里的 Codex LAN，\n选择「添加设备」。",15,GREY),-1,-2);a.gap(b,36);
  TextView scan=a.button("扫描配对码",INK,WHITE,a::scan);ui.lead(scan,"scan",WHITE,21,10);a.pad(scan,18,0);
  LinearLayout scanBar=a.box(false);scanBar.setGravity(Gravity.CENTER);scanBar.setBackground(ui.touch(INK,28));
  scan.setBackground(null);scanBar.setOnClickListener(v->a.scan());a.add(scanBar,scan,-2,54);a.add(b,scanBar,-1,54);
  a.gap(b,8);
  LinearLayout manual=a.box(false);manual.setBackground(a.bg(LIGHT,21));manual.setPadding(a.dp(16),0,a.dp(5),0);
  EditText e=a.input("粘贴完整配对串");e.setSingleLine();e.setInputType(129);e.setImeOptions(EditorInfo.IME_ACTION_DONE);a.fill(manual,e);
  Runnable connect=()->{String value=e.getText().toString().trim();if(value.isEmpty()){a.toast("请先粘贴配对串");return;}a.connect(value);};
  e.setOnEditorActionListener((v,i,k)->{connect.run();return true;});
  TextView submit=a.button("连接",INK,WHITE,connect);submit.setTextSize(14);a.add(manual,submit,66,42);
  TextView paste=a.button("手动输入配对串",0,INK,()->{});paste.setTextSize(15);
  a.add(b,paste,-1,48);a.add(b,manual,-1,52);manual.setVisibility(View.GONE);
  paste.setOnClickListener(v->{v.setVisibility(View.GONE);ui.show(manual,true);e.requestFocus();e.post(()->a.getSystemService(InputMethodManager.class).showSoftInput(e,0));});
  if(a.ws.profiles().getAll().keySet().stream().anyMatch(k->!k.equals("active")))a.add(b,a.button("已配对电脑",0,a.BLUE,a.ws::computers),-1,46);
  a.gap(b,18);a.status=ui.center("配对码仅限使用一次，5 分钟内有效",13,GREY);a.add(b,a.status,-1,-2);
  ui.intro(b,0,8);
 }
 static void refreshAccess(Main a){
  if(a.body==null||!a.thread.startsWith("new:"))return;
  TextView title=a.body.findViewWithTag("welcomeTitle");
  View project=a.body.findViewWithTag("welcomeProject");
  boolean can=ProjectAccess.canCreate(a);
  if(title!=null)title.setText(can?"今天想做点什么？":a.projectRows!=null&&a.projectRows.length()>0?"仅查看 · 请从左侧选择会话":"暂无授权项目，请联系管理员");
  if(project!=null)project.setVisibility(can?View.VISIBLE:View.GONE);
 }
 void chat(){
  LinearLayout b=center(320);
  ImageView logo=new ImageView(a);logo.setImageResource(a.getApplicationInfo().icon);logo.setBackground(a.bg(INK,18));logo.setClipToOutline(true);
  a.add(b,logo,56,56);a.gap(b,20);TextView title=ui.heading("今天想做点什么？",25);title.setGravity(Gravity.CENTER);b.addView(title);a.gap(b,10);
  TextView project=a.button(a.thread.equals("new:")?"选择项目":a.projectName,LIGHT,INK,()->Composer.pick(a));
  project.setMaxLines(2);project.setEllipsize(TextUtils.TruncateAt.END);ui.trail(project,"down",GREY,15);a.pad(project,16,10);a.add(b,project,-2,44);a.gap(b,28);
  title.setTag("welcomeTitle");project.setTag("welcomeProject");refreshAccess(a);
  if(a.thread.equals("new:"))return;
  suggestion(b,"folder","了解项目结构","请梳理这个项目的目录结构、核心模块和启动方式。",a.BLUE);
  suggestion(b,"code","审查最近的改动","请审查当前工作区的改动，按严重程度列出问题和测试建议。",dark?0xffba96fb:0xff8754d6);
  suggestion(b,"tasks","制定开发计划","请先制定开发计划，列出步骤和验收标准。我的需求是",GREEN);
 }
 void suggestion(LinearLayout b,String symbol,String label,String prompt,int color){
  LinearLayout row=a.box(false);a.pad(row,16,0);row.setBackground(ui.touch(ui.soft,16));
  a.add(row,ui.glyph(symbol,color,20),22,32);a.space(row,13);a.fill(row,a.txt(label,15,INK,false));
  a.add(row,ui.glyph("right",GREY,16),16,24);row.setOnClickListener(v->a.ws.insert(prompt));a.add(b,row,-1,54);a.gap(b,10);
 }

 // Original vector illustration of the two ends of the connection.
 final class Devices extends View {
  final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  Devices(){super(a);}
  void box(Canvas c,float x,float y,float w,float h,float r,int color){
   p.setStyle(Paint.Style.FILL);p.setColor(color);c.drawRoundRect(x,y,x+w,y+h,r,r,p);
  }
  void path(Canvas c,int ink,float stroke,float... points){
   p.setColor(ink);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(stroke);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
   Path path=new Path();path.moveTo(points[0],points[1]);
   for(int i=2;i<points.length;i+=2)path.lineTo(points[i],points[i+1]);
   c.drawPath(path,p);
  }
  protected void onDraw(Canvas c){
   float scale=Math.min(getWidth()/320f,getHeight()/188f);
   c.translate((getWidth()-320*scale)/2,(getHeight()-188*scale)/2);c.scale(scale,scale);
   for(int i=0;i<17;i++)for(int j=0;j<11;j++){
    float fade=Math.max(0,1-(float)Math.hypot((i-8)/9f,(j-5)/6f));
    p.setColor(ui.mix(WHITE,a.BLUE,.48f*fade));c.drawCircle(16+i*18,6+j*18,1.3f,p);
   }
   int edge=dark?0xff555e72:0xffd6ddeb,frame=dark?0xff373f50:0xffe6ebf4;
   box(c,65,41,164,103,10,edge);box(c,66,42,162,100,10,frame);
   box(c,71,47,152,90,6,0xff1d2534);box(c,48,142,198,7,5,edge);box(c,48,140,198,5,3,frame);
   box(c,125,140,44,3,2,edge);
   path(c,0xfff5f8ff,5,121,79,134,92,121,105);path(c,0xfff5f8ff,5,144,105,163,105);
   box(c,153,76,11,11,6,0xff79adff);
   c.rotate(8,225,112);box(c,196,64,59,101,12,edge);box(c,197,64,57,99,11,0xff182033);
   box(c,200,67,51,93,9,0xff477ce9);box(c,217,70,17,4,2,0xff182033);
   path(c,Color.WHITE,2.7f,211,108,211,101,218,101);path(c,Color.WHITE,2.7f,233,101,240,101,240,108);
   path(c,Color.WHITE,2.7f,211,122,211,129,218,129);path(c,Color.WHITE,2.7f,233,129,240,129,240,122);
   path(c,Color.WHITE,2.7f,215,115,236,115);box(c,217,154,17,2,1,Color.WHITE);
  }
 }
}
