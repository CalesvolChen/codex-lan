package lan.codex.mobile;

import java.io.IOException;
import java.security.cert.CertificateException;

public class HandoverTest {
 static class Device implements Handover.Network {
  long epoch;
  public long generation(){return epoch;}
  public boolean settling(){return epoch>0;}
  public boolean ready(){return true;}
 }
 static void failsOnce(String path,IOException error)throws Exception{
  Device phone=new Device();
  try{
   Handover.run(path,phone,()->{phone.epoch++;throw error;});
   throw new AssertionError(path);
  }catch(IOException expected){
   if(expected!=error||phone.epoch!=1)throw new AssertionError(path);
  }
 }
 public static void main(String[] args)throws Exception{
  for(String path:new String[]{"/send","/create","/decision","/answer","/selection","/queue","/unknown"})
   failsOnce(path,new IOException("response lost after acceptance"));
  failsOnce("/delivery",new javax.net.ssl.SSLHandshakeException("tls"));
  failsOnce("/info",new IOException("HTTP403"));
  failsOnce("/list",new IOException(new CertificateException()));
  for(String path:new String[]{"/list","/history","/machine","/info","/queue","/selection","/delivery"}){
   Device phone=new Device();
   int count=Handover.run(path,false,phone,()->{
    if(++phone.epoch==1)throw new IOException();
    return (int)phone.epoch;
   });
   if(count!=2)throw new AssertionError(path);
  }
  Device late=new Device(){
   int polls;
   public boolean settling(){if(++polls==3)epoch++;return epoch>0;}
  };
  if(!Handover.run("/info",late,()->{
   if(late.epoch==0)throw new IOException();
   return true;
  }))throw new AssertionError();
  Device phone=new Device();
  try{
   Handover.run("/info",phone,()->{phone.epoch++;throw new IOException();});
   throw new AssertionError();
  }catch(IOException expected){if(phone.epoch!=3)throw new AssertionError();}
  System.out.println("Handover OK");
 }
}
