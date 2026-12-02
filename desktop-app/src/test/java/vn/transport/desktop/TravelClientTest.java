package vn.transport.desktop;
import java.nio.*;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import vn.transport.desktop.card.codec.ApduCodec;
import vn.transport.desktop.card.client.*;

class TravelClientTest {
 static void date(ByteBuffer b,LocalDate d){if(d==null)b.putInt(0);else b.putShort((short)d.getYear()).put((byte)d.getMonthValue()).put((byte)d.getDayOfMonth());}
 static String receipt(UUID id,int counter,int kind,int route,int station,boolean allow,int charge,int before,int after,int result,int reason,int scope,LocalDate start,LocalDate end){
  var b=ByteBuffer.allocate(51).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)counter).put((byte)kind).put((byte)route).put((byte)station);
  date(b,LocalDate.of(2026,12,2));b.put((byte)(allow?1:0)).putInt(charge).putInt(before).putInt(after).put((byte)result).put((byte)reason).put((byte)scope);date(b,start);date(b,end);b.putShort((short)0x9000);return HexFormat.of().formatHex(b.array());
 }
 @Test void travelCapabilityAndPassReceiptCanBeDecoded() throws Exception {
  assertEquals(15,ApduCodec.status(new byte[]{2,1,5,15}).capabilities());
  var id=UUID.randomUUID();var s=new CardClientTest.Script("0107EA0C0207EA0C1F9000",receipt(id,2,2,1,1,false,0,50000,50000,1,0,1,LocalDate.of(2026,12,2),LocalDate.of(2026,12,31)));
  var card=new CardClient(s);assertEquals(LocalDate.of(2026,12,31),card.pass().passEnd());
  var r=card.trip(id,1,1,1,LocalDate.of(2026,12,2),false);assertEquals("SUCCESS",r.result());assertEquals(0,r.charge());assertEquals(25,s.commands.getLast().getNc());
 }
 @Test void inconsistentMoneyOrPassReceiptIsRejected() throws Exception {
  UUID id=UUID.randomUUID();var card=new CardClient(new CardClientTest.Script(receipt(id,1,2,1,1,true,8000,50000,43000,1,0,0,null,null)));
  assertThrows(CardError.class,()->card.trip(id,0,1,1,LocalDate.of(2026,12,2),true));
 }
}
