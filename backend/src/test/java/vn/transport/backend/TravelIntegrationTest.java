package vn.transport.backend;
import java.time.*;import java.util.*;
import org.junit.jupiter.api.*;import org.springframework.beans.factory.annotation.Autowired;import org.springframework.boot.test.context.SpringBootTest;import org.springframework.test.context.ActiveProfiles;import org.springframework.transaction.annotation.Transactional;import org.springframework.jdbc.core.JdbcTemplate;
import vn.transport.backend.issuance.*;import vn.transport.backend.travel.*;import vn.transport.backend.wallet.*;import vn.transport.backend.maintenance.*;
import static org.junit.jupiter.api.Assertions.*;
@org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
@SpringBootTest @ActiveProfiles("test") @Transactional
class TravelIntegrationTest {
 @Autowired org.springframework.test.web.servlet.MockMvc mvc;@Autowired com.fasterxml.jackson.databind.ObjectMapper json;@Autowired JdbcTemplate db;@Autowired IssuanceService issuance;@Autowired TravelService travel;@Autowired TopUpService wallet;@Autowired MaintenanceService maintenance;
 String h;String actor="travel_staff",quay="TRAVEL-QUAY",bus="TRAVEL-BUS";LocalDate day=LocalDate.of(2026,12,2);
 @BeforeEach void setup(){assertEquals("transport_admin_test",db.queryForObject("SELECT DATABASE()",String.class));for(String t:List.of(quay,bus))db.update("INSERT IGNORE INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Travel',?,?)",t,t.equals(quay)?"QUAY_DICH_VU":"TRAM_XE_BUYT",TerminalBootstrap.hash("f".repeat(64)));var c=issuance.reserve(UUID.randomUUID(),"Nguyễn Ánh",LocalDate.of(2000,1,1),0,actor,quay);h=c.cardHandle();issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,h,c.cardCode(),c.fullName(),c.birthDate(),0),actor,quay);}
 TravelService.Request req(String kind,int counter,long balance){return new TravelService.Request(UUID.randomUUID(),h,counter,balance,kind,1,kind.equals("RENEW")?0:1,day,false,kind.equals("RENEW"));}
 TravelService.Receipt receipt(TravelService.Intent o,String reason){return new TravelService.Receipt(o.id(),h,o.expectedCounter()+1,o.kind(),o.route(),o.station(),day,o.allowWallet(),0L,o.balanceBefore(),o.balanceBefore(),reason.equals("OK")?"SUCCESS":"REJECTED",reason,reason.equals("OK")?1:0,reason.equals("OK")?day:null,reason.equals("OK")?day.plusDays(29):null);}
 @Test void sharedCounterPassAndNoForgedDecline(){var o=travel.reserve(req("RENEW",0,0),actor,quay,false);assertNull(o.counter());assertThrows(IssuanceFailure.class,()->travel.confirm(o.id(),receipt(o,"NO_PASS"),actor,quay,false));travel.confirm(o.id(),receipt(o,"OK"),actor,quay,false);var top=wallet.reserve(new TopUpService.Request(UUID.randomUUID(),h,1,0L,100L),actor,quay,false);wallet.confirm(top.id(),new TopUpService.Receipt(top.id(),h,2,100L,0L,100L,"SUCCESS"),actor,quay,false);assertEquals(1,travel.snapshot(h).passScope());travel.confirm(o.id(),receipt(o,"OK"),actor,quay,false);assertEquals(2,wallet.snapshot(h).counter());}
 @Test void travelPendingBlocksTopUpAndMaintenance(){travel.reserve(req("TRIP",0,0),actor,bus,false);assertThrows(IssuanceFailure.class,()->wallet.reserve(new TopUpService.Request(UUID.randomUUID(),h,0,0L,1L),actor,quay,false));assertThrows(IssuanceFailure.class,()->maintenance.reserve(new MaintenanceService.Request(UUID.randomUUID(),h,"PIN",1,null,null,null,0,null),actor,quay,false,false));}
 @Test void managementBlocksNewButAllowsConfirm(){db.update("INSERT INTO card_management(card_handle,status) VALUES(?,'LOST')",h);assertThrows(IssuanceFailure.class,()->wallet.reserve(new TopUpService.Request(UUID.randomUUID(),h,0,0L,1L),actor,quay,false));assertThrows(IssuanceFailure.class,()->travel.reserve(req("RENEW",0,0),actor,quay,false));}
 @Test void unicodeSearch(){assertEquals(1L,issuance.list(0,20,"uyễn","",actor,false,false).get("total"));}

 @Test void httpTravelContractAndStationCannotUseQuayPaths() throws Exception {
  var req=req("TRIP",0,0);
  var response=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/terminal/travel-intents").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(actor).roles("ADMIN")).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()).header("X-Terminal-Id",bus).header("X-Terminal-Key","f".repeat(64)).contentType("application/json").content(json.writeValueAsString(req))).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andReturn().getResponse().getContentAsString();
  var node=json.readTree(response);assertEquals("PENDING",node.path("status").asText());assertTrue(node.path("counter").isNull());assertTrue(node.path("result").isNull());assertEquals(0,node.path("fee").asLong());
  mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/terminal/context").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(actor).roles("ADMIN")).header("X-Terminal-Id",bus).header("X-Terminal-Key","f".repeat(64))).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("role").value("TRAM_XE_BUYT"));
  mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/terminal/top-ups/"+req.id()).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(actor).roles("ADMIN")).header("X-Terminal-Id",bus).header("X-Terminal-Key","f".repeat(64))).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
 }
 @Test void roleReplayImmutableAndUnknownRemainBlocked(){
  assertEquals(403,assertThrows(IssuanceFailure.class,()->travel.reserve(req("TRIP",0,0),actor,quay,false)).status);
  var r=req("TRIP",0,0);var o=travel.reserve(r,actor,bus,false);assertEquals(o,travel.reserve(r,actor,bus,false));
  var changed=new TravelService.Request(r.id(),h,0,0L,"TRIP",1,2,day,false,false);assertEquals(409,assertThrows(IssuanceFailure.class,()->travel.reserve(changed,actor,bus,false)).status);
  travel.uncertain(o.id(),actor,bus,false);assertEquals("UNKNOWN",travel.owned(o.id(),actor,bus,false).status());
  assertThrows(IssuanceFailure.class,()->travel.reserve(req("TRIP",0,0),actor,bus,false));
  var confirmed=travel.confirm(o.id(),receipt(o,"NO_PASS"),actor,bus,false);assertEquals("REJECTED",confirmed.status());assertEquals(1,wallet.snapshot(h).counter());assertEquals(0,wallet.snapshot(h).balance());
 }
 @Test void topUpAndMaintenancePendingBlockTravelAndInactiveReplayStillConfirms(){
  var r=req("RENEW",0,0);var o=travel.reserve(r,actor,quay,false);db.update("INSERT INTO card_management(card_handle,status) VALUES(?,'SUSPENDED')",h);
  assertEquals(o,travel.reserve(r,actor,quay,false));travel.confirm(o.id(),receipt(o,"OK"),actor,quay,false);
  assertThrows(IssuanceFailure.class,()->maintenance.reserve(new MaintenanceService.Request(UUID.randomUUID(),h,"PIN",1,null,null,null,0,null),actor,quay,false,false));
  db.update("UPDATE card_management SET status='ACTIVE' WHERE card_handle=?",h);
  var top=wallet.reserve(new TopUpService.Request(UUID.randomUUID(),h,1,0L,1L),actor,quay,false);
  assertThrows(IssuanceFailure.class,()->travel.reserve(req("TRIP",1,0),actor,bus,false));
  wallet.confirm(top.id(),new TopUpService.Receipt(top.id(),h,2,1L,0L,1L,"SUCCESS"),actor,quay,false);
  maintenance.reserve(new MaintenanceService.Request(UUID.randomUUID(),h,"PIN",1,null,null,null,0,null),actor,quay,false,false);
  assertThrows(IssuanceFailure.class,()->travel.reserve(req("TRIP",2,1),actor,bus,false));
 }
 void fund(long amount){var top=wallet.reserve(new TopUpService.Request(UUID.randomUUID(),h,0,0L,amount),actor,quay,false);wallet.confirm(top.id(),new TopUpService.Receipt(top.id(),h,1,amount,0L,amount,"SUCCESS"),actor,quay,false);}
 TravelService.Request monthly(UUID id,int counter,long balance,boolean payWallet){return new TravelService.Request(id,h,counter,balance,"RENEW",1,0,day,payWallet,!payWallet);}
 TravelService.Receipt monthlyReceipt(TravelService.Intent o,long charge,long after,String reason,LocalDate end){return new TravelService.Receipt(o.id(),h,o.expectedCounter()+1,"RENEW",1,0,day,o.allowWallet(),charge,o.balanceBefore(),after,reason.equals("OK")?"SUCCESS":"REJECTED",reason,1,day,end);}
 @Test void walletMonthlyDebitsOnceWhileCashDoesNotDebit(){
  fund(500000);var request=monthly(UUID.randomUUID(),1,500000,true);var o=travel.reserve(request,actor,quay,false);
  assertEquals(200000,o.fee());assertEquals(500000,wallet.snapshot(h).balance());assertEquals(o,travel.reserve(request,actor,quay,false));
  var changed=monthly(request.id(),1,500000,false);assertEquals(409,assertThrows(IssuanceFailure.class,()->travel.reserve(changed,actor,quay,false)).status);
  assertEquals(409,assertThrows(IssuanceFailure.class,()->travel.confirm(o.id(),monthlyReceipt(o,0,500000,"OK",day.plusDays(29)),actor,quay,false)).status);
  var receipt=monthlyReceipt(o,200000,300000,"OK",day.plusDays(29));var paid=travel.confirm(o.id(),receipt,actor,quay,false);
  assertEquals("SUCCESS",paid.status());assertEquals(300000,wallet.snapshot(h).balance());assertEquals(day.plusDays(29),travel.snapshot(h).passEnd());
  assertEquals(paid,travel.confirm(o.id(),receipt,actor,quay,false));assertEquals(2,wallet.snapshot(h).counter());assertEquals(300000,wallet.snapshot(h).balance());
  var cash=travel.reserve(monthly(UUID.randomUUID(),2,300000,false),actor,quay,false);travel.confirm(cash.id(),monthlyReceipt(cash,0,300000,"OK",day.plusDays(59)),actor,quay,false);
  assertEquals(300000,wallet.snapshot(h).balance());assertEquals(day.plusDays(59),travel.snapshot(h).passEnd());
 }
 @Test void insufficientWalletMonthlyPreservesBalanceAndPass(){
  fund(199999);var cash=travel.reserve(monthly(UUID.randomUUID(),1,199999,false),actor,quay,false);travel.confirm(cash.id(),monthlyReceipt(cash,0,199999,"OK",day.plusDays(29)),actor,quay,false);
  var o=travel.reserve(monthly(UUID.randomUUID(),2,199999,true),actor,quay,false);
  assertEquals(409,assertThrows(IssuanceFailure.class,()->travel.confirm(o.id(),monthlyReceipt(o,200000,199999,"INSUFFICIENT",day.plusDays(59)),actor,quay,false)).status);
  var rejected=travel.confirm(o.id(),monthlyReceipt(o,200000,199999,"INSUFFICIENT",day.plusDays(29)),actor,quay,false);
  assertEquals("REJECTED",rejected.status());assertEquals("INSUFFICIENT",rejected.reason());assertEquals(199999,wallet.snapshot(h).balance());assertEquals(day.plusDays(29),travel.snapshot(h).passEnd());assertEquals(3,wallet.snapshot(h).counter());
 }
 @Test void monthlyRequiresExactlyOnePaymentMethod(){
  for(boolean both:List.of(false,true)){
   var r=new TravelService.Request(UUID.randomUUID(),h,0,0L,"RENEW",1,0,day,both,both);
   assertEquals(400,assertThrows(IssuanceFailure.class,()->travel.reserve(r,actor,quay,false)).status);
  }
  assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM travel_intents WHERE card_handle=?",Integer.class,h));
 }
 TravelPolicy.Pass period(int scope,String start,String end){return new TravelPolicy.Pass(scope,LocalDate.parse(start),LocalDate.parse(end));}
 TravelService.Intent book(int counter,long balance,int scope,String date){return travel.reserve(new TravelService.Request(UUID.randomUUID(),h,counter,balance,"RENEW",scope,0,LocalDate.parse(date),true,false,true),actor,quay,false);}
 TravelService.Receipt scheduledReceipt(TravelService.Intent o,long charge,long after,String reason,List<TravelPolicy.Pass> passes){var first=passes.isEmpty()?TravelPolicy.Pass.empty():passes.getFirst();return new TravelService.Receipt(o.id(),h,o.expectedCounter()+1,o.kind(),o.route(),o.station(),o.date(),o.allowWallet(),charge,o.balanceBefore(),after,reason.equals("OK")?"SUCCESS":"REJECTED",reason,first.scope(),first.start(),first.end(),passes);}
 @Test void scheduledSinglesAndCombinedSynchronizeAtomicallyAndReplayCannotChangeMode(){
  fund(2000000);var bus=period(1,"2026-06-01","2026-06-30");var metro=period(2,"2026-06-11","2026-07-10");var combined=period(3,"2026-07-11","2026-08-09");
  var a=book(1,2000000,1,"2026-06-01");var ar=scheduledReceipt(a,200000,1800000,"OK",List.of(bus));travel.confirm(a.id(),ar,actor,quay,false);
  var b=book(2,1800000,2,"2026-06-11");travel.confirm(b.id(),scheduledReceipt(b,300000,1500000,"OK",List.of(bus,metro)),actor,quay,false);
  var c=book(3,1500000,3,"2026-06-15");assertTrue(c.scheduled());assertNull(c.passes());
  var overlap=period(3,"2026-06-15","2026-07-14");assertThrows(IssuanceFailure.class,()->travel.confirm(c.id(),scheduledReceipt(c,450000,1050000,"OK",List.of(bus,metro,overlap)),actor,quay,false));
  assertEquals(1500000,wallet.snapshot(h).balance());assertEquals(List.of(bus,metro),travel.snapshot(h).passes());
  var confirmed=travel.confirm(c.id(),scheduledReceipt(c,450000,1050000,"OK",List.of(bus,metro,combined)),actor,quay,false);
  assertEquals(List.of(bus,metro,combined),confirmed.passes());assertEquals(1050000,wallet.snapshot(h).balance());
  assertEquals(confirmed,travel.confirm(c.id(),scheduledReceipt(c,450000,1050000,"OK",List.of(bus,metro,combined)),actor,quay,false));assertEquals(4,wallet.snapshot(h).counter());
  var altered=new TravelService.Request(c.id(),h,3,1500000L,"RENEW",3,0,c.date(),true,false,false);assertEquals(409,assertThrows(IssuanceFailure.class,()->travel.reserve(altered,actor,quay,false)).status);
  var d=book(4,1050000,1,"2026-06-15");var busNext=period(1,"2026-08-10","2026-09-08");travel.confirm(d.id(),scheduledReceipt(d,200000,850000,"OK",List.of(bus,metro,combined,busNext)),actor,quay,false);
  assertEquals(List.of(bus,metro,combined,busNext),travel.snapshot(h).passes());
  assertThrows(IssuanceFailure.class,()->travel.reserve(new TravelService.Request(UUID.randomUUID(),h,5,850000L,"RENEW",1,0,day,false,true),actor,quay,false));
 }
 @Test void scheduledInsufficientRetainsAllPaidPeriodsAndRejectedConfirmationIsIdempotent(){
  fund(500000);var bus=period(1,"2026-06-01","2026-06-30");var metro=period(2,"2026-06-11","2026-07-10");
  var a=book(1,500000,1,"2026-06-01");travel.confirm(a.id(),scheduledReceipt(a,200000,300000,"OK",List.of(bus)),actor,quay,false);
  var b=book(2,300000,2,"2026-06-11");travel.confirm(b.id(),scheduledReceipt(b,300000,0,"OK",List.of(bus,metro)),actor,quay,false);
  var c=book(3,0,3,"2026-06-15");var receipt=scheduledReceipt(c,450000,0,"INSUFFICIENT",List.of(bus,metro));var result=travel.confirm(c.id(),receipt,actor,quay,false);
  assertEquals("REJECTED",result.status());assertEquals(List.of(bus,metro),travel.snapshot(h).passes());assertEquals(0,wallet.snapshot(h).balance());assertEquals(result,travel.confirm(c.id(),receipt,actor,quay,false));assertEquals(4,wallet.snapshot(h).counter());
 }
 @Test void firstScheduledPurchasePreservesLegacyPassAndStationCannotUseFuturePassEarly(){
  var old=travel.reserve(req("RENEW",0,0),actor,quay,false);travel.confirm(old.id(),receipt(old,"OK"),actor,quay,false);
  var legacy=period(1,"2026-12-02","2026-12-31");var next=travel.reserve(new TravelService.Request(UUID.randomUUID(),h,1,0L,"RENEW",3,0,day,false,true,true),actor,quay,false);
  var combined=period(3,"2027-01-01","2027-01-30");travel.confirm(next.id(),scheduledReceipt(next,0,0,"OK",List.of(legacy,combined)),actor,quay,false);
  var trip=travel.reserve(new TravelService.Request(UUID.randomUUID(),h,2,0L,"TRIP",1,1,day,false,false,true),actor,bus,false);travel.confirm(trip.id(),scheduledReceipt(trip,0,0,"OK",List.of(legacy,combined)),actor,bus,false);
  assertEquals(List.of(legacy,combined),travel.snapshot(h).passes());assertEquals(3,wallet.snapshot(h).counter());
 }
 @Test void scheduledHttpRequestReceiptAndSnapshotUseTheSameCalendarContract()throws Exception{
  fund(200000);var request=new TravelService.Request(UUID.randomUUID(),h,1,200000L,"RENEW",1,0,day,true,false,true);
  var reserve=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/terminal/travel-intents").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(actor).roles("ADMIN")).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()).header("X-Terminal-Id",quay).header("X-Terminal-Key","f".repeat(64)).contentType("application/json").content(json.writeValueAsString(request))).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("scheduled").value(true)).andReturn().getResponse().getContentAsString();
  var intent=json.readValue(reserve,TravelService.Intent.class);var passes=List.of(new TravelPolicy.Pass(1,day,day.plusDays(29)));var receipt=scheduledReceipt(intent,200000,0,"OK",passes);
  mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/terminal/travel-intents/"+request.id()+"/confirm").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(actor).roles("ADMIN")).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()).header("X-Terminal-Id",quay).header("X-Terminal-Key","f".repeat(64)).contentType("application/json").content(json.writeValueAsString(receipt))).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("passes[0].scope").value(1)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("passes[0].start").value("2026-12-02"));
  mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/cards/by-handle/"+h+"/travel").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(actor).roles("ADMIN"))).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("snapshot.passes[0].end").value("2026-12-31"));
 }
 @Test void explicitStartIsImmutableAndMustMatchCardReceipt(){
  fund(1000000);LocalDate start=day.plusDays(60);var request=new TravelService.Request(UUID.randomUUID(),h,1,1000000L,"RENEW",2,0,day,true,false,true,start);
  var intent=travel.reserve(request,actor,quay,false);assertEquals(start,intent.requestedStart());assertEquals(300000,intent.fee());
  var passes=List.of(new TravelPolicy.Pass(2,start,start.plusDays(29)));var omitted=scheduledReceipt(intent,300000,700000,"OK",passes);assertEquals(409,assertThrows(IssuanceFailure.class,()->travel.confirm(intent.id(),omitted,actor,quay,false)).status);assertEquals(1000000,wallet.snapshot(h).balance());
  var changed=new TravelService.Request(request.id(),h,1,1000000L,"RENEW",2,0,day,true,false,true,start.plusDays(1));assertEquals(409,assertThrows(IssuanceFailure.class,()->travel.reserve(changed,actor,quay,false)).status);
  var receipt=new TravelService.Receipt(intent.id(),h,2,"RENEW",2,0,day,true,300000L,1000000L,700000L,"SUCCESS","OK",2,start,start.plusDays(29),passes,start);var confirmed=travel.confirm(intent.id(),receipt,actor,quay,false);
  assertEquals(start,confirmed.requestedStart());assertEquals(passes,confirmed.passes());assertEquals(700000,wallet.snapshot(h).balance());assertEquals(confirmed,travel.confirm(intent.id(),receipt,actor,quay,false));assertEquals(2,wallet.snapshot(h).counter());
 }
 @Test void selfServiceDatesAreAutomaticAndLegacyPendingDatesRemainImmutable(){
  fund(1000000);UUID firstId=UUID.randomUUID();
  var wrong=new TravelService.Request(firstId,h,1,1000000L,"RENEW",1,0,day,true,false,true,day.plusDays(1));
  assertEquals(400,assertThrows(IssuanceFailure.class,()->travel.reserveSelfService(wrong,actor,quay,false)).status);
  var first=new TravelService.Request(firstId,h,1,1000000L,"RENEW",1,0,day,true,false,true,day);var a=travel.reserveSelfService(first,actor,quay,false);
  travel.confirm(a.id(),new TravelService.Receipt(a.id(),h,2,"RENEW",1,0,day,true,200000L,1000000L,800000L,"SUCCESS","OK",1,day,day.plusDays(29),List.of(new TravelPolicy.Pass(1,day,day.plusDays(29))),day),actor,quay,false);
  var wrongNext=new TravelService.Request(UUID.randomUUID(),h,2,800000L,"RENEW",1,0,day,true,false,true,day.plusDays(31));
  assertEquals(400,assertThrows(IssuanceFailure.class,()->travel.reserveSelfService(wrongNext,actor,quay,false)).status);
  var next=new TravelService.Request(UUID.randomUUID(),h,2,800000L,"RENEW",1,0,day,true,false,true,day.plusDays(30));var b=travel.reserveSelfService(next,actor,quay,false);
  travel.confirm(b.id(),new TravelService.Receipt(b.id(),h,3,"RENEW",1,0,day,true,200000L,800000L,600000L,"SUCCESS","OK",1,day,day.plusDays(59),List.of(new TravelPolicy.Pass(1,day,day.plusDays(59))),day.plusDays(30)),actor,quay,false);
  var legacy=new TravelService.Request(UUID.randomUUID(),h,3,600000L,"RENEW",2,0,day,true,false,true,day.plusDays(90));var old=travel.reserve(legacy,actor,quay,false);
  assertEquals(old,travel.reserveSelfService(legacy,actor,quay,false));assertEquals(day.plusDays(90),travel.owned(old.id(),actor,quay,false).requestedStart());
 }
}
