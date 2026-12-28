import java.util.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
/** P3 source integration and independent persisted-record inspection. */
public final class EncryptedProfilePhotoChecks {
 static byte[] field(String name)throws Exception{return StorageKeyChecks.bytes(AppletChecks.card,name);}
 static boolean contains(byte[] haystack,byte[] needle){outer:for(int i=0;i<=haystack.length-needle.length;i++){for(int j=0;j<needle.length;j++)if(haystack[i+j]!=needle[j])continue outer;return true;}return false;}
 static void check(boolean yes,String label){if(!yes)throw new AssertionError(label);}
 static byte[] readRecord(byte[] bank,int at,int type,byte[] raw)throws Exception{
  var header=ByteBuffer.wrap(bank,at,32);check((bank[at]&255)==1&&(bank[at+1]&255)==type,"record type/version");int length=header.getShort(at+12)&65535,cipher=header.getShort(at+14)&65535;check(cipher==(length/16+1)*16,"PKCS7 size");
  byte[] message=ByteBuffer.allocate(24+48+cipher).put(new byte[]{'T','R','E','C',1,0,0,0}).put(field("identity"),0,16).put(bank,at,48+cipher).array();
  check(Arrays.equals(vn.transport.backend.wallet.AesCmac.compute(Arrays.copyOfRange(raw,16,32),message),Arrays.copyOfRange(bank,at+48+cipher,at+64+cipher)),"independent record CMAC");
  var aes=javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding");aes.init(javax.crypto.Cipher.DECRYPT_MODE,new javax.crypto.spec.SecretKeySpec(Arrays.copyOf(raw,16),"AES"),new javax.crypto.spec.IvParameterSpec(bank,at+32,16));byte[] result=aes.doFinal(bank,at+48,cipher);check(result.length==length,"independent clear length");return result;
 }
 static byte[] bank(String kind)throws Exception{var f=AppletChecks.card.getClass().getDeclaredField(kind+"Bank");f.setAccessible(true);return field(kind+f.getByte(AppletChecks.card));}
 static int revision(){return ByteBuffer.wrap(MaintenanceChecks.cmd(0x13,new byte[0],0x9000)).getShort()&65535;}
 static void begin(UUID id,int size){AppletChecks.correct();MaintenanceChecks.cmd(0x52,MaintenanceChecks.header(id,revision(),ByteBuffer.allocate(2).putShort((short)size).array()),0x9000);}
 static void chunks(byte[] photo,int limit){for(int at=0;at<photo.length;at+=limit){int count=Math.min(limit,photo.length-at);MaintenanceChecks.cmd(0x53,ByteBuffer.allocate(count+2).putShort((short)at).put(photo,at,count).array(),0x9000);}}
 static void commit(UUID id,int expected){MaintenanceChecks.cmd(0x54,ByteBuffer.allocate(16).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).array(),expected);}
 static byte[] readPhoto(int offset,int count,int expected){return MaintenanceChecks.cmd(0x55,ByteBuffer.allocate(3).putShort((short)offset).put((byte)count).array(),expected);}
 public static void main(String[] args)throws Exception{
  AppletChecks.install();byte[] name="Nguyễn Văn An".getBytes(StandardCharsets.UTF_8);
  check(!contains(field("profile0"),name)&&!contains(field("profile1"),name),"Persistent profile must contain ciphertext, not UTF-8 name");
  AppletChecks.correct();check(contains(MaintenanceChecks.cmd(0x30,new byte[0],0x9000),name),"profile decrypted readback");
  Object store=StorageKeyChecks.get(AppletChecks.card,"storageKeys");byte[] raw=StorageKeyChecks.open(StorageKeyChecks.current(store),"123456");
  byte[] original=MaintenanceChecks.cmd(0x30,new byte[0],0x9000);check(Arrays.equals(original,readRecord(bank("profile"),0,1,raw)),"profile JCA interoperability");
  for(int offset:new int[]{0,1,2,3,4,6,8,10,12,14,16,31,32,47,48,80,95}){
   byte[] data=bank("profile");data[offset]^=1;AppletChecks.correct();MaintenanceChecks.cmd(0x30,new byte[0],0x6984);data[offset]^=1;
  }
  byte[] photo=new byte[2048];new java.security.SecureRandom().nextBytes(photo);
  for(int step:new int[]{1,175,176,177,220,253}){
   UUID id=UUID.randomUUID();begin(id,photo.length);chunks(photo,step);commit(id,0x9000);
   for(int index=0;index<12;index++){int length=Math.min(176,2048-index*176);check(Arrays.equals(Arrays.copyOfRange(photo,index*176,index*176+length),readRecord(bank("photo"),index*256,2,raw)),"photo independent chunk "+index);}
   check(!contains(field("photo0"),Arrays.copyOf(photo,32))&&!contains(field("photo1"),Arrays.copyOf(photo,32)),"no clear image persistent");
   AppletChecks.correct();for(int offset:new int[]{0,1,175,176,177,351,352,1828})check(Arrays.equals(Arrays.copyOfRange(photo,offset,offset+220),readPhoto(offset,220,0x9000)),"cross-boundary photo read "+offset);
  }
  for(int size:new int[]{1,15,16,175,176,177,2047,2048}){UUID id=UUID.randomUUID();byte[] image=Arrays.copyOf(photo,size);begin(id,size);chunks(image,220);commit(id,0x9000);AppletChecks.correct();check(Arrays.equals(Arrays.copyOf(image,Math.min(220,size)),readPhoto(0,Math.min(220,size),0x9000)),"small/final image length "+size);check(readPhoto(size-1,1,0x9000)[0]==image[size-1],"last image byte "+size);int index=(size-1)/176;check(Arrays.equals(Arrays.copyOfRange(image,index*176,size),readRecord(bank("photo"),index*256,2,raw)),"final padding JCA "+size);}
  byte[] damagedProfile=bank("profile");damagedProfile[48]^=1;MaintenanceChecks.cmd(0x16,new byte[0],0x6984);damagedProfile[48]^=1;AppletChecks.correct();
  byte[] photoBank=bank("photo"),copy=photoBank.clone();for(int offset:new int[]{0,1,6,8,10,12,14,16,32,48,240,256+8,256+240}){photoBank[offset]^=1;AppletChecks.correct();readPhoto(175,220,0x6984);photoBank[offset]^=1;}
  System.arraycopy(copy,256,photoBank,0,256);AppletChecks.correct();readPhoto(0,1,0x6984);System.arraycopy(copy,0,photoBank,0,photoBank.length);
  UUID unfinished=UUID.randomUUID();begin(unfinished,photo.length);MaintenanceChecks.cmd(0x53,ByteBuffer.allocate(222).putShort((short)0).put(photo,0,220).array(),0x9000);commit(unfinished,0x6985);AppletChecks.correct();check(Arrays.equals(Arrays.copyOf(photo,220),readPhoto(0,220,0x9000)),"incomplete upload keeps active image");
  UUID damaged=UUID.randomUUID();begin(damaged,photo.length);chunks(photo,220);byte[] inactive=field(bank("photo")==field("photo0")?"photo1":"photo0");inactive[48]^=1;commit(damaged,0x6984);AppletChecks.correct();check(Arrays.equals(Arrays.copyOf(photo,220),readPhoto(0,220,0x9000)),"corrupt staged image keeps active image");
  UUID change=UUID.randomUUID();AppletChecks.correct();MaintenanceChecks.cmd(0x51,MaintenanceChecks.header(change,revision(),"654321".getBytes(StandardCharsets.US_ASCII)),0x9000);check(Arrays.equals(raw,StorageKeyChecks.open(StorageKeyChecks.current(store),"654321")),"same K after PIN change");AppletChecks.send("8020000006363534333231",0x9000);check(Arrays.equals(original,MaintenanceChecks.cmd(0x30,new byte[0],0x9000)),"profile after PIN change");check(Arrays.equals(Arrays.copyOf(photo,220),readPhoto(0,220,0x9000)),"photo after PIN change");
  CounterCreditChecks.main(new String[0]);store=StorageKeyChecks.get(AppletChecks.card,"storageKeys");raw=StorageKeyChecks.open(StorageKeyChecks.current(store),"123456");CounterMaintenanceChecks.apply(2,photo);check(Arrays.equals(Arrays.copyOf(photo,176),readRecord(bank("photo"),0,2,raw)),"admin encrypted image");
  CounterMaintenanceChecks.apply(4,new byte[0]);check(Arrays.equals(raw,StorageKeyChecks.open(StorageKeyChecks.current(store),"111111")),"reset same data key");check(Arrays.equals(Arrays.copyOf(photo,176),readRecord(bank("photo"),0,2,raw)),"admin reset preserves ciphertext data");
  for(String array:new String[]{"profile0","profile1","photo0","photo1"})check(!contains(field(array),name),"no profile plaintext copies");
  System.out.println("PASS P3: profile/photo persistence+independent CBC/CMAC; 2048-byte photo, host chunks1/175/176/177/220/253, cross-boundary reads, header/tag/cipher corruption and reordered chunks, staged failure keeps old image, PIN change/reset same K and data, admin photo/content authentication.");
 }
}
