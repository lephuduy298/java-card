import java.util.*;

/** Wallet debit and monthly pass change share one applet transaction. */
public final class MonthlyPassWalletChecks {
 static byte[] body(UUID id,int counter,int scope,String date){
  byte[] result=Arrays.copyOf(TravelChecks.request(id,counter,scope,0,date,0,true),24);result[23]=1;return result;
 }
 static byte[] buy(int counter,int scope,String date){return TravelChecks.write(0x65,body(TravelChecks.id(),counter,scope,date),0x9000);}
 static void allFeesAndInsufficient(){
  for(int scope=1;scope<=3;scope++){
   int fee=new int[]{0,200000,300000,450000}[scope];
   AppletChecks.install();WalletChecks.top(TravelChecks.id(),0,fee-1,0x9000);
   byte[] refused=buy(1,scope,"2026-12-02");TravelChecks.result(refused,2,3,fee,fee-1,fee-1,2,1);
   TravelChecks.eq(refused[25]==1&&refused[40]==0,"insufficient keeps empty pass and wallet mode");WalletChecks.wallet(2,fee-1);
   WalletChecks.top(TravelChecks.id(),2,1,0x9000);
   byte[] paid=buy(3,scope,"2026-12-02");TravelChecks.result(paid,4,3,fee,fee,0,1,0);TravelChecks.pass(paid,scope,"2026-12-02","2026-12-31");
   refused=buy(4,scope,"2026-12-02");TravelChecks.result(refused,5,3,fee,0,0,2,1);TravelChecks.pass(refused,scope,"2026-12-02","2026-12-31");
   byte[] cash=TravelChecks.renew(5,scope,"2026-12-02");TravelChecks.result(cash,6,3,0,0,0,1,0);TravelChecks.pass(cash,scope,"2026-12-02","2027-01-30");
  }
 }
 static void replayAndCalendar(){
  AppletChecks.install();WalletChecks.top(TravelChecks.id(),0,1000000,0x9000);
  UUID id=TravelChecks.id();byte[] request=body(id,1,1,"2026-12-02"),receipt=TravelChecks.write(0x65,request,0x9000);
  TravelChecks.result(receipt,2,3,200000,1000000,800000,1,0);
  AppletChecks.card.deselect();AppletChecks.card.select();AppletChecks.correct();
  TravelChecks.eq(Arrays.equals(receipt,MaintenanceChecks.cmd(0x66,new byte[0],0x9000)),"lost response recoverable by read");
  TravelChecks.eq(Arrays.equals(receipt,TravelChecks.write(0x65,request,0x9000)),"wallet replay does not double debit");WalletChecks.wallet(2,800000);
  byte[] cash=Arrays.copyOf(request,23);TravelChecks.write(0x65,cash,0x6985);
  byte[] refused=buy(2,2,"2026-12-02");TravelChecks.result(refused,3,3,0,800000,800000,2,6);TravelChecks.pass(refused,1,"2026-12-02","2026-12-31");
  receipt=buy(3,1,"2026-12-01");TravelChecks.result(receipt,4,3,200000,800000,600000,1,0);TravelChecks.pass(receipt,1,"2026-12-02","2027-01-30");
  receipt=buy(4,3,"2027-01-31");TravelChecks.result(receipt,5,3,450000,600000,150000,1,0);TravelChecks.pass(receipt,3,"2027-01-31","2027-03-01");
  refused=buy(5,3,"2027-03-02");TravelChecks.result(refused,6,3,450000,150000,150000,2,1);TravelChecks.pass(refused,3,"2027-01-31","2027-03-01");
  request=body(TravelChecks.id(),6,3,"2027-03-02");request[23]=2;TravelChecks.write(0x65,request,0x6A80);WalletChecks.wallet(6,150000);
  AppletChecks.install();WalletChecks.top(TravelChecks.id(),0,200000,0x9000);TravelChecks.write(0x65,body(TravelChecks.id(),1,1,"2099-12-03"),0x6A80);WalletChecks.wallet(1,200000);
 }
 public static void main(String[] args){allFeesAndInsufficient();replayAndCalendar();System.out.println("PASS: monthly wallet fees, insufficient preserves pass/balance, legacy cash, replay, payment-mode conflict and calendar.");}
}
