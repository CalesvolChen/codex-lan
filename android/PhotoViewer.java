package lan.codex.mobile;

import android.app.Dialog;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.List;
import org.json.JSONObject;

final class PhotoViewer {
 final Media media;
 final Main a;
 final Dialog dialog;
 final List<JSONObject> images;
 final FrameLayout root,stage;
 final LinearLayout toolbar;
 final PhotoPager pager;
 final TextView title,save;
 final ImageView share;
 volatile int ticket;
 byte[] data;
 String name;
 JSONObject source;
 ImageView origin;
 Figures.Zoom current;
 android.animation.ValueAnimator transition;
 boolean closing;
 final int backdrop;
 float opacity=1;
 void shade(float f){
  opacity=f;root.setBackgroundColor((backdrop&0xffffff)|(Math.round(255*f)<<24));toolbar.setAlpha(f*f);
 }
 void restore(){if(origin!=null)origin.setAlpha(1f);}
 void leave(){
  if(closing)return;
  closing=true;pager.cancel();travel(false);
 }
 void travel(boolean opening){
  Figures.Zoom z=current;
  if(transition!=null){transition.removeAllListeners();transition.cancel();}
  if(z==null||z.getWidth()==0||origin==null||!origin.getGlobalVisibleRect(new Rect())||
     !android.animation.ValueAnimator.areAnimatorsEnabled()){
   if(opening){shade(1);if(z!=null)z.setAlpha(1);}else dialog.dismiss();return;
  }
  z.stopMotion();
  int[] src=new int[2],dst=new int[2];origin.getLocationOnScreen(src);stage.getLocationOnScreen(dst);
  float cx=z.getWidth()/2f,cy=z.getHeight()/2f;
  float small=origin.getWidth()/(z.base*z.bitmap.getWidth());
  float dx=src[0]+origin.getWidth()/2f-dst[0]-cx,dy=src[1]+origin.getHeight()/2f-dst[1]-cy;
  float startX=opening?dx:z.getTranslationX(),startY=opening?dy:z.getTranslationY();
  float startScale=opening?small:z.getScaleX(),startShade=opening?0:opacity;
  float startZoom=z.scale,startLeft=z.x,startTop=z.y;
  origin.setAlpha(0f);z.setAlpha(1);z.setEnabled(false);
  transition=android.animation.ValueAnimator.ofFloat(0,1);
  transition.setDuration(opening?265:225);
  transition.setInterpolator(new android.view.animation.PathInterpolator(.22f,.72f,.22f,1));
  transition.addUpdateListener(anim->{
   float t=(float)anim.getAnimatedValue(),u=1-t;
   float scale=u*startScale+t*(opening?1:small);
   z.setScaleX(scale);z.setScaleY(scale);
   z.setTranslationX(u*startX+t*(opening?0:dx));z.setTranslationY(u*startY+t*(opening?0:dy));
   if(!opening&&startZoom>1){
    z.scale=u*startZoom+t;z.x=u*startLeft+t*(cx-z.base*z.bitmap.getWidth()/2);
    z.y=u*startTop+t*(cy-z.base*z.bitmap.getHeight()/2);z.invalidate();
   }
   shade(u*startShade+(opening?t:0));
  });
  transition.addListener(new android.animation.AnimatorListenerAdapter(){
   public void onAnimationEnd(android.animation.Animator anim){
    transition=null;if(opening)z.setEnabled(true);else dialog.dismiss();
   }
  });
  transition.start();
 }

 PhotoViewer(Media media,List<JSONObject> images){
  this.media=media;this.images=images;a=media.a;
  dialog=new Dialog(a,android.R.style.Theme_Translucent_NoTitleBar);
  Window window=dialog.getWindow();
  window.setWindowAnimations(0);window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
  if(!a.ws.get("lock").isEmpty())window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  backdrop=Main.dark?0xff1b1c20:0xfff8f9fb;
  root=new FrameLayout(a);root.setBackgroundColor(backdrop);
  root.setOnApplyWindowInsetsListener((v,i)->{
   v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
  });
  LinearLayout column=a.box(true);root.addView(column,-1,-1);
  toolbar=a.box(false);a.pad(toolbar,8,6);
  a.add(toolbar,a.ui.action("back","返回",23,Main.INK,this::leave),48,48);
  title=a.txt("",14,Main.INK,false);a.one(title);a.pad(title,8,0);a.fill(toolbar,title);
  share=a.ui.action("share","分享",21,Main.INK,()->media.share(name,data));a.add(toolbar,share,48,48);
  save=a.button("保存",0,Main.INK,()->media.save(name,data));save.setTextSize(15);a.add(toolbar,save,56,48);
  if(images!=null&&!images.isEmpty()&&images.get(0).optBoolean("album"))
   a.add(toolbar,a.ui.action("chat","定位原消息",20,Main.INK,()->Album.locate(a,source)),44,48);
  column.addView(toolbar);pager=new PhotoPager(a,this);stage=pager.page;a.fill(column,pager);
  dialog.setOnKeyListener((d,key,e)->{
   if(key!=KeyEvent.KEYCODE_BACK)return false;
   if(e.getAction()==KeyEvent.ACTION_UP)leave();return true;
  });
  dialog.setContentView(root);Drawer.edgeToEdge(window);dialog.setOnDismissListener(d->{
   if(transition!=null){transition.removeAllListeners();transition.cancel();}
   restore();ticket++;data=null;stage.removeAllViews();if(media.previewDialog==dialog)media.previewDialog=null;
  });
 }
 void open(JSONObject item){
  media.close();media.previewDialog=dialog;dialog.show();dialog.getWindow().setLayout(-1,-1);load(item);
 }
 void controls(boolean ready){
  for(View button:new View[]{share,save}){button.setEnabled(ready);button.setAlpha(ready?1:.35f);}
 }
 Bitmap preview(JSONObject item){
  java.lang.ref.WeakReference<ImageView> ref=media.origins.get(item);
  ImageView thumb=ref==null?null:ref.get();
  if(thumb!=null&&thumb.getDrawable() instanceof android.graphics.drawable.BitmapDrawable)
   return ((android.graphics.drawable.BitmapDrawable)thumb.getDrawable()).getBitmap();
  if(item.optBoolean("album"))return media.thumbnails.get("album:"+a.version+":"+item.optString("id")+":"+item.optLong("pos")+":"+item.optInt("index")+":"+item.optLong("size"));
  Bitmap b=media.thumbnails.get(a.version+":false:"+item);
  return b!=null?b:media.thumbnails.get(a.version+":true:"+item);
 }
 void switchTo(JSONObject item){
  if(Clip.video(item.optString("name"))||item.optLong("size")>16777216){
   dialog.dismiss();media.fetch("/media",item,item.optString("name"),true,images);
  }else load(item);
 }
 void load(JSONObject item){
  source=item;boolean first=ticket==0;
  restore();current=null;
  java.lang.ref.WeakReference<ImageView> ref=media.origins.get(item);origin=ref==null?null:ref.get();
  if(first&&origin!=null)shade(0);
  int token=++ticket,rev=a.version,pos=images==null?-1:images.indexOf(item);
  Link link=a.link;name=item.optString("name");data=null;controls(false);
  String label=item.optString("displayName",name);
  title.setText(pos>=0&&images.size()>1?(pos+1)+" / "+images.size()+("图片".equals(label)?"":"   "+label):label);
  stage.removeAllViews();
  Bitmap placeholder=first?null:preview(item);
  if(placeholder!=null){
   ImageView picture=new ImageView(a);picture.setImageBitmap(placeholder);
   picture.setScaleType(ImageView.ScaleType.FIT_CENTER);stage.addView(picture,-1,-1);
  }
  Runnable wait=()->{
   if(token==ticket&&dialog.isShowing()){
    shade(1);
    ProgressBar spinner=new ProgressBar(a);spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(a.BLUE));
    spinner.setContentDescription("加载图片");
    stage.addView(spinner,new FrameLayout.LayoutParams(a.dp(32),a.dp(32),Gravity.CENTER));
   }
  };
  a.h.postDelayed(wait,350);
  media.worker.execute(()->{
   try{
    if(ticket!=token)return;
    byte[] bytes=media.image(link,item,rev,()->ticket==token&&a.version==rev&&a.link==link);
    if(ticket!=token)return;
    Bitmap bitmap=media.decode(bytes,3200);
    if(bitmap==null)throw new java.io.IOException();
    a.h.post(()->{
     a.h.removeCallbacks(wait);if(!active(token,rev,link))return;
     data=bytes;controls(true);
     Figures.Zoom zoom=new Figures.Zoom(a,bitmap);
     current=zoom;zoom.dismiss=this::leave;
     zoom.fade=this::shade;
     zoom.tap=()->{
      if(current!=zoom||closing)return;
      toolbar.setVisibility(toolbar.isShown()?View.GONE:View.VISIBLE);
      if(toolbar.isShown())a.ui.intro(toolbar,0,-6);
     };
     stage.removeAllViews();stage.addView(zoom,-1,-1);
     if(first&&origin!=null&&opacity==0){
      zoom.setAlpha(0);zoom.addOnLayoutChangeListener(new View.OnLayoutChangeListener(){
       public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob){
        v.removeOnLayoutChangeListener(this);if(!closing)travel(true);
       }
      });
     }else shade(1);
    });
   }catch(Exception error){
    a.h.post(()->{
     a.h.removeCallbacks(wait);if(!active(token,rev,link))return;
     shade(1);stage.removeAllViews();TextView retry=a.button("图片加载失败，轻点重试",0,Main.INK,()->load(item));
     stage.addView(retry,new FrameLayout.LayoutParams(-1,a.dp(60),Gravity.CENTER));
    });
   }
  });
 }
 boolean active(int token,int rev,Link link){
  if(ticket!=token||!dialog.isShowing())return false;
  if(a.ws.locked||a.version!=rev||link!=a.link){dialog.dismiss();return false;}
  return true;
 }
}
