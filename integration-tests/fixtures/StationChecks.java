import java.util.*;

/** Travel-only commands work without presenting a PIN and never grant counter access. */
public final class StationChecks {
 static final byte[] EMPTY=new byte[0];
 static byte[] cmd(int ins,byte[] data,int sw){return MaintenanceChecks.cmd(ins,data,sw);}
 static void lockedCounter(){
  cmd(0x30,EMPTY,0x6982);cmd(0x60,EMPTY,0x6982);
  cmd(0x61,WalletChecks.request(UUID.randomUUID(),0,1000),0x6982);
  cmd(0x65,TravelChecks.request(UUID.randomUUID(),0,1,0,"2026-12-02",0,true),0x6982);
 }
 public static void main(String[] args){
  AppletChecks.blank();cmd(0x67,EMPTY,0x6985);cmd(0x68,new byte[25],0x6985);cmd(0x69,EMPTY,0x6985);
  AppletChecks.install();AppletChecks.tries(5);
  TravelChecks.eq(Arrays.equals(cmd(0x67,EMPTY,0x9000),new byte[15]),"Station snapshot contains only wallet/pass");lockedCounter();
  UUID id=UUID.randomUUID();byte[] request=TravelChecks.request(id,0,1,1,"2026-12-02",0,false);
  byte[] result=cmd(0x68,request,0x9000);TravelChecks.result(result,1,2,0,0,0,2,2);
  TravelChecks.eq(Arrays.equals(result,cmd(0x69,EMPTY,0x9000)),"Station receipt");
  TravelChecks.eq(Arrays.equals(result,cmd(0x68,request,0x9000)),"Same UUID never charges twice");
  lockedCounter();AppletChecks.tries(5);
  AppletChecks.correct();cmd(0x67,EMPTY,0x9000);cmd(0x30,EMPTY,0x6982);
  AppletChecks.correct();AppletChecks.send("8067010000",0x6A86);cmd(0x30,EMPTY,0x6982);
  WalletChecks.top(UUID.randomUUID(),1,100000,0x9000);
  request=TravelChecks.request(UUID.randomUUID(),2,2,1,"2026-12-02",1,false);
  TravelChecks.result(cmd(0x68,request,0x9000),3,2,15000,100000,85000,1,0);AppletChecks.tries(5);
  TravelChecks.renew(3,3,"2026-12-02");cmd(0x69,EMPTY,0x6A88);
  TravelChecks.result(cmd(0x68,TravelChecks.request(UUID.randomUUID(),4,1,1,"2026-12-02",0,false),0x9000),5,2,0,85000,85000,1,0);
  AppletChecks.card.deselect();AppletChecks.card.select();cmd(0x67,EMPTY,0x9000);lockedCounter();
  for(int i=4;i>=0;i--)AppletChecks.wrong(i);
  cmd(0x67,EMPTY,0x6983);cmd(0x68,request,0x6983);cmd(0x69,EMPTY,0x6983);AppletChecks.tries(0);
  System.out.println("PASS: station snapshot/trips/receipt without VERIFY, explicit wallet, replay, counter isolation, session reset and blocked-card handling.");
 }
}
