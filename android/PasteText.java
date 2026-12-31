package lan.codex.mobile;

final class PasteText {
 static boolean asFile(CharSequence text){
  if(text==null)return false;
  int lines=1,chars=0;
  for(int i=0;i<text.length();){
   int c=Character.codePointAt(text,i);
   i+=Character.charCount(c);
   if(++chars>=1000)return true;
   if(c=='\r'||c=='\n'&&(i<2||text.charAt(i-2)!='\r')){
    if(++lines>=12)return true;
   }
  }
  return false;
 }
}
