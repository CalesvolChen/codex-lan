package lan.codex.mobile;

import java.io.IOException;
import java.security.cert.CertificateException;
import javax.net.ssl.SSLPeerUnverifiedException;

final class Handover {
 interface Request<T>{ T execute() throws Exception; }
 interface Network {
  long generation();
  boolean settling();
  boolean ready();
 }
 static boolean read(String path){
  return "/info".equals(path)||"/machine".equals(path)||"/list".equals(path)||"/history".equals(path);
 }
 static <T> T run(String path,Network network,Request<T> request)throws Exception{
  // Writes may wait before dispatch. Never replay a possibly accepted operation.
  if(!read(path)){
   if("/send".equals(path)||"/create".equals(path))awaitRoute(network);
   return request.execute();
  }
  long start=System.nanoTime();
  for(int attempt=0;;attempt++){
   awaitRoute(network);
   long before=network.generation();
   try{return request.execute();}
   catch(IOException e){
    if(attempt>=2||String.valueOf(e.getMessage()).startsWith("HTTP"))throw e;
    for(Throwable t=e;t!=null;t=t.getCause())
     if(t instanceof CertificateException||t instanceof SSLPeerUnverifiedException)throw e;
    // A socket can fail slightly before Android posts the default-network callback.
    for(int i=0;i<16&&before==network.generation()&&!network.settling();i++)Thread.sleep(50);
    if(before==network.generation()&&!network.settling()||System.nanoTime()-start>8000000000L)throw e;
    Thread.sleep(150L*(attempt+1));
   }
  }
 }
 static void awaitRoute(Network network)throws InterruptedException{
  for(int i=0;i<24&&network.settling()&&!network.ready();i++)Thread.sleep(50);
 }
}
