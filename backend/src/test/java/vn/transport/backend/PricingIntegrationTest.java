package vn.transport.backend;

import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.transport.backend.pricing.*;
import vn.transport.backend.travel.*;
import vn.transport.backend.issuance.*;
import vn.transport.backend.wallet.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest @ActiveProfiles("test") @Transactional
@org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
class PricingIntegrationTest {
 @Autowired JdbcTemplate db;@Autowired MockMvc mvc;@Autowired ObjectMapper json;@Autowired PricingService prices;@Autowired IssuanceService issuance;@Autowired TopUpService topups;@Autowired TravelService travel;
 final String actor="pricing_staff",counter="PRICING-COUNTER",bus="PRICING-BUS";final LocalDate day=LocalDate.of(2026,6,1);
 @BeforeEach void setup(){assertEquals("transport_admin_test",db.queryForObject("SELECT DATABASE()",String.class));for(String terminal:List.of(counter,bus))db.update("INSERT IGNORE INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Pricing',?,?)",terminal,terminal.equals(counter)?"QUAY_DICH_VU":"TRAM_XE_BUYT",TerminalBootstrap.hash("e".repeat(64)));}
 String card(int priority){var c=issuance.reserve(UUID.randomUUID(),"Pricing Card",LocalDate.of(2000,1,1),priority,actor,counter);issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),priority),actor,counter);return c.cardHandle();}
 void fund(String h,long amount){var t=topups.reserve(new TopUpService.Request(UUID.randomUUID(),h,0,0L,amount),actor,counter,false);topups.confirm(t.id(),new TopUpService.Receipt(t.id(),h,1,amount,0L,amount,"SUCCESS"),actor,counter,false);}
 TravelService.Receipt receipt(TravelService.Intent i,long charge,long after,String reason,List<TravelPolicy.Pass> passes,PricingService.Quote price){var p=passes.isEmpty()?TravelPolicy.Pass.empty():passes.getFirst();return new TravelService.Receipt(i.id(),i.cardHandle(),i.expectedCounter()+1,i.kind(),i.route(),i.station(),i.date(),i.allowWallet(),charge,i.balanceBefore(),after,reason.equals("OK")?"SUCCESS":"REJECTED",reason,p.scope(),p.start(),p.end(),passes,i.requestedStart(),price);}
 @Test void adminCanEditAndReadOnlyRolesCannot()throws Exception{
  var draft=new PricingService.Policy(prices.current().version(),List.of(250000,360000,500000),List.of(10000,18000),List.of(0,70,35,90),List.of(0,50,25,75));
  for(String role:List.of("USER","TERMINAL"))mvc.perform(put("/api/v1/admin/pricing").with(user("reader").roles(role)).with(csrf()).contentType("application/json").content(json.writeValueAsString(draft))).andExpect(status().isForbidden());
  mvc.perform(put("/api/v1/admin/pricing").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(json.writeValueAsString(draft))).andExpect(status().isOk()).andExpect(jsonPath("version").value(draft.version()+1)).andExpect(jsonPath("passDiscounts[1]").value(70));
  assertEquals(75000,PricingService.quote(prices.current(),"RENEW",1,1).payable());
  mvc.perform(put("/api/v1/admin/pricing").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(json.writeValueAsString(draft))).andExpect(status().isConflict());
  assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE action='PRICING_UPDATED'",Integer.class));
 }
 @Test void validationAndCsrfAreEnforced()throws Exception{
  var p=prices.current();mvc.perform(put("/api/v1/admin/pricing").with(user("admin").roles("ADMIN")).contentType("application/json").content(json.writeValueAsString(p))).andExpect(status().isForbidden());
  String invalid="{\"version\":"+p.version()+",\"passPrices\":[200000.5,300000,450000],\"tripPrices\":[8000,15000],\"passDiscounts\":[0,60,40,80],\"tripDiscounts\":[0,60,40,80]}";
  mvc.perform(put("/api/v1/admin/pricing").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(invalid)).andExpect(status().isBadRequest());assertEquals(p,prices.current());
 }
 @Test void stationsCanReadPolicyWithDeviceCredentials()throws Exception{
  for(String terminal:List.of(counter,bus))mvc.perform(get("/api/v1/terminal/pricing").header("X-Terminal-Id",terminal).header("X-Terminal-Key","e".repeat(64))).andExpect(status().isOk()).andExpect(jsonPath("passDiscounts[1]").value(60)).andExpect(jsonPath("tripDiscounts[3]").value(80));
  mvc.perform(get("/api/v1/terminal/pricing").header("X-Terminal-Id",bus).header("X-Terminal-Key","0".repeat(64))).andExpect(status().isForbidden());
 }
 @Test void pendingPurchaseKeepsOriginalPriceAfterAdminChangesAndReceiptReplaysOnce(){
  String h=card(1);fund(h,100000);var original=prices.current();var q=PricingService.quote(original,"RENEW",1,1);var r=new TravelService.Request(UUID.randomUUID(),h,1,100000L,"RENEW",1,0,day,true,false,true,null,q);var i=travel.reserve(r,actor,counter,false);assertEquals(80000,i.fee());
  var newer=prices.update(new PricingService.Policy(original.version(),List.of(300000,300000,450000),original.tripPrices(),List.of(0,50,40,80),original.tripDiscounts()),"admin");var passes=List.of(new TravelPolicy.Pass(1,day,day.plusDays(29)));
  var wrong=PricingService.quote(newer,"RENEW",1,1);assertThrows(IssuanceFailure.class,()->travel.confirm(i.id(),receipt(i,80000,20000,"OK",passes,wrong),actor,counter,false));assertEquals(100000,topups.snapshot(h).balance());
  var proof=receipt(i,80000,20000,"OK",passes,q);var confirmed=travel.confirm(i.id(),proof,actor,counter,false);assertEquals(q,confirmed.pricing());assertEquals(20000,topups.snapshot(h).balance());assertEquals(confirmed,travel.confirm(i.id(),proof,actor,counter,false));assertEquals(2,topups.snapshot(h).counter());
  var stale=new TravelService.Request(UUID.randomUUID(),h,2,20000L,"RENEW",1,0,day,true,false,true,null,q);assertEquals(409,assertThrows(IssuanceFailure.class,()->travel.reserve(stale,actor,counter,false)).status);
  var fresh=travel.reserve(new TravelService.Request(UUID.randomUUID(),h,2,20000L,"RENEW",1,0,day,true,false,true,null,wrong),actor,counter,false);travel.confirm(fresh.id(),receipt(fresh,150000,20000,"INSUFFICIENT",passes,wrong),actor,counter,false);assertEquals(passes,travel.snapshot(h).passes());assertEquals(20000,topups.snapshot(h).balance());
 }
 @Test void manipulatedQuoteOrCategoryNeverCreatesAnIntent(){
  String h=card(1);var wrong=PricingService.quote(prices.current(),"RENEW",1,2);var r=new TravelService.Request(UUID.randomUUID(),h,0,0L,"RENEW",1,0,day,false,true,true,null,wrong);assertEquals(409,assertThrows(IssuanceFailure.class,()->travel.reserve(r,actor,counter,false)).status);assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM travel_intents WHERE card_handle=?",Integer.class,h));
 }
 @Test void tripDiscountsUseTheCardProfileAndZeroPercentCanBeConfigured(){
  int[] fares={8000,3200,4800,1600};for(int priority=0;priority<4;priority++){String h=card(priority);fund(h,50000);var q=PricingService.quote(prices.current(),"TRIP",1,priority);var i=travel.reserve(new TravelService.Request(UUID.randomUUID(),h,1,50000L,"TRIP",1,1,day,true,false,true,null,q),actor,bus,false);travel.confirm(i.id(),receipt(i,fares[priority],50000-fares[priority],"OK",List.of(),q),actor,bus,false);assertEquals(50000-fares[priority],topups.snapshot(h).balance());}
 }
 @Test void oneHundredPercentDiscountIssuesAFreePassWithoutDebiting(){
  var p=prices.current();var free=prices.update(new PricingService.Policy(p.version(),p.passPrices(),p.tripPrices(),List.of(0,100,40,80),p.tripDiscounts()),"admin");String h=card(1);var q=PricingService.quote(free,"RENEW",1,1);var i=travel.reserve(new TravelService.Request(UUID.randomUUID(),h,0,0L,"RENEW",1,0,day,true,false,true,null,q),actor,counter,false);var passes=List.of(new TravelPolicy.Pass(1,day,day.plusDays(29)));travel.confirm(i.id(),receipt(i,0,0,"OK",passes,q),actor,counter,false);assertEquals(0,i.fee());assertEquals(0,topups.snapshot(h).balance());assertEquals(passes,travel.snapshot(h).passes());
 }
}
