import java.nio.ByteBuffer;
import java.util.*;

public final class PricingChecks {
 static byte[] quote(int version,int base,int[] rates){var b=ByteBuffer.allocate(12).putInt(version).putInt(base);for(int r:rates)b.put((byte)r);return b.array();}
 static byte[] priced(byte[] request,byte[] quote){return ByteBuffer.allocate(request.length+12).put(request).put(quote).array();}
 static int net(int base,int discount){return (int)((base*(100L-discount)+99)/100);}
 static void metadata(byte[] receipt,byte[] quote,int priority){TravelChecks.eq(Arrays.equals(Arrays.copyOfRange(receipt,receipt.length-13,receipt.length-1),quote)&&receipt[receipt.length-1]==priority,"Price snapshot and actual on-card category");}
 static void monthlyAllCategories(){
  int[] rates={0,60,40,80};
  for(int priority=0;priority<4;priority++)for(int scope=1;scope<=3;scope++){
   TravelChecks.priority(priority);WalletChecks.top(UUID.randomUUID(),0,5000000,0x9000);int base=new int[]{0,200000,300000,450000}[scope],fee=net(base,rates[priority]);UUID id=UUID.randomUUID();byte[] q=quote(1,base,rates),body=priced(ScheduledPassChecks.request(id,1,scope,"2026-06-01",true),q);
   byte[] r=TravelChecks.write(0x7B,body,0x9000);TravelChecks.result(Arrays.copyOf(r,49),2,3,fee,5000000,5000000-fee,1,0);metadata(r,q,priority);
   TravelChecks.eq(Arrays.equals(r,TravelChecks.write(0x7B,body,0x9000)),"Priced replay does not double debit");WalletChecks.wallet(2,5000000-fee);
   byte[] altered=body.clone();altered[27]=2;TravelChecks.write(0x7B,altered,0x6985);WalletChecks.wallet(2,5000000-fee);
   byte[] cash=TravelChecks.write(0x7B,priced(ScheduledPassChecks.request(UUID.randomUUID(),2,scope,"2026-06-01",false),q),0x9000);TravelChecks.result(Arrays.copyOf(cash,49),3,3,0,5000000-fee,5000000-fee,1,0);metadata(cash,q,priority);
  }
 }
 static void roundingLimitsAndTrips(){
  for(int base:new int[]{1,99,101,123457,10000000})for(int discount:new int[]{0,1,33,60,80,99,100}){
   TravelChecks.priority(1);WalletChecks.top(UUID.randomUUID(),0,5000000,0x9000);int fee=net(base,discount);byte[] q=quote(12,base,new int[]{0,discount,discount,discount});
   byte[] r=TravelChecks.write(0x7B,priced(ScheduledPassChecks.request(UUID.randomUUID(),1,1,"2026-06-01",true),q),0x9000);boolean enough=fee<=5000000;TravelChecks.result(Arrays.copyOf(r,49),2,3,fee,5000000,enough?5000000-fee:5000000,enough?1:2,enough?0:1);metadata(r,q,1);
  }
  for(int priority=0;priority<4;priority++)for(int route=1;route<=2;route++){
   TravelChecks.priority(priority);WalletChecks.top(UUID.randomUUID(),0,100000,0x9000);int base=route==1?8000:15000,fee=net(base,new int[]{0,60,40,80}[priority]);byte[] q=quote(3,base,new int[]{0,60,40,80});
   byte[] r=MaintenanceChecks.cmd(0x7E,priced(TravelChecks.request(UUID.randomUUID(),1,route,1,"2026-06-01",1,false),q),0x9000);TravelChecks.result(Arrays.copyOf(r,49),2,2,fee,100000,100000-fee,1,0);metadata(r,q,priority);MaintenanceChecks.cmd(0x30,new byte[0],0x6982);
  }
 }
 static void validationAndCustomDate(){
  TravelChecks.priority(1);TravelChecks.eq(Arrays.equals(MaintenanceChecks.cmd(0x16,new byte[0],0x9000),new byte[]{1}),"Public travel category does not need PIN");MaintenanceChecks.cmd(0x30,new byte[0],0x6982);
  byte[] body=ScheduledPassChecks.request(UUID.randomUUID(),0,1,"2026-06-01",true);
  for(byte[] bad:List.of(quote(0,200000,new int[]{0,60,40,80}),quote(1,0,new int[]{0,60,40,80}),quote(1,10000001,new int[]{0,60,40,80}),quote(1,200000,new int[]{1,60,40,80}),quote(1,200000,new int[]{0,101,40,80})))TravelChecks.write(0x7B,priced(body,bad),0x6A80);
  WalletChecks.wallet(0,0);WalletChecks.top(UUID.randomUUID(),0,100000,0x9000);
  byte[] q=quote(7,200001,new int[]{0,60,40,80}),r=TravelChecks.write(0x7F,priced(CustomPassStartChecks.request(UUID.randomUUID(),1,1,"2026-06-01",true,"2026-07-15"),q),0x9000);
  TravelChecks.result(Arrays.copyOf(r,49),2,3,80001,100000,19999,1,0);metadata(r,q,1);TravelChecks.eq(Arrays.equals(Arrays.copyOfRange(r,r.length-17,r.length-13),TravelChecks.date("2026-07-15")),"Chosen date retained with price snapshot");
 }
 public static void main(String[] args){monthlyAllCategories();roundingLimitsAndTrips();validationAndCustomDate();System.out.println("PASS: configured prices and 60/40/80 discounts, actual card category, 0-100 percent, integer rounding, max prices, cash, wallet, trips, replay, insufficient and chosen dates.");}
}
