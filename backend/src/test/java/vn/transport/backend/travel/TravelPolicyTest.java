package vn.transport.backend.travel;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;
class TravelPolicyTest {
 final LocalDate day=LocalDate.of(2026,12,2);
 @Test void walletFareAndRejectedInsufficient() {
  var p=TravelPolicy.Pass.empty();
  assertEquals(4000,TravelPolicy.evaluate("TRIP",1,day,true,1,10000,p).charge());
  var r=TravelPolicy.evaluate("TRIP",2,day,true,0,100,p);
  assertEquals("INSUFFICIENT",r.reason());assertEquals(100,r.balanceAfter());assertEquals(15000,r.charge());
 }
 @Test void passFirstAndExplicitWalletFallback() {
  var p=new TravelPolicy.Pass(1,day,day.plusDays(29));
  assertEquals(0,TravelPolicy.evaluate("TRIP",1,day,false,0,10000,p).charge());
  assertEquals("WRONG_ROUTE",TravelPolicy.evaluate("TRIP",2,day,false,0,10000,p).reason());
  assertEquals("NO_PASS",TravelPolicy.evaluate("TRIP",1,day,false,3,0,TravelPolicy.Pass.empty()).reason());
 }
 @Test void cashRenewalNeverDebitsAndExtendsInclusive() {
  var r=TravelPolicy.evaluate("RENEW",1,day,false,0,123,TravelPolicy.Pass.empty());
  assertEquals(123,r.balanceAfter());assertEquals(day.plusDays(29),r.pass().end());assertEquals(0,r.charge());
  assertEquals(day.plusDays(59),TravelPolicy.evaluate("RENEW",1,day,false,0,123,r.pass()).pass().end());
  assertEquals("SCOPE_CHANGE_ACTIVE",TravelPolicy.evaluate("RENEW",2,day,false,0,123,r.pass()).reason());
 }
 @Test void walletRenewalChargesEveryScopeAndKeepsOldPassWhenInsufficient(){
  for(int scope=1;scope<=3;scope++)for(int priority=0;priority<=3;priority++){
   long fee=TravelPolicy.fee(scope);
   var bought=TravelPolicy.evaluate("RENEW",scope,day,true,priority,fee,TravelPolicy.Pass.empty());
   assertEquals("SUCCESS",bought.result());assertEquals(fee,bought.charge());assertEquals(0,bought.balanceAfter());assertEquals(scope,bought.pass().scope());assertEquals(day.plusDays(29),bought.pass().end());
   for(var pass:new TravelPolicy.Pass[]{TravelPolicy.Pass.empty(),new TravelPolicy.Pass(scope,day,day.plusDays(29)),new TravelPolicy.Pass(scope,day.plusDays(1),day.plusDays(30)),new TravelPolicy.Pass(scope,day.minusDays(31),day.minusDays(1))}){
    var refused=TravelPolicy.evaluate("RENEW",scope,day,true,priority,fee-1,pass);
    assertEquals("REJECTED",refused.result());assertEquals("INSUFFICIENT",refused.reason());assertEquals(fee,refused.charge());assertEquals(fee-1,refused.balanceAfter());assertEquals(pass,refused.pass());
    var paid=TravelPolicy.evaluate("RENEW",scope,day,true,priority,fee+123,pass);
    var cash=TravelPolicy.evaluate("RENEW",scope,day,false,priority,fee+123,pass);
    assertEquals("SUCCESS",paid.result());assertEquals(123,paid.balanceAfter());assertEquals(cash.pass(),paid.pass());
   }
  }
  var current=new TravelPolicy.Pass(1,day,day.plusDays(29));
  var refused=TravelPolicy.evaluate("RENEW",2,day,true,0,1000000,current);
  assertEquals("SCOPE_CHANGE_ACTIVE",refused.reason());assertEquals(0,refused.charge());assertEquals(1000000,refused.balanceAfter());assertEquals(current,refused.pass());
 }

 @Test void boundariesBothRoutesAllPrioritiesAndFreeTripStillProducesSuccess(){
  long[][] fares={{8000,4000,4000,0},{15000,7500,7500,0}};
  for(int route=1;route<=2;route++)for(int priority=0;priority<=3;priority++){
   var result=TravelPolicy.evaluate("TRIP",route,day,true,priority,20000,TravelPolicy.Pass.empty());
   assertEquals("SUCCESS",result.result());assertEquals(fares[route-1][priority],result.charge());assertEquals(20000-fares[route-1][priority],result.balanceAfter());
  }
  var pass=new TravelPolicy.Pass(3,day,day.plusDays(29));
  for(int route=1;route<=2;route++)for(var when:new LocalDate[]{day,day.plusDays(29)})assertEquals("SUCCESS",TravelPolicy.evaluate("TRIP",route,when,false,0,0,pass).result());
  assertEquals("NOT_YET_VALID",TravelPolicy.evaluate("TRIP",1,day.minusDays(1),false,0,0,pass).reason());
  assertEquals("EXPIRED",TravelPolicy.evaluate("TRIP",1,day.plusDays(30),false,0,0,pass).reason());
  assertEquals("WRONG_ROUTE",TravelPolicy.evaluate("TRIP",2,day.plusDays(40),false,0,0,new TravelPolicy.Pass(1,day,day.plusDays(29))).reason());
 }
 @Test void futurePassExtendsOldStartAndExpiredPassRestarts(){
  var future=new TravelPolicy.Pass(2,day.plusDays(1),day.plusDays(30));
  var extended=TravelPolicy.evaluate("RENEW",2,day,false,0,0,future).pass();assertEquals(future.start(),extended.start());assertEquals(future.end().plusDays(30),extended.end());
  var expired=new TravelPolicy.Pass(2,day.minusDays(31),day.minusDays(1));
  var restarted=TravelPolicy.evaluate("RENEW",1,day,false,0,0,expired).pass();assertEquals(1,restarted.scope());assertEquals(day,restarted.start());assertEquals(day.plusDays(29),restarted.end());
  assertThrows(vn.transport.backend.issuance.IssuanceFailure.class,()->TravelPolicy.evaluate("RENEW",1,LocalDate.of(2099,12,20),false,0,0,TravelPolicy.Pass.empty()));
 }
}
