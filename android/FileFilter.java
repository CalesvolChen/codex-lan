package lan.codex.mobile;
import java.util.Locale;

final class FileFilter {
 static int kind(String name){
  int dot=name.lastIndexOf('.');
  if(dot<=name.lastIndexOf('/'))return 3;
  switch(name.substring(dot+1).toLowerCase(Locale.ROOT)){
   case "png":case "jpg":case "jpeg":case "webp":case "gif":case "bmp":case "heic":case "avif":return 1;
   case "mp4":case "m4v":case "mov":case "mkv":case "webm":case "avi":return 2;
   default:return 3;
  }
 }
 static boolean matches(String name,int tab,String lower){
  return (tab==0||kind(name)==tab)&&name.toLowerCase(Locale.ROOT).contains(lower);
 }
}
