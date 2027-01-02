package lan.codex.mobile;

import android.media.MediaDataSource;
import android.util.Base64;
import java.io.IOException;
import java.util.LinkedHashMap;
import org.json.JSONObject;

// MediaPlayer requests byte ranges as it probes, plays and seeks. Keep at most 4 MiB.
final class RangeVideo extends MediaDataSource {
 private static final int BLOCK=524288;
 private final Link connection; private Link link;
 private final JSONObject request;
 private final long size;
 private final LinkedHashMap<Long,byte[]> cache=new LinkedHashMap<>(8,0.75f,true);
 private String version;
 private volatile boolean closed;
 RangeVideo(Link connection,JSONObject item){
  this.connection=connection;
  request=item;size=item.optLong("size");
 }
 @Override public long getSize(){return size;}
 @Override public void close(){closed=true;}
 @Override public synchronized int readAt(long pos,byte[] buffer,int offset,int length)throws IOException{
  if(closed||pos<0)throw new IOException("closed");
  if(length==0)return 0;
  if(pos>=size)return -1;
  long start=pos-pos%BLOCK;
  byte[] bytes=cache.get(start);
  if(bytes==null)try{
   if(link==null){link=new Link(connection.base,connection.pin);link.token=connection.token;}
   JSONObject part=link.post("/media",new JSONObject(request.toString()).put("offset",start));
   String tag=part.getString("version");
   if(closed||part.getLong("size")!=size||version!=null&&!version.equals(tag))throw new IOException("changed");
   bytes=Base64.decode(part.getString("data"),0);
   if(bytes.length!=Math.min(BLOCK,size-start)||!Transfers.hash(bytes).equals(part.getString("check")))throw new IOException("chunk");
   version=tag;
   if(cache.size()>=8)cache.remove(cache.keySet().iterator().next());
   cache.put(start,bytes);
  }catch(Exception e){throw new IOException(e);}
  int within=(int)(pos-start),count=Math.min(length,bytes.length-within);
  System.arraycopy(bytes,within,buffer,offset,count);
  return count;
 }
}
