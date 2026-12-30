package lan.codex.mobile;

import java.util.*;
import java.util.regex.*;

final class FormulaText {
 static final String OPEN="\ue045",CLOSE="\ue046";
 static final Pattern token=Pattern.compile(OPEN+"([0-9]+)"+CLOSE);
 static final Pattern start=Pattern.compile("(?m)^[ \\t]{0,3}(\u0060{3,}|~{3,})[^\\n]*|\u0060+|\\\\[\\[(]|\\$\\$?");
 final ArrayList<String> values=new ArrayList<>();
 String parse(String s){
  values.clear();
  if(s.contains(OPEN)||s.indexOf('$')<0&&!s.contains("\\[")&&!s.contains("\\("))return s;
  StringBuilder out=new StringBuilder();int last=0,pos=0;
  Matcher m=start.matcher(s);
  while(pos<s.length()&&m.find(pos)){
   int p=m.start();String mark=m.group();pos=m.end();
   if(m.group(1)!=null){
    String fence=m.group(1);
    Matcher end=Pattern.compile("(?m)^[ \\t]{0,3}"+fence.charAt(0)+"{"+fence.length()+",}[ \\t]*$").matcher(s);
    if(!end.find(pos))break;
    pos=end.end();continue;
   }
   if(mark.charAt(0)==96){int end=s.indexOf(mark,pos);if(end>=0)pos=end+mark.length();continue;}
   if(p>0&&s.charAt(p-1)=='\\')continue;
   boolean display=mark.equals("$$")||mark.equals("\\[");
   String close=mark.equals("\\[")?"\\]":mark.equals("\\(")?"\\)":mark;
   if(mark.equals("$")&&(pos==s.length()||Character.isWhitespace(s.charAt(pos))))continue;
   int end=s.indexOf(close,pos);
   // Some generated inline equations open with \( and close with a single $.
   // Only recover on the same line, after unmistakable TeX, at a text boundary.
   if(mark.equals("\\(")){
    int dollar=s.indexOf('$',pos);
    if(dollar>pos&&(end<0||dollar<end)&&dollar-pos<1024&&
       (dollar+1==s.length()||"。，、：；！？,.!?;: \t\n".indexOf(s.charAt(dollar+1))>=0)){
     String candidate=s.substring(pos,dollar);
     if(!candidate.contains("\n")&&!candidate.contains("\\(")&&!candidate.endsWith("\\")&&
        (candidate.contains("\\frac")||candidate.contains("\\sqrt")||candidate.matches(".*=.*[\\^_].*"))){
      end=dollar;close="$";
     }
    }
   }
   while(end>=0&&s.charAt(end-1)=='\\'&&mark.startsWith("$"))end=s.indexOf(close,end+1);
   if(end<=pos||end-pos>6000)continue;
   String part=s.substring(pos,end);
   if(!display&&part.contains("\n"))continue;
   if(mark.equals("$")&&(Character.isWhitespace(s.charAt(end-1))||end+1<s.length()&&Character.isDigit(s.charAt(end+1))))continue;
   if(part.trim().isEmpty())continue;
   out.append(s,last,p);
   if(display)out.append("\n\n");
   out.append(OPEN).append(values.size()).append(CLOSE);
   if(display)out.append("\n\n");
   values.add(part.trim());pos=last=end+close.length();
  }
  return out.append(s.substring(last)).toString();
 }
 String get(Matcher m){
  try{return values.get(Integer.parseInt(m.group(1)));}catch(Exception e){return null;}
 }
}

