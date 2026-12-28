package vn.transport.desktop;

import java.nio.*;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import vn.transport.desktop.model.*;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.codec.ApduCodec;

class ScheduledPassTest {
 static PassPeriod p(int scope,String start,String end){return new PassPeriod(scope,LocalDate.parse(start),LocalDate.parse(end));}
 static byte[] calendar(List<PassPeriod> passes){var b=ByteBuffer.allocate(1+9*passes.size()).put((byte)passes.size());for(var p:passes){b.put((byte)p.scope());TravelClientTest.date(b,p.start());TravelClientTest.date(b,p.end());}return b.array();}
 static String receipt(UUID id,int counter,int kind,int route,boolean wallet,int charge,int before,int after,int result,int reason,List<PassPeriod> passes){
  var first=PassState.scheduled(passes);byte[] header=HexFormat.of().parseHex(TravelClientTest.receipt(id,counter,kind,route,kind==3?0:1,wallet,charge,before,after,result,reason,first.passScope(),first.passStart(),first.passEnd()));
  byte[] calendar=calendar(passes);return HexFormat.of().formatHex(ByteBuffer.allocate(49+calendar.length+2).put(header,0,49).put(calendar).putShort((short)0x9000).array());
 }
 @Test void previewsRespectBothCurrentAndQueuedRights(){
  var day=LocalDate.of(2026,6,1);var singles=List.of(p(1,"2026-06-01","2026-06-30"),p(2,"2026-06-11","2026-07-10"));
  assertEquals(p(3,"2026-07-11","2026-08-09"),PassCalendar.next(singles,3,day));
  assertEquals(p(1,"2026-07-01","2026-07-30"),PassCalendar.next(singles,1,day));
  var combined=PassCalendar.add(singles,PassCalendar.next(singles,3,day),day);
  assertEquals(p(1,"2026-08-10","2026-09-08"),PassCalendar.next(combined,1,day));assertEquals(p(2,"2026-08-10","2026-09-08"),PassCalendar.next(combined,2,day));
  assertEquals("Chờ hiệu lực",PassCalendar.status(combined.getLast(),day));
  assertThrows(IllegalArgumentException.class,()->PassCalendar.checked(List.of(singles.getFirst(),p(3,"2026-06-30","2026-07-29"))));
 }
 @Test void statusAndBookingsReadUseTheNewWireLayout()throws Exception{
  assertEquals(255,ApduCodec.status(new byte[]{2,1,5,(byte)255}).capabilities());
  var passes=List.of(p(1,"2026-12-02","2026-12-31"),p(2,"2026-12-02","2026-12-31"),p(3,"2027-01-01","2027-01-30"));
  var script=new CardClientTest.Script("020105FF9000",HexFormat.of().formatHex(calendar(passes))+"9000","000200030D40"+HexFormat.of().formatHex(calendar(passes))+"9000");
  var card=new CardClient(script);card.getStatus();assertEquals(passes,card.pass().periods());var state=card.stationState();assertEquals(200000,state.wallet().balance());assertEquals(passes,state.pass().periods());assertEquals(List.of(0x10,0x7A,0x7D),script.commands.stream().map(c->c.getINS()).toList());
 }
 @Test void newReceiptsPreserveAllPassesAndUseExplicitScheduledWrites()throws Exception{
  var passes=List.of(p(1,"2026-12-02","2026-12-31"),p(2,"2026-12-02","2026-12-31"));UUID id=UUID.randomUUID();var script=new CardClientTest.Script(receipt(id,2,3,2,true,300000,500000,200000,1,0,passes));
  var result=new CardClient(script).bookPass(id,1,2,LocalDate.of(2026,12,2),true);assertEquals(passes,result.passes());assertEquals(1,result.passScope());assertEquals(0x7B,script.commands.getFirst().getINS());assertEquals(24,script.commands.getFirst().getNc());
 }
 @Test void overlappingOrTruncatedCalendarAndWrongReceiptVersionAreRejected()throws Exception{
  UUID id=UUID.randomUUID();var overlaps=List.of(p(1,"2026-12-02","2026-12-31"),p(3,"2026-12-20","2027-01-18"));
  assertThrows(CardError.class,()->new CardClient(new CardClientTest.Script(receipt(id,2,3,3,false,0,0,0,1,0,overlaps))).latestTravel());
  var script=new CardClientTest.Script("020105FF9000","01"+"00".repeat(8)+"9000");var card=new CardClient(script);card.getStatus();assertThrows(CardError.class,card::pass);
  var old=TravelClientTest.receipt(id,2,3,1,0,false,0,0,0,1,0,1,LocalDate.of(2026,12,2),LocalDate.of(2026,12,31));assertThrows(CardError.class,()->new CardClient(new CardClientTest.Script(old)).bookPass(id,1,1,LocalDate.of(2026,12,2),false));
 }
}
