package vn.transport.backend.wallet;

import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/** Full length AES-CMAC, NIST SP 800-38B. Keys are dedicated to this protocol. */
public final class AesCmac {
 private AesCmac() { }
 private static void doubleBlock(byte[] b) {
  int carry=0;
  for(int i=15;i>=0;i--){int n=b[i]&255;b[i]=(byte)((n<<1)|carry);carry=n>>>7;}
  b[15]^=(byte)(carry*0x87);
 }
 public static byte[] compute(byte[] key,byte[] message) {
  byte[] sub=null,chain=new byte[16],block=new byte[16];
  try {
   Cipher aes=Cipher.getInstance("AES/ECB/NoPadding");aes.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"));
   sub=aes.doFinal(new byte[16]);doubleBlock(sub);
   boolean complete=message.length>0&&message.length%16==0;
   if(!complete)doubleBlock(sub);
   int blocks=Math.max(1,(message.length+15)/16);
   for(int n=0;n<blocks;n++){
    Arrays.fill(block,(byte)0);int at=n*16,count=Math.min(16,message.length-at);
    if(count>0)System.arraycopy(message,at,block,0,count);
    if(n==blocks-1){if(!complete)block[count]=(byte)0x80;for(int j=0;j<16;j++)block[j]^=sub[j];}
    for(int j=0;j<16;j++)block[j]^=chain[j];
    byte[] next=aes.doFinal(block);Arrays.fill(chain,(byte)0);chain=next;
   }
   return chain.clone();
  }catch(java.security.GeneralSecurityException e){throw new IllegalStateException("AES-CMAC unavailable",e);}
  finally{if(sub!=null)Arrays.fill(sub,(byte)0);Arrays.fill(chain,(byte)0);Arrays.fill(block,(byte)0);}
 }
}
