import java.nio.ByteBuffer;
import java.time.LocalDate;
import java.util.*;

public final class ScheduledPassChecks {
 record Pass(int scope,String start,String end){}
 static List<Pass> passes(byte[] raw,int at){int count=raw[at]&255;TravelChecks.eq(raw.length==at+1+count*9,"calendar size");var result=new ArrayList<Pass>();var b=ByteBuffer.wrap(raw,at+1,raw.length-at-1);for(int i=0;i<count;i++)result.add(new Pass(b.get()&255,day(b),day(b)));return result;}
 static String day(ByteBuffer b){return LocalDate.of(b.getShort()&65535,b.get()&255,b.get()&255).toString();}
 static byte[] request(UUID id,int counter,int scope,String date,boolean wallet){var raw=Arrays.copyOf(TravelChecks.request(id,counter,scope,0,date,0,true),24);raw[23]=(byte)(wallet?1:0);return raw;}
 static byte[] buy(int counter,int scope,String date,boolean wallet){return TravelChecks.write(0x7B,request(UUID.randomUUID(),counter,scope,date,wallet),0x9000);}
 static List<Pass> state(){AppletChecks.correct();return passes(MaintenanceChecks.cmd(0x7A,new byte[0],0x9000),0);}
 static void outcome(byte[] raw,int counter,int kind,int charge,int before,int after,int result,int reason){TravelChecks.result(Arrays.copyOf(raw,49),counter,kind,charge,before,after,result,reason);passes(raw,49);}
 static void calendarAndWallet(){
  AppletChecks.install();WalletChecks.top(UUID.randomUUID(),0,2000000,0x9000);
  byte[] r=buy(1,1,"2026-06-01",true);outcome(r,2,3,200000,2000000,1800000,1,0);
  var bus=new Pass(1,"2026-06-01","2026-06-30");TravelChecks.eq(state().equals(List.of(bus)),"B01 current");
  r=buy(2,2,"2026-06-11",true);outcome(r,3,3,300000,1800000,1500000,1,0);
  var metro=new Pass(2,"2026-06-11","2026-07-10");TravelChecks.eq(state().equals(List.of(bus,metro)),"Independent M01 period");
  r=buy(3,3,"2026-06-15",true);outcome(r,4,3,450000,1500000,1050000,1,0);
  var combined=new Pass(3,"2026-07-11","2026-08-09");TravelChecks.eq(state().equals(List.of(bus,metro,combined)),"Combined waits for both individual passes");
  r=buy(4,1,"2026-06-15",true);outcome(r,5,3,200000,1050000,850000,1,0);
  var busNext=new Pass(1,"2026-08-10","2026-09-08");
  r=buy(5,2,"2026-06-15",true);outcome(r,6,3,300000,850000,550000,1,0);
  var metroNext=new Pass(2,"2026-08-10","2026-09-08");TravelChecks.eq(state().equals(List.of(bus,metro,combined,busNext,metroNext)),"Single routes wait for queued combined, without overlapping each other");
  r=buy(6,3,"2026-06-15",true);outcome(r,7,3,450000,550000,100000,1,0);var before=state();
  r=buy(7,1,"2026-06-15",true);outcome(r,8,3,200000,100000,100000,2,1);TravelChecks.eq(state().equals(before),"Insufficient preserves every current and future booking");
  UUID id=UUID.randomUUID();byte[] body=request(id,8,1,"2026-06-15",false);r=TravelChecks.write(0x7B,body,0x9000);
  TravelChecks.eq(Arrays.equals(r,TravelChecks.write(0x7B,body,0x9000)),"Scheduled exact replay");WalletChecks.wallet(9,100000);
  body[23]=1;TravelChecks.write(0x7B,body,0x6985);
  TravelChecks.write(0x65,TravelChecks.request(UUID.randomUUID(),9,1,0,"2026-06-15",0,true),0x6985);
  AppletChecks.card.deselect();AppletChecks.card.select();AppletChecks.correct();TravelChecks.eq(Arrays.equals(r,MaintenanceChecks.cmd(0x66,new byte[0],0x9000)),"Persistent receipt and full calendar survive deselect");
  int counter=9;
  for(Object[] test:new Object[][]{{1,"2026-06-15",1,0},{2,"2026-06-15",1,0},{1,"2026-07-05",2,5},{2,"2026-07-05",1,0},{1,"2026-07-11",1,0},{2,"2026-07-11",1,0},{1,"2026-08-10",1,0}}){
   int route=(Integer)test[0];String date=(String)test[1];byte[] trip=TravelChecks.request(UUID.randomUUID(),counter,route,1,date,0,false);
   r=MaintenanceChecks.cmd(0x7E,trip,0x9000);counter++;outcome(r,counter,2,0,100000,100000,(Integer)test[2],(Integer)test[3]);
   MaintenanceChecks.cmd(0x30,new byte[0],0x6982);TravelChecks.eq(Arrays.equals(r,MaintenanceChecks.cmd(0x69,new byte[0],0x9000)),"PIN-less station reads full trip receipt");
  }
 }
 static void coalesceCapacityAndLegacy(){
  AppletChecks.install();TravelChecks.renew(0,1,"2026-06-01");buy(1,2,"2026-06-01",false);TravelChecks.eq(state().size()==2,"Legacy pass retained by first scheduled purchase");
  buy(2,1,"2026-06-01",false);TravelChecks.eq(state().getFirst().equals(new Pass(1,"2026-06-01","2026-07-30")),"Same product coalesces adjacent paid periods");
  AppletChecks.install();int counter=0;for(int scope:new int[]{1,3,2,3,1,3,2,3}){buy(counter,scope,"2026-06-01",false);counter++;}
  var before=state();byte[] full=buy(8,1,"2026-06-01",true);outcome(full,9,3,0,0,0,2,7);TravelChecks.eq(state().equals(before),"Full schedule rejects without evicting paid bookings");
  buy(9,1,"2026-07-01",false);TravelChecks.eq(state().size()==8,"Expired slot reclaimed on successful purchase");
  AppletChecks.install();TravelChecks.write(0x7B,request(UUID.randomUUID(),0,1,"2099-12-03",false),0x6A80);WalletChecks.wallet(0,0);
  AppletChecks.install();AppletChecks.correct();AppletChecks.send("807B010018"+HexFormat.of().formatHex(request(UUID.randomUUID(),0,1,"2026-06-01",false)),0x6A86);MaintenanceChecks.cmd(0x7A,new byte[0],0x6982);
 }
 public static void main(String[] args){calendarAndWallet();coalesceCapacityAndLegacy();System.out.println("PASS: independent current/future passes, combined/single transitions, inclusive station dates, insufficient, capacity, legacy, replay and PIN isolation.");}
}
