import java.util.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
public class MaintenanceChecks {
 static byte[] cmd(int ins,byte[] b,int sw) {return AppletChecks.send("80"+String.format("%02X",ins)+"0000"+String.format("%02X",b.length)+HexFormat.of().formatHex(b),sw);}
 static byte[] header(UUID id,int revision,byte[] tail) {return ByteBuffer.allocate(18+tail.length).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)revision).put(tail).array();}
 static void check(boolean b) {if(!b)throw new AssertionError();}
 public static void main(String[] args) {
  AppletChecks.install();UUID id=UUID.randomUUID();byte[] name="Tên Mới".getBytes(StandardCharsets.UTF_8);
  byte[] body=ByteBuffer.allocate(name.length+6).put((byte)name.length).put(name).putShort((short)2001).put((byte)3).put((byte)2).put((byte)2).array();
  cmd(0x50,header(id,1,body),0x6982);AppletChecks.correct();cmd(0x50,header(id,2,body),0x6985);cmd(0x50,header(id,1,body),0x6982);
  AppletChecks.correct();cmd(0x50,header(id,1,body),0x9000);AppletChecks.send("8030000000",0x6982);AppletChecks.correct();
  check(new String(AppletChecks.send("8030000000",0x9000),StandardCharsets.UTF_8).contains("Tên Mới"));
  check(ByteBuffer.wrap(AppletChecks.send("8013000000",0x9000)).getShort()==2);
  AppletChecks.correct();cmd(0x50,header(id,2,body),0x6985);
  UUID photoId=UUID.randomUUID();AppletChecks.correct();cmd(0x52,header(photoId,2,new byte[]{0,4}),0x9000);
  cmd(0x53,new byte[]{0,0,1,2},0x9000);cmd(0x54,Arrays.copyOf(header(photoId,2,new byte[0]),16),0x6985);
  AppletChecks.card.deselect();AppletChecks.card.select();cmd(0x53,new byte[]{0,2,3,4},0x6982);
  check(ByteBuffer.wrap(AppletChecks.send("8013000000",0x9000)).getShort(2)==0);
  AppletChecks.correct();cmd(0x52,header(photoId,2,new byte[]{0,4}),0x9000);cmd(0x53,new byte[]{0,0,1,2,3,4},0x9000);cmd(0x54,Arrays.copyOf(header(photoId,2,new byte[0]),16),0x9000);
  cmd(0x55,new byte[]{0,0,4},0x6982);AppletChecks.correct();check(Arrays.equals(cmd(0x55,new byte[]{0,0,4},0x9000),new byte[]{1,2,3,4}));
  UUID failed=UUID.randomUUID();AppletChecks.correct();cmd(0x52,header(failed,3,new byte[]{0,5}),0x9000);cmd(0x53,new byte[]{0,1,9},0x6A80);AppletChecks.send("8011000000",0x9000);
  AppletChecks.correct();check(Arrays.equals(cmd(0x55,new byte[]{0,0,4},0x9000),new byte[]{1,2,3,4}));
  UUID pin=UUID.randomUUID();AppletChecks.correct();cmd(0x51,header(pin,3,"654321".getBytes(StandardCharsets.US_ASCII)),0x9000);
  AppletChecks.send("8030000000",0x6982);AppletChecks.send("8020000006313233343536",0x63C4);AppletChecks.send("8020000006363534333231",0x9000);
  byte[] receipt=AppletChecks.send("8014000000",0x9000);check(receipt[16]==3&&ByteBuffer.wrap(receipt).getShort(17)==4);
  check(ByteBuffer.wrap(receipt).getLong()==pin.getMostSignificantBits());
  System.out.println("PASS: maintenance source checks "+AppletChecks.checks+" APDUs (not JCIDE evidence)");
 }
}
