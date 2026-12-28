package vn.transport.desktop;

import java.util.HexFormat;
import javax.smartcardio.CommandAPDU;
import org.junit.jupiter.api.Test;
import vn.transport.desktop.card.codec.ApduCodec;
import vn.transport.desktop.card.transport.PcscCommands;
import static org.junit.jupiter.api.Assertions.*;

class PcscCommandsTest {
 @Test void t0UsesSafeAliasesForAllWalletAndTravelCommands(){
  for(int ins=0x60;ins<=0x69;ins++){
   var original=new CommandAPDU(0x80,ins,0,0,256);var wire=PcscCommands.adapt(original,"T=0");
   assertEquals(ins+0x10,wire.getINS());assertEquals(256,wire.getNe());assertEquals(ins,original.getINS());
  }
 }
 @Test void commandBodyAndLengthArePreservedExactly(){
  byte[] data=HexFormat.of().parseHex("0102030405060708090A0B0C0D0E0F100001000186A0");
  var original=new CommandAPDU(0x80,0x61,0,0,data,256);byte[] expected=original.getBytes();expected[1]=0x71;
  assertArrayEquals(expected,PcscCommands.adapt(original,"T=0").getBytes());
  assertArrayEquals(data,original.getData());
 }
 @Test void t1AndNonfinancialCommandsKeepTheirWireEncoding(){
  for(int ins:new int[]{0x10,0x11,0x12,0x13,0x20,0x30,0x40,0x50,0x51,0x52}){
   var command=new CommandAPDU(0x80,ins,0,0,256);assertSame(command,PcscCommands.adapt(command,"T=0"));
  }
  var legacy=new CommandAPDU(0x80,0x60,0,0,256);assertSame(legacy,PcscCommands.adapt(legacy,"T=1"));
  var otherClass=new CommandAPDU(0,0x60,0,0,256);assertSame(otherClass,PcscCommands.adapt(otherClass,"T=0"));
 }
 @Test void t0CapableStatusRetainsTheWalletAndTravelCapabilities()throws Exception{
  assertEquals(63,ApduCodec.status(new byte[]{2,1,5,63}).capabilities());
  assertEquals(31,ApduCodec.status(new byte[]{2,1,5,31}).capabilities());
 }
}
