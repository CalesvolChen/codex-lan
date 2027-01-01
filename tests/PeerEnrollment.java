package lan.codex.mobile;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

// Only synthetic data from the lab's anonymous pipes, never an Android account.
public final class PeerEnrollment {
 public static void main(String[] args)throws Exception{
  if(System.console()!=null||args.length!=0)throw new IllegalArgumentException("Expected lab pipes");
  BufferedReader input=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.US_ASCII));
  String request=ComputerPolicy.request(input.readLine(),input.readLine());
  if(request.isEmpty())throw new IllegalArgumentException("Invalid lab invitation");
  System.out.print(request);
 }
}
