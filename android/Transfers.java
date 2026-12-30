package lan.codex.mobile;
import java.io.*;
import java.util.*;
import java.security.*;
import org.json.*;
import android.net.Uri;
import android.util.Base64;
import static lan.codex.mobile.Workspace.obj;

final class Transfers {
 static String hex(byte[] data){return TransferWire.hex(data);}
 static String hash(byte[] bytes)throws Exception{return TransferWire.hash(bytes);}
 static InputStream open(Main a,Composer.Part f)throws Exception{
  if(f.bytes!=null)return new ByteArrayInputStream(f.bytes);
  return a.getContentResolver().openInputStream(f.uri);
 }
 static JSONArray upload(Main a,Link l,List<Composer.Part> parts)throws Exception{
  int total=0,rev=a.version;JSONArray result=new JSONArray();byte[] buf=new byte[524288];
  for(Composer.Part f:parts){
   Transit.Job job=a.transit.new Job(f.name,a.thread,null,true);
   try{
   int size=0;MessageDigest digest=MessageDigest.getInstance("SHA-256");
   try(InputStream s=open(a,f)){for(int n;(n=s.read(buf))!=-1;){if(!job.proceed())throw new InterruptedIOException("cancel");size+=n;if((total+=n)>104857600)throw new IOException("size");digest.update(buf,0,n);}}
   if(size<=0)throw new IOException("empty");String key=hex(digest.digest());
   JSONObject file=obj("digest",key,"name",f.name,"size",size,"image",f.image);
   try(InputStream input=open(a,f)){
    TransferWire.upload(l,file,input,buf,(percent,rate,eta)->{
     String info=android.text.format.Formatter.formatShortFileSize(a,rate)+"/s · 约 "+eta+" 秒";
     job.detail=percent+"% · "+info;
     a.h.post(()->{if(a.version==rev&&a.sending)a.status.setText("上传 "+percent+"% · 点此管理");});
     if(!job.proceed())throw new java.util.concurrent.CancellationException();
    });
   }
   if(!job.proceed())throw new InterruptedIOException("cancel");
   result.put(file);job.finish("已上传");
   }catch(Exception e){job.finish("上传失败");if(job.cancel||e instanceof java.util.concurrent.CancellationException)throw new IOException("cancel");throw e;}
  }
  return result;
 }
 static String cacheKey(Link l,JSONObject b)throws Exception{
  return "lan-"+hash((l.pin+":"+b.optString("id")+":"+b.optLong("pos")+":"+b.optInt("index")+":"+b.optString("name")+b.optString("projectPath","")).getBytes("UTF-8"));
 }
 static File download(Main a,Link l,JSONObject b,java.util.function.BooleanSupplier valid)throws Exception{
  String key=cacheKey(l,b);
  File file=new File(a.getCacheDir(),key+".part");
  return TransferWire.download(l,b,file,a.ws.get(key),tag->a.ws.put(key,tag),valid);
 }
 static byte[] read(File file)throws Exception{
  if(file.length()>16777216)throw new IOException("size");
  try(DataInputStream s=new DataInputStream(new FileInputStream(file))){byte[] b=new byte[(int)file.length()];s.readFully(b);return b;}
 }
 static void copy(InputStream in,OutputStream out)throws IOException{
  byte[] buf=new byte[65536];for(int n;(n=in.read(buf))!=-1;)out.write(buf,0,n);
 }
}
