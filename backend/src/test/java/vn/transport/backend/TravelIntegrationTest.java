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
  var response=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/terminal/travel-intents").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(actor).roles("OPERATOR")).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()).header("X-Terminal-Id",bus).header("X-Terminal-Key","f".repeat(64)).contentType("application/json").content(json.writeValueAsString(req))).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andReturn().getResponse().getContentAsString();
  var node=json.readTree(response);assertEquals("PENDING",node.path("status").asText());assertTrue(node.path("counter").isNull());assertTrue(node.path("result").isNull());assertEquals(0,node.path("fee").asLong());
  mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/terminal/context").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(actor).roles("OPERATOR")).header("X-Terminal-Id",bus).header("X-Terminal-Key","f".repeat(64))).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("role").value("TRAM_XE_BUYT"));
  mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/terminal/top-ups/"+req.id()).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(actor).roles("OPERATOR")).header("X-Terminal-Id",bus).header("X-Terminal-Key","f".repeat(64))).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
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
}
