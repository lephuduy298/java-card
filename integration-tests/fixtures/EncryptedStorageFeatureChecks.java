import java.util.*;
public final class EncryptedStorageFeatureChecks {
 public static void main(String[] args){
  AppletChecks.blank();if(!Arrays.equals(MaintenanceChecks.cmd(0x21,new byte[0],0x9000),new byte[]{1,1,0,0,7}))throw new AssertionError("blank encrypted feature");
  AppletChecks.send(AppletChecks.initialize("Feature demo"),0x9000);if(!Arrays.equals(MaintenanceChecks.cmd(0x21,new byte[0],0x9000),new byte[]{1,1,1,1,7}))throw new AssertionError("issued encrypted feature");
  MaintenanceChecks.cmd(0x21,new byte[]{1},0x6700);MaintenanceChecks.cmd(0x30,new byte[0],0x6982);
  for(int left=4;left>=0;left--)AppletChecks.wrong(left);if(!Arrays.equals(MaintenanceChecks.cmd(0x21,new byte[0],0x9000),new byte[]{1,1,1,1,7}))throw new AssertionError("locked feature remains issued");AppletChecks.tries(0);MaintenanceChecks.cmd(0x20,"123456".getBytes(java.nio.charset.StandardCharsets.US_ASCII),0x6983);
  System.out.println("PASS P5 applet feature: blank/issued format/key/scope, input rejected, no PIN authorization granted");
 }
}
