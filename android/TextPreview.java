package lan.codex.mobile;

import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import static lan.codex.mobile.Main.*;

final class TextPreview {
 final Main a;
 final String source;
 final LinearLayout box;
 final ScrollView sc;
 final TextView mode,wrap;
 boolean rendered,wrapped=true;
 int size=15;
 TextPreview(Main owner,LinearLayout container,String text,boolean markdown){
  a=owner;box=container;source=text;rendered=markdown;
  LinearLayout bar=a.box(false);a.add(box,bar,-1,46);
  sc=new ScrollView(a);a.fill(box,sc);
  mode=a.button("",0,a.BLUE,()->{rendered=!rendered;render();});
  if(markdown)a.fill(bar,mode);
  wrap=a.button("",0,a.BLUE,()->{wrapped=!wrapped;render();});a.fill(bar,wrap);
  for(int step:new int[]{-1,1}){
   TextView button=a.button(step<0?"A−":"A+",0,INK,()->{
    size=Math.max(11,Math.min(25,size+step));render();
   });
   button.setContentDescription(step<0?"缩小字号":"放大字号");a.add(bar,button,48,44);
  }
  a.add(bar,a.ui.action("copy","复制正文",18,GREY,()->a.copyText(source)),44,44);
  for(int i=0;i<bar.getChildCount();i++)bar.getChildAt(i).setMinimumHeight(a.dp(44));
  render();
 }
 void render(){
  float fraction=sc.getChildCount()==0?0:sc.getScrollY()/(float)Math.max(1,sc.getChildAt(0).getHeight()-sc.getHeight());
  sc.removeAllViews();mode.setText(rendered?"看原文":"看排版");
  wrap.setVisibility(rendered?View.INVISIBLE:View.VISIBLE);wrap.setText(wrapped?"不换行":"自动换行");
  if(rendered){
   LinearLayout body=a.box(true);a.pad(body,12,12);
   new Markdown(a,false).render(body,source);scale(body);sc.addView(body);
  }else{
   TextView text=a.txt(source,size,INK,false);text.setTypeface(Typeface.MONOSPACE);
   a.pad(text,12,12);text.setTextIsSelectable(true);text.setLineSpacing(a.dp(3),1.06f);
   if(wrapped)sc.addView(text,-1,-2);
   else{HorizontalScrollView row=new HorizontalScrollView(a);text.setHorizontallyScrolling(true);row.addView(text);sc.addView(row);}
  }
  sc.post(()->sc.scrollTo(0,(int)(fraction*Math.max(0,sc.getChildAt(0).getHeight()-sc.getHeight()))));
 }
 void scale(View v){
  if(v instanceof TextView){
   TextView t=(TextView)v;t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,t.getTextSize()*size/15f);
  }else if(v instanceof ViewGroup){
   ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)scale(g.getChildAt(i));
  }
 }
}
