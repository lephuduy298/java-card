import java.util.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import vn.transport.backend.wallet.AesCmac;

/** Functional authorization, payload binding, PIN recovery and first-use enforcement. JCA-backed doubles only. */
public final class CounterMaintenanceChecks {
 static long serial=1000;
 static byte[] send(int ins,byte[] body,int sw){return CounterCreditChecks.request(ins,body,sw);}
 static byte[] authorization(int kind,byte[] data)throws Exception{
  byte[] context=send(0x87,new byte[0],0x9000);short revision=ByteBuffer.wrap(context).getShort(2);
  byte[] digest=new byte[32];byte[] content=ByteBuffer.allocate(8+data.length).put(new byte[]{'T','M','A','D',1,(byte)kind}).putShort((short)data.length).put(data).array();System.arraycopy(AesCmac.compute(CounterCreditChecks.key,content),0,digest,0,16);
  byte[] body=ByteBuffer.allocate(106).put(new byte[]{'T','M','A','P',1,(byte)kind}).put(CounterCreditChecks.handle).putLong(3).putLong(serial++).putShort(revision).putShort((short)data.length).put(digest).put(context,7,16).put(new byte[16]).array();
  return ByteBuffer.allocate(122).put(body).put(AesCmac.compute(CounterCreditChecks.key,body)).array();
 }
 static byte[] apply(int kind,byte[] data)throws Exception{
  send(0x88,authorization(kind,data),0x9000);byte[] proof;
  if(kind==2){for(int at=0;at<data.length;at+=220){int count=Math.min(220,data.length-at);send(0x8B,ByteBuffer.allocate(count+2).putShort((short)at).put(data,at,count).array(),0x9000);}proof=send(0x8C,new byte[0],0x9000);}
  else proof=send(kind==1?0x89:0x8A,data,0x9000);
  byte[] message=Arrays.copyOf(proof,111);message[3]='R';if(!MessageDigest.isEqual(AesCmac.compute(CounterCreditChecks.key,message),Arrays.copyOfRange(proof,111,127)))throw new AssertionError("Admin proof MAC");
  if(!Arrays.equals(proof,send(0x8D,new byte[0],0x9000)))throw new AssertionError("Durable admin proof");return proof;
 }
 public static void main(String[] args)throws Exception{
  CounterCreditChecks.main(new String[0]);
  byte[] name="Tên mới từ web".getBytes(StandardCharsets.UTF_8);byte[] data=ByteBuffer.allocate(name.length+6).put((byte)name.length).put(name).putShort((short)2001).put((byte)3).put((byte)4).put((byte)2).array();
  send(0x89,data,0x6985);byte[] invalid=authorization(1,data);invalid[121]^=1;send(0x88,invalid,0x6982);AppletChecks.tries(5);
  byte[] auth=authorization(1,data);send(0x88,auth,0x9000);byte[] changed=data.clone();changed[changed.length-1]=1;send(0x89,changed,0x6982);
  byte[] wrongCard=authorization(1,data);wrongCard[6]^=1;System.arraycopy(AesCmac.compute(CounterCreditChecks.key,Arrays.copyOf(wrongCard,106)),0,wrongCard,106,16);send(0x88,wrongCard,0x6985);
  apply(1,data);send(0x30,new byte[0],0x6982);AppletChecks.correct();if(!new String(send(0x30,new byte[0],0x9000),StandardCharsets.UTF_8).contains("Tên mới từ web"))throw new AssertionError("Profile readback");
  send(0x88,auth,0x6985);
  byte[] photo=new byte[451];new java.security.SecureRandom().nextBytes(photo);
  send(0x88,authorization(2,photo),0x9000);send(0x8B,new byte[]{0,1,1},0x6A80);send(0x8C,new byte[0],0x6985);
  send(0x88,authorization(2,new byte[]{1}),0x9000);send(0x8B,new byte[]{0,0,2},0x9000);send(0x8C,new byte[0],0x6982);
  byte[] photoProof=apply(2,photo);if(ByteBuffer.wrap(photoProof).getShort(108)!=451)throw new AssertionError("Photo length");
  for(int left=4;left>=0;left--)AppletChecks.wrong(left);if(AppletChecks.send("8010000000",0x9000)[1]!=2)throw new AssertionError("PIN blocked");
  byte[] unlocked=apply(7,new byte[0]);if(unlocked[110]!=0)throw new AssertionError("Unlock must preserve the existing PIN-change policy");AppletChecks.tries(5);
  send(0x30,new byte[0],0x6982);AppletChecks.correct();send(0x30,new byte[0],0x9000);
  for(int left=4;left>=0;left--)AppletChecks.wrong(left);
  byte[] reset=apply(4,new byte[0]);if(reset[110]!=1)throw new AssertionError("Reset requires PIN change");AppletChecks.tries(5);
  send(0x20,"111111".getBytes(StandardCharsets.US_ASCII),0x9000);send(0x30,new byte[0],0x6985);send(0x60,new byte[0],0x6985);
  byte[] context=send(0x87,new byte[0],0x9000);if(context[6]!=1)throw new AssertionError("Persisted first-use requirement");
  short revision=ByteBuffer.wrap(context).getShort(2);byte[] pinChange=ByteBuffer.allocate(24).putLong(9).putLong(10).putShort(revision).put("111111".getBytes(StandardCharsets.US_ASCII)).array();
  send(0x20,"111111".getBytes(StandardCharsets.US_ASCII),0x9000);send(0x51,pinChange,0x6A80);
  send(0x20,"111111".getBytes(StandardCharsets.US_ASCII),0x9000);System.arraycopy("654321".getBytes(StandardCharsets.US_ASCII),0,pinChange,18,6);send(0x51,pinChange,0x9000);
  if(send(0x87,new byte[0],0x9000)[6]!=0)throw new AssertionError("Successful PIN change clears requirement");send(0x20,"654321".getBytes(StandardCharsets.US_ASCII),0x9000);send(0x30,new byte[0],0x9000);
  System.out.println("PASS: authenticated admin profile/photo/reset, content and card binding, single-use authorization, durable proof, blocked PIN reset to 111111, mandatory first-use PIN change.");
 }
}
