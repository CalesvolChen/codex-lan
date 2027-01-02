package lan.codex.mobile;

import android.util.Xml;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.xmlpull.v1.XmlPullParser;

// No extraction, external resources or macros. Bound both expanded and rendered data.
final class ArchivePreview {
 static boolean handles(String name){return name.matches(".*[.](zip|docx|xlsx|pptx)");}
 static byte[] read(ZipFile zip,ZipEntry e,int max)throws IOException{
  if(e==null||e.getSize()<0||e.getSize()>max)throw new IOException();
  byte[] bytes=new byte[(int)e.getSize()];
  try(DataInputStream in=new DataInputStream(zip.getInputStream(e))){
   in.readFully(bytes);if(in.read()!=-1)throw new IOException();
  }
  return bytes;
 }
 static String office(ZipFile zip)throws Exception{
  StringBuilder out=new StringBuilder();int budget=8388608;
  Enumeration<? extends ZipEntry> it=zip.entries();
  while(it.hasMoreElements()){
   ZipEntry e=it.nextElement();
   if(!e.getName().matches("word/document.xml|ppt/slides/slide[0-9]+\\.xml|xl/(sharedStrings|worksheets/sheet[0-9]+)\\.xml"))continue;
   if(e.getSize()>budget||out.length()>140000){out.append("\n…其余内容请打开原件");break;}
   byte[] xml=read(zip,e,budget);budget-=xml.length;
   XmlPullParser p=Xml.newPullParser();
   p.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL,false);
   p.setInput(new ByteArrayInputStream(xml),null);
   out.append("\n").append(e.getName()).append("\n");
   for(int event=p.next();event!=XmlPullParser.END_DOCUMENT;event=p.next()){
    if(event==XmlPullParser.START_TAG&&("t".equals(p.getName())||"v".equals(p.getName())))out.append(p.nextText()).append(' ');
    if(event==XmlPullParser.END_TAG&&Arrays.asList("p","row","si").contains(p.getName()))out.append('\n');
    if(out.length()>150000)return out.substring(0,150000)+"\n…其余内容请打开原件";
   }
  }
  return out.toString();
 }
 static void open(Media media,File file,String name,int rev){
  Main a=media.a;
  media.worker.execute(()->{
   ArrayList<String> names=new ArrayList<>();String body="";
   boolean office=!name.toLowerCase(Locale.ROOT).endsWith(".zip");
   try(ZipFile zip=new ZipFile(file)){
    if(office)body=office(zip);
    else{
     Enumeration<? extends ZipEntry> it=zip.entries();
     while(it.hasMoreElements()&&names.size()<5000){
      ZipEntry e=it.nextElement();String path=e.getName();
      if(!e.isDirectory()&&!path.startsWith("/")&&!path.contains("\\")&&!path.contains("../"))names.add(path);
     }
    }
   }catch(Exception ignored){}
   String text=body;
   a.h.post(()->{
    if(a.version!=rev||!a.resumed||a.ws.locked)return;
    ContentPane pane=new ContentPane(a,name);
    ArrayList<String> labels=new ArrayList<>();labels.add("保存原文件");
    if(office&&file.length()<=16777216)labels.add("用其他应用打开");
    if(!text.trim().isEmpty())labels.add("查看文字摘录");
    int first=labels.size();labels.addAll(names);
    pane.rows(office?"Office 文档":names.size()>=5000?"压缩包 · 前 5000 项":"压缩包 · "+names.size()+" 项",labels.toArray(new String[0]),!office,i->{
     if(i==0){media.pendingFile=file;media.save(name,null);return;}
     if(i<first&&labels.get(i).equals("查看文字摘录")){a.files.document(name,text,false,null);return;}
     media.worker.execute(()->{
      try(ZipFile zip=new ZipFile(file)){
       String path=labels.get(i);
       byte[] data=i<first?Transfers.read(file):read(zip,zip.getEntry(path),8388608);
       a.h.post(()->{
        if(!pane.live()||!a.resumed||a.ws.locked)return;
        if(i<first)media.external(data,name);
        else if(TextHead.supported(path))a.files.document(path,new String(data,java.nio.charset.StandardCharsets.UTF_8),false,null);
        else media.preview(data,path.substring(path.lastIndexOf('/')+1),0);
       });
      }catch(Exception e){a.h.post(()->{if(pane.live())a.toast("条目过大或无法读取，请保存原文件");});}
     });
    });
   });
  });
 }
}
