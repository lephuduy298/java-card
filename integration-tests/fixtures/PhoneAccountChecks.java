import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import vn.transport.backend.wallet.AesCmac;

/** Exercises the real applet source with phone data and purpose-specific account proofs. */
public final class PhoneAccountChecks {
 static byte[] phone="0912345678".getBytes(StandardCharsets.US_ASCII);
 static byte[] update(int revision,boolean includePhone){byte[] name="Phone Passenger".getBytes(StandardCharsets.UTF_8);var b=ByteBuffer.allocate(24+name.length+(includePhone?11:0)).putLong(91).putLong(revision).putShort((short)revision).put((byte)name.length).put(name).putShort((short)2000).put((byte)1).put((byte)1).put((byte)0);if(includePhone)b.put((byte)10).put(phone);return b.array();}
 static void hasPhone(){byte[] profile=CounterCreditChecks.request(0x30,new byte[0],0x9000);if(!Arrays.equals(phone,Arrays.copyOfRange(profile,profile.length-10,profile.length))||profile[profile.length-13]!=5)throw new AssertionError("Phone not stored in profile");}
 public static void main(String[] args)throws Exception{
  CounterCreditChecks.main(new String[0]);
  if(!Arrays.equals(CounterCreditChecks.request(0x1C,new byte[0],0x9000),new byte[]{1,1}))throw new AssertionError("Phone capability");
  AppletChecks.correct();CounterCreditChecks.request(0x50,update(1,true),0x9000);AppletChecks.correct();hasPhone();
  byte[] challenge=ByteBuffer.allocate(80).put(new byte[]{'T','A','C','Q',1,1}).put(CounterCreditChecks.handle).putLong(71).putLong(72).put(new byte[16]).put(new byte[16]).put(phone).array();
  AppletChecks.send("8011000000",0x9000);CounterCreditChecks.request(0x1D,challenge,0x6982);AppletChecks.correct();
  byte[] proof=CounterCreditChecks.request(0x1D,challenge,0x9000),body=challenge.clone();body[3]='R';
  if(!Arrays.equals(body,Arrays.copyOf(proof,80))||!Arrays.equals(AesCmac.compute(CounterCreditChecks.key,body),Arrays.copyOfRange(proof,80,96)))throw new AssertionError("Account proof interoperability");
  byte[] wrong=challenge.clone();wrong[79]='9';CounterCreditChecks.request(0x1D,wrong,0x6985);wrong=challenge.clone();wrong[6]^=1;CounterCreditChecks.request(0x1D,wrong,0x6985);
  AppletChecks.correct();CounterCreditChecks.request(0x50,update(2,false),0x9000);AppletChecks.correct();hasPhone();
  var firstUse=AppletChecks.card.getClass().getDeclaredField("pinChangeRequired");firstUse.setAccessible(true);firstUse.setBoolean(AppletChecks.card,true);CounterCreditChecks.request(0x1D,challenge,0x6985);
  AppletChecks.blank();byte[] old=HexFormat.of().parseHex(AppletChecks.initialize("Phone Init"));byte[] initialization=Arrays.copyOfRange(old,5,old.length);byte[] withPhone=ByteBuffer.allocate(initialization.length+11).put(initialization).put((byte)10).put(phone).array();CounterCreditChecks.request(0x40,withPhone,0x9000);AppletChecks.correct();hasPhone();
  System.out.println("PASS: optional phone initialization/TLV, updates, legacy edit preserves phone, account proof CMAC/purpose/card/phone binding, PIN and first-use requirements (source doubles).");
 }
}
