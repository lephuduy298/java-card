import java.util.*;
import java.nio.*;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import javacard.framework.JCSystem;
import javacard.security.KeyBuilder;
import javacard.security.RandomData;
import javacardx.crypto.Cipher;

/** Installation/SELECT remain usable when optional crypto resources cannot be created. */
public final class InitializationChecks {
 static void clearFault(){KeyBuilder.unavailableType=0;Cipher.unavailableAlgorithm=0;Cipher.unavailableAlgorithm2=0;Cipher.failNextRsa=false;RandomData.unavailable=false;JCSystem.unavailableLength=0;javacard.security.MessageDigest.unavailable=false;}
 public static void main(String[] args)throws Exception{
  var generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);byte[] modulus=((RSAPublicKey)generator.generateKeyPair().getPublic()).getModulus().toByteArray();modulus=Arrays.copyOfRange(modulus,modulus.length-256,modulus.length);
  for(int fault=0;fault<8;fault++){
   clearFault();
   if(fault==0)KeyBuilder.unavailableType=KeyBuilder.TYPE_AES;
   if(fault==1)KeyBuilder.unavailableType=KeyBuilder.TYPE_RSA_PUBLIC;
   if(fault==2)Cipher.unavailableAlgorithm=Cipher.ALG_AES_BLOCK_128_ECB_NOPAD;
   if(fault==3){Cipher.unavailableAlgorithm=Cipher.ALG_RSA_PKCS1_OAEP;Cipher.unavailableAlgorithm2=Cipher.ALG_RSA_NOPAD;}
   if(fault==4)RandomData.unavailable=true;
   if(fault==5)JCSystem.unavailableLength=128;
   if(fault==6)JCSystem.unavailableLength=48;
   if(fault==7){Cipher.unavailableAlgorithm=Cipher.ALG_RSA_PKCS1_OAEP;javacard.security.MessageDigest.unavailable=true;}
   try{
    AppletChecks.blank();AppletChecks.card.selecting=true;AppletChecks.send("00A4040007F05452414E0101",0x9000);AppletChecks.card.selecting=false;
    if(!Arrays.equals(AppletChecks.send("8010000000",0x9000),new byte[]{2,0,5,(byte)255}))throw new AssertionError("Blank status while crypto unavailable");
    if(!Arrays.equals(AppletChecks.send("8017000000",0x9000),new byte[]{1,0}))throw new AssertionError("Unenrolled feature");
    for(int part=0;part<2;part++){byte[] chunk=new byte[129];chunk[0]=(byte)part;System.arraycopy(modulus,part*128,chunk,1,128);CounterCreditChecks.request(0x83,chunk,0x9000);}
    byte[] binding=ByteBuffer.allocate(32).put(CounterCreditChecks.handle).putLong(1).putLong(2).array();
    CounterCreditChecks.request(0x84,binding,fault==5||fault==6?0x6A84:0x6A81);
    if(AppletChecks.send("8010000000",0x9000)[1]!=0)throw new AssertionError("Provision failure initialized card");
    CounterCreditChecks.request(0x81,new byte[96],0x6985);AppletChecks.tries(5);
    clearFault();CounterCreditChecks.request(0x84,binding,0x9000);AppletChecks.send(AppletChecks.initialize("Nguyễn Văn An"),0x9000);
   }finally{clearFault();}
  }
  System.out.println("PASS: blank install/SELECT/status survive unsupported AES/RSA/OAEP/random and insufficient crypto scratch RAM; enrollment stays closed and resumes after resources recover");
 }
}
