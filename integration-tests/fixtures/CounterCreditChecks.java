import java.util.*;
import java.nio.*;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import javax.crypto.Cipher;
import vn.transport.backend.wallet.AesCmac;

/** Protocol interoperability and authorization requirements using JCA primitives. */
public final class CounterCreditChecks {
 static byte[] request(int ins,byte[] body,int sw){return AppletChecks.send("80"+String.format("%02x",ins)+"0000"+String.format("%02x",body.length)+HexFormat.of().formatHex(body),sw);}
 static byte[] key,handle=HexFormat.of().parseHex("112233445566778899aabbccddeeff00");
 static int serial=100;
 static byte[] authorization(byte[] context,int amount){
  ByteBuffer b=ByteBuffer.wrap(context);b.position(2);short counter=b.getShort();int balance=b.getInt();byte[] nonce=new byte[16];b.get(nonce);
  byte[] body=ByteBuffer.allocate(80).put(new byte[]{'T','P','U','P',1,1}).put(handle).putLong(1).putLong(serial++).putShort(counter).putInt(balance).putInt(amount).put(nonce).put(new byte[16]).array();
  return ByteBuffer.allocate(96).put(body).put(AesCmac.compute(key,body)).array();
 }
 static byte[] credit(int amount){byte[] auth=authorization(request(0x80,new byte[0],0x9000),amount);byte[] proof=request(0x81,auth,0x9000);byte[] message=new byte[112];System.arraycopy(auth,0,message,0,80);message[3]='R';System.arraycopy(proof,0,message,80,31);if(!Arrays.equals(AesCmac.compute(key,message),Arrays.copyOfRange(proof,111,127)))throw new AssertionError("Card proof CMAC");return proof;}
 public static void main(String[] args)throws Exception{
  boolean portable=args.length>0&&args[0].equals("--portable-oaep");
  if(portable)javacardx.crypto.Cipher.unavailableAlgorithm=javacardx.crypto.Cipher.ALG_RSA_PKCS1_OAEP;
  AppletChecks.blank();var generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);var issuer=generator.generateKeyPair();byte[] modulus=((RSAPublicKey)issuer.getPublic()).getModulus().toByteArray();modulus=Arrays.copyOfRange(modulus,modulus.length-256,modulus.length);
  for(int part=0;part<2;part++){byte[] chunk=new byte[129];chunk[0]=(byte)part;System.arraycopy(modulus,part*128,chunk,1,128);request(0x83,chunk,0x9000);}
  byte[] binding=ByteBuffer.allocate(32).put(handle).putLong(1).putLong(2).array();request(0x84,binding,0x9000);
  byte[] envelope=ByteBuffer.allocate(256).put(request(0x85,new byte[]{0},0x9000)).put(request(0x85,new byte[]{1},0x9000)).array();
  Cipher rsa=Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");rsa.init(Cipher.DECRYPT_MODE,issuer.getPrivate());byte[] clear=rsa.doFinal(envelope);
  if(clear.length!=53||!Arrays.equals(binding,Arrays.copyOfRange(clear,5,37)))throw new AssertionError("Provision binding");key=Arrays.copyOfRange(clear,37,53);Arrays.fill(clear,(byte)0);
  for(String field:new String[]{"creditWork","creditMacWork"}){
   var f=AppletChecks.card.getClass().getDeclaredField(field);f.setAccessible(true);for(byte value:(byte[])f.get(AppletChecks.card))if(value!=0)throw new AssertionError("Enrollment scratch not cleared: "+field);
  }
  AppletChecks.send(AppletChecks.initialize("Nguyễn Văn An"),0x9000);
  request(0x83,new byte[129],0x6985);request(0x30,new byte[0],0x6982);
  AppletChecks.correct();request(0x61,ByteBuffer.allocate(22).putLong(1).putLong(3).putShort((short)0).putInt(100000).array(),0x6982);
  byte[] context=request(0x80,new byte[0],0x9000),invalid=authorization(context,100000);invalid[95]^=1;request(0x81,invalid,0x6982);
  byte[] stale=authorization(request(0x80,new byte[0],0x9000),100000);AppletChecks.card.deselect();AppletChecks.card.select();request(0x81,stale,0x6985);
  byte[] proof=credit(100000);if(ByteBuffer.wrap(proof).getInt(26)!=100000)throw new AssertionError("Amount");
  AppletChecks.card.deselect();AppletChecks.card.select();if(!Arrays.equals(proof,request(0x82,new byte[0],0x9000)))throw new AssertionError("Receipt recovery");
  request(0x81,stale,0x6985);request(0x30,new byte[0],0x6982);AppletChecks.tries(5);
  credit(5000000);byte[] refused=credit(5000000);if(refused[30]!=2||ByteBuffer.wrap(refused).getInt(26)!=5100000)throw new AssertionError("Wallet cap");
  if((ByteBuffer.wrap(refused).getShort(16)&65535)!=3)throw new AssertionError("Counter");
  System.out.println("PASS: counter credit provisioning, authenticated credit, proof, recovery, isolation and wallet limits; OAEP="+(portable?"portable":"native")+" (JCA-backed doubles)");
 }
}
