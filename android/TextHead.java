package lan.codex.mobile;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

final class TextHead {
 static final int LIMIT=150000;
 static boolean supported(String name){
  return name.toLowerCase(Locale.ROOT).matches(".*[.](txt|md|json|java|ts|js|py|html|csv|xml|css|kt|cs|rs|go|mjs|jsx|tsx|vue|swift|cpp|hpp|c|h|sql|yaml|yml|ps1|sh|toml|gradle|dart|bat|cmd|log|ini|cfg|conf|properties|ktx|kts|tsx|mts|cjs|rb|php|lua|r|xml|sh|zsh|diff|patch|rst|tex|proto|scss|less|svelte|ipynb|svg|jsonl)");
 }
 static String decode(byte[] bytes){
  int end=Math.min(LIMIT,bytes.length);
  if(end<bytes.length)while(end>0&&(bytes[end]&0xc0)==0x80)end--;
  return new String(bytes,0,end,StandardCharsets.UTF_8);
 }
}