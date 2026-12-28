package vn.transport.desktop;
import java.time.LocalDate;
import java.nio.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import vn.transport.desktop.model.*;
import vn.transport.desktop.card.client.*;

class CustomPassStartTest {
 static String receipt(UUID id,List<PassPeriod> passes,LocalDate chosen){
  byte[] raw=HexFormat.of().parseHex(ScheduledPassTest.receipt(id,3,3,2,true,300000,1000000,700000,1,0,passes));var b=ByteBuffer.allocate(raw.length+4).put(raw,0,raw.length-2);TravelClientTest.date(b,chosen);return HexFormat.of().formatHex(b.putShort((short)0x9000).array());
 }
 @Test void chosenDateCanBeLaterThanDefaultAndCannotOverlapAnyPaidPeriod(){
  var day=LocalDate.of(2026,6,1);var passes=List.of(ScheduledPassTest.p(1,"2026-06-01","2026-06-30"),ScheduledPassTest.p(2,"2026-07-15","2026-08-13"));
  assertEquals(LocalDate.of(2026,8,14),PassCalendar.next(passes,3,day).start());
  var later=PassCalendar.at(passes,3,day,LocalDate.of(2026,9,1));assertEquals(LocalDate.of(2026,9,30),later.end());assertEquals(passes,PassCalendar.add(passes,later,day).subList(0,2));
  assertThrows(IllegalArgumentException.class,()->PassCalendar.at(passes,3,day,LocalDate.of(2026,6,30)));
  assertThrows(IllegalArgumentException.class,()->PassCalendar.at(passes,3,day,LocalDate.of(2026,7,14)));
  assertThrows(IllegalArgumentException.class,()->PassCalendar.at(passes,2,day,day.minusDays(1)));
  assertDoesNotThrow(()->PassCalendar.at(passes,2,day,day.plusDays(1)));
 }
 @Test void explicitRequestAndRecoveredReceiptBindTheChosenDate()throws Exception{
  UUID id=UUID.randomUUID();var chosen=LocalDate.of(2027,1,15);var passes=List.of(ScheduledPassTest.p(1,"2026-12-02","2026-12-31"),new PassPeriod(2,chosen,chosen.plusDays(29)));
  var script=new CardClientTest.Script("019000",receipt(id,passes,chosen));var card=new CardClient(script);assertTrue(card.supportsCustomPassStart());
  var result=card.bookPassAt(id,2,2,LocalDate.of(2026,12,2),true,chosen);assertEquals(chosen,result.requestedStart());assertEquals(passes,result.passes());assertEquals(0x7F,script.commands.getLast().getINS());assertEquals(28,script.commands.getLast().getNc());assertEquals(2027,ByteBuffer.wrap(script.commands.getLast().getData()).getShort(24));
  var wrong=new CardClient(new CardClientTest.Script(receipt(id,passes,chosen.plusDays(1))));assertThrows(CardError.class,()->wrong.bookPassAt(id,2,2,LocalDate.of(2026,12,2),true,chosen));
 }
 @Test void olderAppletCanBeDetectedBeforeCreatingFinancialWork()throws Exception{
  var script=new CardClientTest.Script("6D00");assertFalse(new CardClient(script).supportsCustomPassStart());assertEquals(List.of(0x15),script.commands.stream().map(c->c.getINS()).toList());
 }
 @Test void productCodesAndFullPricesStayStable(){assertEquals("BUS30",PassCalendar.code(1));assertEquals("MET30",PassCalendar.code(2));assertEquals("ALL30",PassCalendar.code(3));assertEquals(200000,vn.transport.desktop.application.TravelService.fee(1));assertEquals(300000,vn.transport.desktop.application.TravelService.fee(2));assertEquals(450000,vn.transport.desktop.application.TravelService.fee(3));}
}
