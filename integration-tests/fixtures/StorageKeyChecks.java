import java.util.*;
import java.nio.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import vn.transport.backend.wallet.AesCmac;

/** Independent JCA envelope checks; rollback is tested on native, not these doubles. */
public final class StorageKeyChecks {
 static Object get(Object object,String name)throws Exception{var field=object.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(object);}
 static byte[] bytes(Object object,String name)throws Exception{return (byte[])get(object,name);}
 static byte[] current(Object store)throws Exception{return bytes(store,((Byte)get(store,"active"))==0?"pin0":"pin1");}
 static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
 static byte[] open(byte[] envelope,String pin)throws Exception{
  check(envelope.length==112&&envelope[0]==1&&envelope[1]==1&&ByteBuffer.wrap(envelope).getInt(8)==10000,"header/rounds");
  var spec=new PBEKeySpec(pin.toCharArray(),Arrays.copyOfRange(envelope,16,32),10000,256);byte[] kek=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();spec.clearPassword();
  byte[] handle=bytes(AppletChecks.card,"identity");byte[] message=ByteBuffer.allocate(120).put(new byte[]{'T','K','E','Y',1,0,0,0}).put(handle,0,16).put(envelope,0,96).array();
  check(java.security.MessageDigest.isEqual(AesCmac.compute(Arrays.copyOfRange(kek,16,32),message),Arrays.copyOfRange(envelope,96,112)),"independent CMAC");
  var cipher=Cipher.getInstance("AES/CBC/PKCS5Padding");cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(Arrays.copyOf(kek,16),"AES"),new IvParameterSpec(envelope,32,16));byte[] raw=cipher.doFinal(envelope,48,48);check(raw.length==32,"K length");return raw;
 }
 static void cleared(Object store)throws Exception{for(String name:new String[]{"enc","tag"})check(!((javacard.security.AESKey)get(store,name)).isInitialized(),"cleared "+name);for(String name:new String[]{"incoming","creditMacWork"})for(byte value:bytes(AppletChecks.card,name))check(value==0,"wiped "+name);}
 public static void main(String[] args)throws Exception{
  for(int fault=0;fault<3;fault++){
   AppletChecks.blank();
   try{
    if(fault==0)javacard.security.MessageDigest.unavailableAlgorithm=4;
    if(fault==1)javacardx.crypto.Cipher.unavailableAlgorithm=javacardx.crypto.Cipher.ALG_AES_BLOCK_128_CBC_NOPAD;
    if(fault==2)javacard.security.KeyBuilder.unavailableType=javacard.security.KeyBuilder.TYPE_AES_TRANSIENT_DESELECT;
    AppletChecks.send(AppletChecks.initialize("P2 failure"),0x6A81);check(AppletChecks.send("8010000000",0x9000)[1]==0,"provider failure keeps card blank");
   }finally{javacard.security.MessageDigest.unavailableAlgorithm=0;InitializationChecks.clearFault();}
   AppletChecks.send(AppletChecks.initialize("P2 retry"),0x9000);AppletChecks.correct();
  }
  AppletChecks.install();Object store=get(AppletChecks.card,"storageKeys");byte[] before=current(store).clone(),system=bytes(store,"system").clone(),raw=open(before,"123456");cleared(store);
  AppletChecks.correct();check(((javacard.security.AESKey)get(store,"enc")).isInitialized(),"PIN unlock");AppletChecks.send("8011000000",0x9000);cleared(store);
  AppletChecks.correct();AppletChecks.send("8020010006313233343536",0x6A86);cleared(store);AppletChecks.send("8030000000",0x6982);
  for(int offset:new int[]{0,1,2,3,4,7,8,11,12,15,16,31,32,47,48,80,95,96,111}){byte[] slot=current(store);slot[offset]^=1;AppletChecks.send("8020000006313233343536",0x6984);cleared(store);slot[offset]^=1;AppletChecks.correct();AppletChecks.send("8011000000",0x9000);}
  AppletChecks.correct();byte[] change=MaintenanceChecks.header(new UUID(901,1),1,"654321".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
  var failed=new javacard.framework.APDU(java.nio.ByteBuffer.allocate(29).put(new byte[]{(byte)0x80,0x51,0,0,24}).put(change).array(),255);
  javacardx.crypto.Cipher.failNextAes=true;try{AppletChecks.card.process(failed);throw new AssertionError("AES failure expected");}catch(javacard.framework.ISOException error){check((error.sw&65535)==0x6F00,"controlled crypto failure");}finally{javacardx.crypto.Cipher.failNextAes=false;}
  for(int i=0;i<256;i++)check(failed.getBuffer()[i]==0,"APDU raw K/PIN wipe on failure");cleared(store);check(Arrays.equals(before,current(store)),"failed rewrap leaves old active envelope");AppletChecks.correct();MaintenanceChecks.cmd(0x51,change,0x9000);
  check(Arrays.equals(raw,open(current(store),"654321")),"PIN change preserves K");check(Arrays.equals(system,bytes(store,"system")),"system envelope unchanged");check(!Arrays.equals(before,current(store)),"PIN envelope refreshed");cleared(store);
  for(byte value:bytes(store,((Byte)get(store,"active"))==0?"pin1":"pin0"))check(value==0,"superseded PIN envelope erased");
  AppletChecks.send("8020000006313233343536",0x63C4);AppletChecks.send("8020000006363534333231",0x9000);AppletChecks.card.deselect();AppletChecks.card.select();cleared(store);
  AppletChecks.card.selecting=true;AppletChecks.send("00A4040007F05452414E0101",0x9000);AppletChecks.card.selecting=false;cleared(store);
  AppletChecks.install();Object other=get(AppletChecks.card,"storageKeys");check(!Arrays.equals(raw,open(current(other),"123456")),"fresh random K per issuance");
  CounterMaintenanceChecks.main(new String[0]);store=get(AppletChecks.card,"storageKeys");byte[] resetRaw=open(current(store),"654321");system=bytes(store,"system").clone();CounterMaintenanceChecks.apply(4,new byte[0]);
  check(Arrays.equals(resetRaw,open(current(store),"111111")),"admin reset preserves K");check(Arrays.equals(system,bytes(store,"system")),"reset preserves system envelope");cleared(store);
  byte[] sys=bytes(store,"system");sys[96]^=1;CounterMaintenanceChecks.send(0x88,CounterMaintenanceChecks.authorization(4,new byte[0]),0x9000);CounterMaintenanceChecks.send(0x8A,new byte[0],0x6984);sys[96]^=1;cleared(store);
  System.out.println("PASS P2: unsupported SHA256/CBC/transient-key issuance retry; injected AES failure/APDU wipe/retry; independent PIN envelope CMAC/decrypt, 19 header/salt/IV/ciphertext/tag corruptions, random issuance, change/reset same K, system unchanged, old PIN rejection and lifecycle wiping. Native rollback required separately.");
 }
}
