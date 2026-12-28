import java.util.*;
/** Functional P4 acceptance on source harness; native checks run separately. */
public final class EncryptedFinanceChecks {
 static Object store()throws Exception{return StorageKeyChecks.get(AppletChecks.card,"finances");}
 static byte[] bank(int type)throws Exception{Object store=store();var method=store.getClass().getDeclaredMethod("bank",byte.class,boolean.class);method.setAccessible(true);return (byte[])method.invoke(store,(byte)type,false);}
 static byte[] key(String pin)throws Exception{Object keys=StorageKeyChecks.get(AppletChecks.card,"storageKeys");return StorageKeyChecks.open(StorageKeyChecks.current(keys),pin);}
 static byte[] decode(int type,byte[] raw)throws Exception{return EncryptedProfilePhotoChecks.readRecord(bank(type),0,type,raw);}
 static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);}
 static void wipeCheck()throws Exception{for(String name:new String[]{"walletBalance","passState","bookingsCache","walletStaging","travelStaging","bookingsStaging","pricingStaging","requestedStartStaging","counterTravelStaging"})for(byte value:StorageKeyChecks.bytes(AppletChecks.card,name))check(value==0,"clear cache/staging "+name);for(String name:new String[]{"bookingCount","lastFinancialKind"})check(((Byte)StorageKeyChecks.get(AppletChecks.card,name))==0,"clear scalar "+name);for(String name:new String[]{"bookingsActive","lastFinancialScheduled","lastFinancialPriced","lastCreditAuthorized","lastCounterTravel"})check(!((Boolean)StorageKeyChecks.get(AppletChecks.card,name)),"clear flag "+name);}
 public static void main(String[] args)throws Exception{
  AppletChecks.install();byte[] raw=key("123456");byte[] receipt=WalletChecks.top(new UUID(12,34),0,1234567,0x9000);
  byte[] old=StorageKeyChecks.bytes(AppletChecks.card,"walletBalance");
  if(Arrays.equals(old,new byte[]{0,18,(byte)214,(byte)135}))throw new AssertionError("Wallet plaintext copy remains after APDU");
  byte[] state=decode(3,raw);check(java.nio.ByteBuffer.wrap(state).getShort()==1&&java.nio.ByteBuffer.wrap(state).getInt(2)==1234567,"independent state balance/counter");check(Arrays.equals(decode(4,raw),receipt),"independent wallet receipt");wipeCheck();
  for(int type:new int[]{3,4})for(int offset:new int[]{0,1,2,3,6,8,10,12,14,16,31,32,47,48,64}){
   byte[] record=bank(type),before=record.clone();record[offset]^=1;AppletChecks.correct();MaintenanceChecks.cmd(type==3?0x60:0x62,new byte[0],0x6984);record[offset]^=1;check(Arrays.equals(before,record),"restore test tamper");wipeCheck();
  }
  AppletChecks.correct();WalletChecks.wallet(1,1234567);
  CounterCreditChecks.main(new String[0]);raw=key("123456");byte[] credit=CounterCreditChecks.request(0x82,new byte[0],0x9000);check(Arrays.equals(decode(4,raw),Arrays.copyOf(credit,31)),"credit wallet receipt");check(Arrays.equals(decode(6,raw),Arrays.copyOfRange(credit,31,127)),"independent encrypted credit auth/proof");wipeCheck();
  CounterPassChecks.main(new String[0]);raw=key("111111");byte[] travel=decode(5,raw),authority=decode(8,raw),maintenance=decode(7,raw);state=decode(3,raw);
  byte[] passProof=CounterPassChecks.send(0x1A,new byte[0],0x9000);int size=passProof[0]&255;check(Arrays.equals(Arrays.copyOfRange(passProof,1,50),Arrays.copyOf(travel,49)),"travel receipt independent decode");
  check(Arrays.equals(Arrays.copyOfRange(passProof,size+1,size+17),vn.transport.backend.wallet.AesCmac.compute(CounterCreditChecks.key,authority)),"encrypted counter authorization");check(Arrays.equals(maintenance,CounterPassChecks.send(0x8D,new byte[0],0x9000)),"encrypted maintenance proof");
  check(java.nio.ByteBuffer.wrap(state).getInt(2)==4899993,"independent wallet after seven unit-price purchases (adjacent periods merge); actual="+java.nio.ByteBuffer.wrap(state).getInt(2));check((state[87]&255)==8,"encrypted eight bookings");
  for(int type:new int[]{5,7,8}){
   byte[] record=bank(type);record[48]^=1;CounterPassChecks.send(type==7?0x8D:0x1A,new byte[0],0x6984);record[48]^=1;wipeCheck();
  }
  for(var field:AppletChecks.card.getClass().getDeclaredFields())check(!Set.of("walletReceipt","travelReceipt","creditLast","maintenanceLast","counterTravelAuthorization","bookings0","bookings1","requestedStartReceipt","pricingReceipt").contains(field.getName()),"legacy plaintext persistent field removed: "+field.getName());
  System.out.println("PASS P4: independent JCA state and all receipt types3..8, exact balance/bookings/proofs, corruption rejected, legacy plaintext copies removed, caches/staging wiped; authorization/replay/fees/capacity covered by source suites.");
 }
}
