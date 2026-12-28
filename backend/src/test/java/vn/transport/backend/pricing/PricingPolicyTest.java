package vn.transport.backend.pricing;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class PricingPolicyTest {
 PricingService.Policy policy(){return new PricingService.Policy(1,List.of(200000,300000,450000),List.of(8000,15000),List.of(0,60,40,80),List.of(0,60,40,80));}
 @Test void agreedDiscountsApplyToEveryProductAndTrip(){
  int[][] passes={{200000,300000,450000},{80000,120000,180000},{120000,180000,270000},{40000,60000,90000}};
  int[][] trips={{8000,15000},{3200,6000},{4800,9000},{1600,3000}};
  for(int priority=0;priority<4;priority++){for(int scope=1;scope<=3;scope++)assertEquals(passes[priority][scope-1],PricingService.quote(policy(),"RENEW",scope,priority).payable());for(int route=1;route<=2;route++)assertEquals(trips[priority][route-1],PricingService.quote(policy(),"TRIP",route,priority).payable());}
 }
 @Test void roundingBoundsAndFreeTickets(){assertEquals(80001,PricingService.payable(200001,60));assertEquals(1,PricingService.payable(1,99));assertEquals(0,PricingService.payable(10000000,100));assertEquals(10000000,PricingService.payable(10000000,0));}
 @Test void rejectsMalformedPolicyAndKeepsNormalCategoryAtBasePrice(){
  assertThrows(RuntimeException.class,()->PricingService.checked(new PricingService.Policy(1,List.of(0,1,1),List.of(1,1),List.of(0,60,40,80),List.of(0,60,40,80))));
  assertThrows(RuntimeException.class,()->PricingService.checked(new PricingService.Policy(1,List.of(1,1,1),List.of(1,1),List.of(1,60,40,80),List.of(0,60,40,80))));
  assertThrows(RuntimeException.class,()->PricingService.checked(new PricingService.Policy(1,List.of(1,1,1),List.of(1,1),List.of(0,101,40,80),List.of(0,60,40,80))));
  assertThrows(RuntimeException.class,()->PricingService.quote(policy(),"RENEW",4,1));
 }
}
