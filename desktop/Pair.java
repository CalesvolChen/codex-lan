import com.google.zxing.*;
import com.google.zxing.qrcode.QRCodeWriter;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;
class Pair {
 public static void main(String[] args) throws Exception {
  String code=new BufferedReader(new InputStreamReader(System.in)).readLine();
  var m=new QRCodeWriter().encode(code,BarcodeFormat.QR_CODE,560,560);
  var image=new BufferedImage(560,560,BufferedImage.TYPE_INT_RGB);
  for(int x=0;x<560;x++)for(int y=0;y<560;y++)image.setRGB(x,y,m.get(x,y)?0x111827:0xffffff);
  var pixels=image.getRGB(0,0,560,560,null,0,560);
  var source=new RGBLuminanceSource(560,560,pixels);
  var bitmap=new BinaryBitmap(new com.google.zxing.common.HybridBinarizer(source));
  if(!code.equals(new com.google.zxing.qrcode.QRCodeReader().decode(bitmap).getText()))throw new IOException();
  ImageIO.write(image,"png",new File(args[0]));
 }
}

