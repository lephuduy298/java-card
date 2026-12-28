import java.nio.ByteBuffer;
import java.util.*;

public final class CustomPassStartChecks {
 static byte[] request(UUID id,int counter,int scope,String date,boolean wallet,String start){return ByteBuffer.allocate(28).put(ScheduledPassChecks.request(id,counter,scope,date,wallet)).put(TravelChecks.date(start)).array();}
 static byte[] buy(int counter,int scope,String date,boolean wallet,String start){return TravelChecks.write(0x7F,request(UUID.randomUUID(),counter,scope,date,wallet,start),0x9000);}
 static List<ScheduledPassChecks.Pass> calendar(byte[] receipt){return ScheduledPassChecks.passes(Arrays.copyOf(receipt,receipt.length-4),49);}
 static void chosen(byte[] raw,String start){TravelChecks.eq(Arrays.equals(Arrays.copyOfRange(raw,raw.length-4,raw.length),TravelChecks.date(start)),"Explicit start retained in receipt");}
 public static void main(String[] args){
  AppletChecks.install();TravelChecks.eq(Arrays.equals(MaintenanceChecks.cmd(0x15,new byte[0],0x9000),new byte[]{3}),"Feature discovery");
  MaintenanceChecks.cmd(0x7F,new byte[28],0x6982);WalletChecks.top(UUID.randomUUID(),0,1000000,0x9000);
  ScheduledPassChecks.buy(1,1,"2026-06-01",true);
  UUID id=UUID.randomUUID();var body=request(id,2,2,"2026-06-02",true,"2026-07-15");var receipt=TravelChecks.write(0x7F,body,0x9000);chosen(receipt,"2026-07-15");
  var expected=List.of(new ScheduledPassChecks.Pass(1,"2026-06-01","2026-06-30"),new ScheduledPassChecks.Pass(2,"2026-07-15","2026-08-13"));TravelChecks.eq(calendar(receipt).equals(expected),"Future purchase preserves current bus and exact chosen metro start");
  TravelChecks.eq(Arrays.equals(receipt,TravelChecks.write(0x7F,body,0x9000)),"Custom replay never debits twice");WalletChecks.wallet(3,500000);
  var changed=request(id,2,2,"2026-06-02",true,"2026-07-16");TravelChecks.write(0x7F,changed,0x6985);
  TravelChecks.write(0x7B,Arrays.copyOf(body,24),0x6985);
  AppletChecks.card.deselect();AppletChecks.card.select();AppletChecks.correct();TravelChecks.eq(Arrays.equals(receipt,MaintenanceChecks.cmd(0x66,new byte[0],0x9000)),"Custom receipt survives reconnect");
  TravelChecks.write(0x7F,request(UUID.randomUUID(),3,3,"2026-06-02",true,"2026-06-30"),0x6A80);WalletChecks.wallet(3,500000);
  TravelChecks.write(0x7F,request(UUID.randomUUID(),3,2,"2026-06-02",true,"2026-07-14"),0x6A80);WalletChecks.wallet(3,500000);
  TravelChecks.write(0x7F,request(UUID.randomUUID(),3,2,"2026-06-02",true,"2026-06-01"),0x6A80);WalletChecks.wallet(3,500000);
  receipt=buy(3,2,"2026-06-02",true,"2026-06-03");chosen(receipt,"2026-06-03");TravelChecks.eq(calendar(receipt).size()==3,"Can choose a valid gap before a queued booking");WalletChecks.wallet(4,200000);
  var before=ScheduledPassChecks.state();receipt=buy(4,3,"2026-06-02",true,"2026-09-01");chosen(receipt,"2026-09-01");TravelChecks.result(Arrays.copyOf(receipt,49),5,3,450000,200000,200000,2,1);TravelChecks.eq(calendar(receipt).equals(before),"Insufficient leaves every booking intact");
  TravelChecks.write(0x7F,request(UUID.randomUUID(),5,1,"2026-06-02",false,"2099-12-03"),0x6A80);WalletChecks.wallet(5,200000);
  AppletChecks.install();buy(0,2,"2026-06-01",false,"2099-12-02");buy(1,2,"2026-06-01",false,"2026-06-01");WalletChecks.wallet(2,0);TravelChecks.eq(ScheduledPassChecks.state().size()==2,"Valid earlier gap remains bookable when another period reaches the year limit");
  System.out.println("PASS: explicit start, retained current rights, queued overlap and valid gaps, full-price cash/wallet rules, insufficient, replay mode/date binding and old-layout compatibility.");
 }
}
