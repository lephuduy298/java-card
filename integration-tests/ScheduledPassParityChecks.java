import java.time.LocalDate;
import java.util.*;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.model.PassPeriod;
import vn.transport.backend.travel.TravelPolicy;

/** Compare actual applet/APDU results with backend rules and desktop previews. No DB/PCSC. */
public final class ScheduledPassParityChecks {
 static void check(boolean ok,String text){if(!ok)throw new AssertionError(text);}
 static List<PassPeriod> desktop(List<TravelPolicy.Pass> passes){return passes.stream().map(p->new PassPeriod(p.scope(),p.start(),p.end())).toList();}
 public static void main(String[] args)throws Exception{
  int count=0;
  for(int priority=0;priority<=3;priority++){
   var source=new IssuanceEndToEnd.SourceCard();var card=new CardClient(source);card.connect("source-harness");
   card.initialize("a".repeat(32),UUID.randomUUID(),"CALENDAR2026","Calendar",LocalDate.of(2000,1,1),priority,"123456".toCharArray());
   card.verifyPin("123456".toCharArray());card.topUp(UUID.randomUUID(),0,5000000);
   int balance=5000000,counter=1;List<TravelPolicy.Pass> passes=List.of();var random=new Random(421+priority);
   for(int i=0;i<120;i++){
    boolean renewal=i%4!=3,wallet=i%5!=0;int route=1+random.nextInt(renewal?3:2);
    LocalDate day=LocalDate.of(2026,6,1).plusDays(renewal?i/3:random.nextInt(200));
    LocalDate requested=renewal&&i%7==0?vn.transport.backend.travel.PassCalendar.next(passes,route,day).start().plusDays(5):null;
    var predicted=vn.transport.backend.travel.PassCalendar.evaluate(renewal?"RENEW":"TRIP",route,day,wallet,priority,balance,passes,requested);
    if(renewal){var preview=vn.transport.desktop.model.PassCalendar.next(desktop(passes),route,day);var next=vn.transport.backend.travel.PassCalendar.next(passes,route,day);check(preview.equals(new PassPeriod(next.scope(),next.start(),next.end())),"Preview mismatch");}
    UUID id=UUID.randomUUID();card.verifyPin("123456".toCharArray());var actual=renewal?(requested==null?card.bookPass(id,counter,route,day,wallet):card.bookPassAt(id,counter,route,day,wallet,requested)):card.scheduledTrip(id,counter,route,1,day,wallet,true);
    check(Objects.equals(requested,actual.requestedStart()),"Chosen start differs in receipt");
    check(actual.counter()==counter+1&&actual.balanceBefore()==balance,"Counter/balance before");
    check(actual.charge()==predicted.charge()&&actual.balanceAfter()==predicted.balanceAfter(),"Money differs across applet/backend");
    check(actual.result().equals(predicted.result())&&actual.reason().equals(predicted.reason()),"Decision differs across applet/backend");
    check(actual.passes().equals(desktop(predicted.passes())),"Paid calendar differs across applet/backend");
    if(renewal&&actual.result().equals("SUCCESS")){var next=requested==null?vn.transport.desktop.model.PassCalendar.next(desktop(passes),route,day):vn.transport.desktop.model.PassCalendar.at(desktop(passes),route,day,requested);check(vn.transport.desktop.model.PassCalendar.add(desktop(passes),next,day).equals(actual.passes()),"Desktop resulting calendar differs");}
    if(renewal&&i%17==0){card.verifyPin("123456".toCharArray());var replay=requested==null?card.bookPass(id,counter,route,day,wallet):card.bookPassAt(id,counter,route,day,wallet,requested);check(actual.equals(replay),"Replay changed receipt");}
    passes=predicted.passes();balance=actual.balanceAfter();counter++;count++;
    if(i%23==0){card.disconnect();card.connect("source-harness");card.verifyPin("123456".toCharArray());check(card.pass().periods().equals(desktop(passes)),"Calendar lost after reconnect");}
   }
   card.disconnect();
  }
  System.out.println("PASS: "+count+" seeded applet/backend/desktop comparisons across all priorities, cash/wallet, bookings/trips, capacity, reconnect and replay.");
  priced();
 }
 static void priced()throws Exception{
  int count=0;
  for(int priority=0;priority<4;priority++){
   var source=new IssuanceEndToEnd.SourceCard();var card=new CardClient(source);card.connect("source-harness");card.initialize("b".repeat(32),UUID.randomUUID(),"PRICED2026","Pricing",LocalDate.of(2000,1,1),priority,"123456".toCharArray());check(card.supportsDynamicPricing(),"Dynamic pricing feature");check(card.pricingPriority()==priority,"Actual category");card.verifyPin("123456".toCharArray());card.topUp(UUID.randomUUID(),0,5000000);
   int balance=5000000,counter=1;List<TravelPolicy.Pass> passes=List.of();var random=new Random(1701+priority);
   for(int i=0;i<120;i++){
    var policy=i<30?new vn.transport.desktop.model.FarePolicy(1,List.of(200000,300000,450000),List.of(8000,15000),List.of(0,60,40,80),List.of(0,60,40,80)):new vn.transport.desktop.model.FarePolicy(2+i/30,List.of(123457,333333,765433),List.of(10001,20001),List.of(0,100,0,99),List.of(0,33,25,50));
    boolean renewal=i%4!=3,wallet=i%5!=0;int route=1+random.nextInt(renewal?3:2);LocalDate day=LocalDate.of(2026,6,1).plusDays(i*10L);var quote=policy.quote(renewal?"RENEW":"TRIP",route,priority);
    LocalDate requested=renewal&&i%7==0?vn.transport.backend.travel.PassCalendar.next(passes,route,day).start().plusDays(7):null;
    var predicted=vn.transport.backend.travel.PassCalendar.evaluate(renewal?"RENEW":"TRIP",route,day,wallet,priority,balance,passes,requested,quote.payable());UUID id=UUID.randomUUID();
    if(renewal)card.verifyPin("123456".toCharArray());var actual=renewal?card.bookPassPriced(id,counter,route,day,wallet,requested,quote):card.pricedTrip(id,counter,route,1,day,wallet,true,quote);
    check(actual.counter()==counter+1&&actual.balanceBefore()==balance,"Priced counter");check(actual.pricing().equals(quote),"Receipt price/version/category binding");check(actual.charge()==predicted.charge()&&actual.balanceAfter()==predicted.balanceAfter(),"Configured amount differs across card/backend");check(actual.result().equals(predicted.result())&&actual.reason().equals(predicted.reason()),"Configured decision differs");check(actual.passes().equals(desktop(predicted.passes())),"Configured pass calendar differs");check(Objects.equals(requested,actual.requestedStart()),"Priced chosen start differs");
    if(renewal&&i%17==0){card.verifyPin("123456".toCharArray());check(actual.equals(card.bookPassPriced(id,counter,route,day,wallet,requested,quote)),"Priced replay changed money or snapshot");}
    passes=predicted.passes();balance=actual.balanceAfter();counter++;count++;
    if(i%23==0){card.disconnect();card.connect("source-harness");card.verifyPin("123456".toCharArray());check(actual.equals(card.latestTravel()),"Frozen priced receipt lost after reconnect");}
   }card.disconnect();
  }System.out.println("PASS: "+count+" configured-price comparisons across all categories, price revisions, free tickets, rounding, cash/wallet, stations, bookings and replay.");
 }
}
