package vn.transport.backend.travel;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PassCalendarTest {
 final LocalDate day=LocalDate.of(2026,6,1);
 TravelPolicy.Pass p(int scope,String start,String end){return new TravelPolicy.Pass(scope,LocalDate.parse(start),LocalDate.parse(end));}
 @Test void twoIndependentRoutesThenCombinedThenSingles(){
  var singles=List.of(p(1,"2026-06-01","2026-06-30"),p(2,"2026-06-11","2026-07-10"));
  assertEquals(p(1,"2026-07-01","2026-07-30"),PassCalendar.next(singles,1,day));
  assertEquals(p(3,"2026-07-11","2026-08-09"),PassCalendar.next(singles,3,day));
  var booked=PassCalendar.evaluate("RENEW",3,day,true,0,500000,singles);
  assertEquals(50000,booked.balanceAfter());assertEquals(3,booked.passes().size());assertEquals(singles,booked.passes().subList(0,2));
  assertEquals(p(1,"2026-08-10","2026-09-08"),PassCalendar.next(booked.passes(),1,day));
  assertEquals(p(2,"2026-08-10","2026-09-08"),PassCalendar.next(booked.passes(),2,day));
  assertEquals(p(3,"2026-08-10","2026-09-08"),PassCalendar.next(booked.passes(),3,day));
 }
 @Test void validityUsesRouteAndInclusiveDatesNotBookingOrder(){
  var passes=List.of(p(1,"2026-06-01","2026-06-30"),p(2,"2026-06-11","2026-07-10"),p(3,"2026-07-11","2026-08-09"));
  assertEquals("SUCCESS",PassCalendar.evaluate("TRIP",1,LocalDate.of(2026,6,30),false,0,123,passes).result());
  assertEquals("NOT_YET_VALID",PassCalendar.evaluate("TRIP",1,LocalDate.of(2026,7,5),false,0,123,passes).reason());
  assertEquals("SUCCESS",PassCalendar.evaluate("TRIP",2,LocalDate.of(2026,7,5),false,0,123,passes).result());
  for(int route=1;route<=2;route++)for(String d:List.of("2026-07-11","2026-08-09"))assertEquals(0,PassCalendar.evaluate("TRIP",route,LocalDate.parse(d),true,0,100000,passes).charge());
  assertEquals("EXPIRED",PassCalendar.evaluate("TRIP",1,LocalDate.of(2026,8,10),false,0,123,passes).reason());
 }
 @Test void insufficientKeepsExpiredCurrentAndQueuedPassesExactly(){
  var passes=List.of(p(1,"2026-05-01","2026-05-30"),p(2,"2026-06-01","2026-06-30"),p(3,"2026-07-01","2026-07-30"));
  var rejected=PassCalendar.evaluate("RENEW",1,day,true,0,199999,passes);
  assertEquals("INSUFFICIENT",rejected.reason());assertEquals(199999,rejected.balanceAfter());assertEquals(passes,rejected.passes());
 }
 @Test void overlapChecksIncludeQueuedBookingsAndRespectDateEdges(){
  assertThrows(RuntimeException.class,()->PassCalendar.checked(List.of(p(1,"2026-06-01","2026-06-30"),p(3,"2026-06-30","2026-07-29"))));
  assertDoesNotThrow(()->PassCalendar.checked(List.of(p(1,"2026-06-01","2026-06-30"),p(3,"2026-07-01","2026-07-30"))));
  assertDoesNotThrow(()->PassCalendar.checked(List.of(p(1,"2026-06-01","2026-06-30"),p(2,"2026-06-01","2026-06-30"))));
  assertThrows(RuntimeException.class,()->PassCalendar.next(List.of(),1,LocalDate.of(2099,12,3)));
 }
 @Test void coalescesWithoutLosingDaysAndNeverEvictsFutureBookings(){
  var current=List.of(p(1,"2026-06-01","2026-06-30"));var renewed=PassCalendar.evaluate("RENEW",1,day,false,0,0,current);
  assertEquals(List.of(p(1,"2026-06-01","2026-07-30")),renewed.passes());
  List<TravelPolicy.Pass> passes=List.of();for(int scope:new int[]{1,3,2,3,1,3,2,3})passes=PassCalendar.evaluate("RENEW",scope,day,false,0,0,passes).passes();
  var rejected=PassCalendar.evaluate("RENEW",1,day,true,0,1000000,passes);assertEquals("SCHEDULE_FULL",rejected.reason());assertEquals(0,rejected.charge());assertEquals(1000000,rejected.balanceAfter());assertEquals(passes,rejected.passes());
  assertEquals(8,PassCalendar.evaluate("RENEW",1,day.plusDays(30),false,0,0,passes).passes().size());
 }
 @Test void explicitStartPreservesCurrentRightsAndRejectsOnlyActualOverlap(){
  var passes=List.of(p(1,"2026-06-01","2026-06-30"),p(2,"2026-07-15","2026-08-13"));var chosen=LocalDate.of(2026,9,1);
  var paid=PassCalendar.evaluate("RENEW",3,day,true,0,1000000,passes,chosen);assertEquals(450000,paid.charge());assertEquals(550000,paid.balanceAfter());assertEquals(List.of(passes.getFirst(),passes.getLast(),p(3,"2026-09-01","2026-09-30")),paid.passes());
  assertThrows(RuntimeException.class,()->PassCalendar.evaluate("RENEW",3,day,true,0,1000000,passes,LocalDate.of(2026,6,30)));
  assertThrows(RuntimeException.class,()->PassCalendar.evaluate("RENEW",3,day,true,0,1000000,passes,LocalDate.of(2026,7,14)));
  assertDoesNotThrow(()->PassCalendar.evaluate("RENEW",2,day,false,0,0,passes,LocalDate.of(2026,6,2)));
  assertThrows(RuntimeException.class,()->PassCalendar.evaluate("RENEW",1,day,false,0,0,passes,day.minusDays(1)));
  var rejected=PassCalendar.evaluate("RENEW",3,day,true,0,449999,passes,chosen);assertEquals("INSUFFICIENT",rejected.reason());assertEquals(passes,rejected.passes());assertEquals(449999,rejected.balanceAfter());
 }
}
