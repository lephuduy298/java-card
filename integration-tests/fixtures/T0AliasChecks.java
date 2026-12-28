import java.util.*;

/** Checks the applet's 7x entry points, including the normal PIN and receipt rules. */
public class T0AliasChecks {
 static final byte[] EMPTY=new byte[0];
 static byte[] command(int ins,byte[] body,int sw){return MaintenanceChecks.cmd(ins,body,sw);}
 public static void main(String[] args){
  AppletChecks.install();
  for(int ins:new int[]{0x70,0x71,0x72,0x73,0x74,0x75,0x76})command(ins,EMPTY,0x6982);
  AppletChecks.correct();command(0x70,EMPTY,0x9000);command(0x73,EMPTY,0x9000);
  UUID topup=UUID.randomUUID();byte[] top=WalletChecks.request(topup,0,100000);
  command(0x71,top,0x9000);command(0x70,EMPTY,0x6982);
  AppletChecks.correct();command(0x72,EMPTY,0x9000);
  command(0x70,EMPTY,0x9000);
  byte[] renewal=TravelChecks.request(UUID.randomUUID(),1,1,0,"2026-12-02",0,true);
  command(0x75,renewal,0x9000);command(0x73,EMPTY,0x6982);
  AppletChecks.correct();command(0x76,EMPTY,0x9000);command(0x73,EMPTY,0x9000);
  byte[] trip=TravelChecks.request(UUID.randomUUID(),2,1,1,"2026-12-02",0,false);
  command(0x74,trip,0x9000);command(0x70,EMPTY,0x6982);
  command(0x77,EMPTY,0x9000);
  byte[] station=TravelChecks.request(UUID.randomUUID(),3,1,2,"2026-12-02",0,false);
  byte[] result=command(0x78,station,0x9000);WalletChecks.check(Arrays.equals(result,command(0x79,EMPTY,0x9000)),"Station alias receipt");
  AppletChecks.send("8030000000",0x6982);command(0x70,EMPTY,0x6982);
  AppletChecks.correct();command(0x71,new byte[1],0x6700);command(0x70,EMPTY,0x6982);
  AppletChecks.correct();command(0x75,new byte[1],0x6700);command(0x70,EMPTY,0x6982);
  System.out.println("PASS: T=0-safe wallet/travel aliases, PIN checks, financial receipts and write-error session reset.");
 }
}
