package lan.codex.mobile;

public class PopupBoundsTest {
 public static void main(String[] args){
  // The keyboard recedes while the button stays near the visible bottom.
  for(int width:new int[]{205,256,292,368}){
   int previous=-1;
   for(int h=410;h<=844;h+=7){
    int top=h-62;
    PopupBounds p=new PopupBounds(390,h,292,top,336,top+44,width,360,8,6,false);
    assert p.y+p.height==top-6;
    assert p.y>=previous&&p.x>=8&&p.x+width<=382;
    previous=p.y;
   }
  }
  PopupBounds stop=new PopupBounds(390,800,330,730,370,770,292,200,8,6);
  assert stop.x+292==370&&stop.y+stop.height==724;
  PopupBounds more=new PopupBounds(1164,740,1110,4,1154,48,368,460,8,6);
  assert more.x==786&&more.y==54;
  PopupBounds side=new PopupBounds(1164,740,80,330,120,370,368,460,8,6);
  assert side.x==126&&side.y==120;
  PopupBounds pin=new PopupBounds(3200,1990,50,600,335,716,1012,1353,22,17,false);
  assert pin.x==50&&pin.y==733&&pin.y+pin.height==1968;
  PopupBounds low=new PopupBounds(1164,740,80,540,160,590,368,440,8,6,false);
  assert low.x==80&&low.y+low.height==534;
  for(int w:new int[]{320,390,1164})for(int h:new int[]{280,480,800})
   for(int x=0;x<=w-44;x+=19)for(int y=0;y<=h-44;y+=13){
    PopupBounds p=new PopupBounds(w,h,x,y,x+44,y+44,292,400,8,6);
    assert p.x>=8&&p.x+292<=w-8&&p.y>=8&&p.y+p.height<=h-8;
    assert p.x>=x+50||p.x+292<=x-6||p.y>=y+50||p.y+p.height<=y-6;
   }
 }
}
