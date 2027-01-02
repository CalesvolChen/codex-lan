package lan.codex.mobile;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;

// Keep normal scrolling, tab swipes and short taps with their original views.
// Android's long click only arms a drag. A stationary release owns the menu.
final class DeckDrag {
 final ChatDeck deck;
 DeckDrag(ChatDeck deck){this.deck=deck;}
 float x,y;
 boolean down;
 View pending;
 JSONObject row;
 Runnable menu;
 Preview preview;
 void bind(View v,JSONObject item,Runnable action){
  v.setOnTouchListener((source,e)->{
   if(e.getActionMasked()==MotionEvent.ACTION_DOWN&&down&&item!=null&&!item.optBoolean("archived")&&item.optString("folder").isEmpty())pending=source;
   else if(pending==source&&e.getActionMasked()==MotionEvent.ACTION_CANCEL)pending=null;
   return false;
  });
  v.setOnLongClickListener(source->{
   Main a=deck.a;
   if(!down||!deck.wide()||!deck.active()||item==null||item.optBoolean("archived")||!item.optString("folder").isEmpty()){
    if(action!=null)action.run();
    return action!=null;
   }
   if(a.ws.locked||!a.resumed)return false;
   pending=null;menu=action;row=item;
   source.getParent().requestDisallowInterceptTouchEvent(true);
   return true;
  });
 }
 void cancel(){
  down=false;pending=null;row=null;menu=null;
  if(preview!=null){
   preview.remove();preview=null;
   if(deck.drawer!=null)deck.drawer.setAlpha(1);
  }
 }
 boolean handle(MotionEvent e){
  int type=e.getActionMasked();
  if(type==MotionEvent.ACTION_DOWN){
   cancel();down=true;x=e.getRawX();y=e.getRawY();return false;
  }
  // Dispatch a completed hold before TabSwipe can consume its first move.
  // A scroll that started before the hold threshold stays with its original view.
  if(pending!=null&&row==null&&type==MotionEvent.ACTION_MOVE&&e.getPointerCount()==1){
   View v=pending;
   if(!v.isAttachedToWindow())pending=null;
   else if(e.getEventTime()-e.getDownTime()>=ViewConfiguration.getLongPressTimeout()||
           (e.getEventTime()-e.getDownTime()>=260&&e.getRawX()-x>ViewConfiguration.get(deck.a).getScaledTouchSlop()
            &&e.getRawX()-x>Math.abs(e.getRawY()-y)*1.35f)){
    pending=null;v.cancelLongPress();v.performLongClick();
   }else if(Math.hypot(e.getRawX()-x,e.getRawY()-y)>ViewConfiguration.get(deck.a).getScaledTouchSlop())pending=null;
  }
  if(row==null){
   if(type==MotionEvent.ACTION_UP||type==MotionEvent.ACTION_CANCEL||e.getPointerCount()>1){down=false;pending=null;}
   return false;
  }
  Main a=deck.a;
  boolean aborted=e.getPointerCount()!=1||type==MotionEvent.ACTION_CANCEL||!deck.active()||!a.resumed||a.ws.locked;
  if(!aborted){
   if(preview==null&&Math.hypot(e.getRawX()-x,e.getRawY()-y)>ViewConfiguration.get(a).getScaledTouchSlop()){
    preview=new Preview(a);
    if(deck.drawerOpen())deck.drawer.setAlpha(0);
   }
   if(preview!=null)preview.position(e.getRawX(),e.getRawY());
   if(type!=MotionEvent.ACTION_UP)return true;
  }
  MotionEvent stop=MotionEvent.obtain(e);stop.setAction(MotionEvent.ACTION_CANCEL);
  a.cancelTouch(stop);stop.recycle();
  JSONObject item=row;Preview drop=preview;Runnable action=menu;
  cancel();
  if(!aborted){
   if(drop==null){if(action!=null)action.run();}
   else if(drop.target!=null)deck.place(item,drop.target,drop.edge);
  }
  if(a.sidebar!=null)a.sidebar.update();
  return true;
 }
 // The drop targets are static for the gesture. Move the small title chip
 // separately so a pointer sample doesn't re-record a screenful of highlights.
 final class Preview extends View {
  final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
  final Main a;
  final int[] origin=new int[2];
  final String id=row.optString("id");
  final TextView chip;
  final java.util.ArrayList<Pane> panes=new java.util.ArrayList<>(3);
  ChatTabs.Group target;
  int edge;
  final int lift;

  final class Pane {
   final ChatTabs.Group group;
   final RectF bounds,center,left,right;
   final String label;
   Pane(ChatTabs.Group g,View v){
    group=g;
    int[] p=new int[2];v.getLocationOnScreen(p);
    int x=p[0]-origin[0],y=p[1]-origin[1];
    bounds=new RectF(x,y,x+v.getWidth(),y+v.getHeight());
    float top=y+a.dp(48);
    boolean split=deck.solo==null&&deck.tabs.canSplit(id,g,deck.limit());
    float side=split?bounds.width()*ChatTabs.EDGE:0;
    center=rect(bounds.left+side,top,bounds.right-side,bounds.bottom);
    left=split?rect(bounds.left,top,bounds.left+side,bounds.bottom):null;
    right=split?rect(bounds.right-side,top,bounds.right,bounds.bottom):null;
    ChatTabs.Group from=deck.tabs.owner(id);
    label=from==null?"新增标签":from==g?"保留在本栏":"移入本栏";
   }
   RectF rect(float l,float t,float r,float b){
    RectF rect=new RectF(l,t,r,b);rect.inset(a.dp(4),a.dp(5));return rect;
   }
  }
  Preview(Main owner){
   super(owner);a=owner;lift=a.dp(56);
   a.frame.getLocationOnScreen(origin);
   for(ChatTabs.Group g:deck.columns.keySet())panes.add(new Pane(g,deck.columns.get(g)));
   paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(a.dp(14));
   chip=a.txt(row.optString("title"),14,a.WHITE,true);a.one(chip);
   a.pad(chip,15,0);chip.setGravity(Gravity.CENTER);chip.setBackground(a.bg(a.INK,21));
   chip.measure(MeasureSpec.makeMeasureSpec(a.dp(202),MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(a.dp(42),MeasureSpec.EXACTLY));
   chip.layout(0,0,chip.getMeasuredWidth(),chip.getMeasuredHeight());
   layout(0,0,a.frame.getWidth(),a.frame.getHeight());
   ViewGroupOverlay overlay=a.frame.getOverlay();overlay.add(this);overlay.add(chip);
   if(android.animation.ValueAnimator.areAnimatorsEnabled()){
    chip.setScaleX(.94f);chip.setScaleY(.94f);
    chip.animate().scaleX(1).scaleY(1).setInterpolator(Ui.EASE).setDuration(110);
   }
  }
  void remove(){
   chip.animate().cancel();
   ViewGroupOverlay overlay=a.frame.getOverlay();overlay.remove(chip);overlay.remove(this);
  }
  void position(float rawX,float rawY){
   float px=rawX-origin[0],py=rawY-origin[1];
   chip.setTranslationX(Math.max(0,Math.min(getWidth()-chip.getWidth(),px-chip.getWidth()*.5f)));
   chip.setTranslationY(Math.max(0,Math.min(getHeight()-chip.getHeight(),py-lift-chip.getHeight()*.5f)));
   ChatTabs.Group next=null;int side=0;
   if(getWidth()==a.frame.getWidth()&&getHeight()==a.frame.getHeight()){
    for(int i=0;i<panes.size();i++){
     Pane p=panes.get(i);RectF b=p.bounds;
     if(!b.contains(px,py))continue;
     next=p.group;
     if(p.left!=null)side=ChatTabs.edge(px-b.left,py-b.top,b.width(),a.dp(48));
     break;
    }
   }
   if(next!=target||side!=edge){target=next;edge=side;invalidate();}
  }
  void zone(Canvas c,RectF rect,String label,boolean active){
   int r=a.dp(14);
   paint.setColor(a.ui.mix(a.ui.panel,a.BLUE,active?.14f:.018f));paint.setAlpha(active?224:196);
   c.drawRoundRect(rect,r,r,paint);
   paint.setStyle(Paint.Style.STROKE);paint.setColor(active?a.BLUE:a.ui.line);paint.setStrokeWidth(a.dp(active?2:1));
   c.drawRoundRect(rect,r,r,paint);paint.setStyle(Paint.Style.FILL);
   paint.setColor(active?a.BLUE:a.INK);
   c.drawText(label,rect.centerX(),rect.centerY()+a.dp(5),paint);
  }
  protected void onDraw(Canvas c){
   for(Pane p:panes){
    if(p.left!=null){
     zone(c,p.left,"左分栏",p.group==target&&edge<0);
     zone(c,p.right,"右分栏",p.group==target&&edge>0);
    }
    zone(c,p.center,p.label,p.group==target&&edge==0);
   }
  }
 }
}
