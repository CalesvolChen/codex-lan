package lan.codex.mobile;
import android.util.Base64;
import org.json.*;
import java.util.*;
import java.io.*;
import java.security.*;
import java.util.function.*;

final class TransferWire {
 static JSONObject obj(Object... pairs)throws JSONException{
  JSONObject o=new JSONObject();for(int i=0;i<pairs.length;i+=2)o.put((String)pairs[i],pairs[i+1]);return o;
 }
 static String hex(byte[] data){
  StringBuilder s=new StringBuilder();for(byte b:data)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();
 }
 static String hash(byte[] bytes)throws Exception{return hex(MessageDigest.getInstance("SHA-256").digest(bytes));}
 interface Progress {void sent(int percent,long rate,long eta);}
 static void upload(Link l,JSONObject file,InputStream s,byte[] buf,Progress progress)throws Exception{
   long size=file.getLong("size");String key=file.getString("digest");
   long pos=l.post("/chunk",file).getLong("offset");
   if(pos<0||pos>size)throw new IOException("invalid upload offset");
   {
    long skip=pos;while(skip>0){int n=s.read(buf,0,(int)Math.min(skip,buf.length));if(n<=0)throw new EOFException();skip-=n;}
    long started=android.os.SystemClock.elapsedRealtime();long base=pos;
    while(pos<size){
     int n=0;while(n<Math.min(buf.length,size-pos)){int read=s.read(buf,n,(int)Math.min(size-pos,buf.length)-n);if(read<0)throw new EOFException();n+=read;}
     byte[] chunk=Arrays.copyOf(buf,n);
     long end=l.post("/chunk",obj("id",file.optString("id"),"digest",key,"size",size,"offset",pos,"data",Base64.encodeToString(chunk,Base64.NO_WRAP|Base64.URL_SAFE),"check",hash(chunk))).getLong("offset");
     if(end!=pos+n)throw new IOException("offset");
     pos=end;int percent=(int)(pos*100L/size);
     long rate=(pos-base)*1000L/Math.max(1,android.os.SystemClock.elapsedRealtime()-started);
     if(progress!=null)progress.sent(percent,rate,(size-pos)/Math.max(1,rate));
    }
   }
 }
 static File download(Link l,JSONObject b,File file,String version,Consumer<String> save,BooleanSupplier valid)throws Exception{
  return download(l,b,file,version,save,valid,"/media");
 }
 static File download(Link l,JSONObject b,File file,String version,Consumer<String> save,BooleanSupplier valid,String route)throws Exception{
  long offset=0;
  try(RandomAccessFile out=new RandomAccessFile(file,"rw")){
   while(true){
    if(!valid.getAsBoolean())throw new InterruptedIOException();
    JSONObject page=l.post(route,new JSONObject(b.toString()).put("offset",offset));
    long size=page.getLong("size");if(size<0)throw new IOException("size");
    String tag=page.getString("version");
    if(offset==0){
     if(!version.equals(tag)||out.length()>size){out.setLength(0);version=tag;save.accept(tag);}
     else if(out.length()==size)return file;
     else if(out.length()>0){offset=out.length();continue;}
    }
    if(!tag.equals(version))throw new IOException("changed");
    byte[] data=Base64.decode(page.getString("data"),0);
    if(data.length!=Math.min(size-offset,524288)||!hash(data).equals(page.getString("check")))throw new IOException("chunk");
    if(offset%8388608==0&&file.getUsableSpace()<data.length+33554432L)throw new IOException("space");
    out.seek(offset);out.write(data);offset+=data.length;
    if(size==0)break;
    if(l.progress!=null&&(offset==size||offset*100L/size!=(offset-data.length)*100L/size))l.progress.update((int)(offset*100L/size));
    if(offset==size)break;
   }
  }
  return file;
 }
}
