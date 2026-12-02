package vn.transport.backend;

import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import vn.transport.backend.issuance.*;
import vn.transport.backend.maintenance.*;
import vn.transport.backend.wallet.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Transactional
class TopUpIntegrationTest {
 @Autowired JdbcTemplate db; @Autowired IssuanceService issuance; @Autowired TopUpService service; @Autowired MaintenanceService maintenance; @Autowired MockMvc mvc;
 String handle; final String actor="wallet_staff",terminal="WALLET-TEST";
 @BeforeEach void setup() {
  assertEquals("transport_admin_test",db.queryForObject("SELECT DATABASE()",String.class));
  db.update("INSERT IGNORE INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Test','QUAY_DICH_VU',?)",terminal,TerminalBootstrap.hash("e".repeat(64)));
  var c=issuance.reserve(UUID.randomUUID(),"Wallet",LocalDate.of(2000,1,1),0,actor,terminal);handle=c.cardHandle();
  issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,handle,c.cardCode(),c.fullName(),c.birthDate(),c.priorityCode()),actor,terminal);
 }
 TopUpService.Request request(UUID id,int counter,long before,long amount) {return new TopUpService.Request(id,handle,counter,before,amount);}
 TopUpService.Receipt receipt(TopUpService.Intent o,String result,long after) {return new TopUpService.Receipt(o.id(),handle,o.expectedCounter()+1,o.amount(),o.balanceBefore(),after,result);}
 MaintenanceService.Request maintenanceRequest() {return new MaintenanceService.Request(UUID.randomUUID(),handle,"PIN",1,null,null,null,0,null);}
 @Test void immutableIntentAndPendingScopeAndInitialSnapshot() {
  assertNull(service.snapshot(handle));
  assertEquals(409,assertThrows(IssuanceFailure.class,()->service.reserve(request(UUID.randomUUID(),1,0,1),actor,terminal,false)).status);
  assertEquals(409,assertThrows(IssuanceFailure.class,()->service.reserve(request(UUID.randomUUID(),0,1,1),actor,terminal,false)).status);
  var r=request(UUID.randomUUID(),0,0,100);var o=service.reserve(r,actor,terminal,false);
  assertEquals(o,service.reserve(r,actor,terminal,false));assertEquals(64,o.digest().length());
  assertEquals(409,assertThrows(IssuanceFailure.class,()->service.reserve(request(o.id(),0,0,101),actor,terminal,false)).status);
  assertEquals(403,assertThrows(IssuanceFailure.class,()->service.owned(o.id(),"other",terminal,false)).status);
  assertEquals(403,assertThrows(IssuanceFailure.class,()->service.owned(o.id(),actor,"OTHER",false)).status);
  assertEquals(409,assertThrows(IssuanceFailure.class,()->service.reserve(request(UUID.randomUUID(),0,0,1),actor,terminal,false)).status);
  service.uncertain(o.id(),actor,terminal,false);
  assertEquals("UNKNOWN",service.owned(o.id(),actor,terminal,false).status());
  assertEquals(409,assertThrows(IssuanceFailure.class,()->maintenance.reserve(maintenanceRequest(),actor,terminal,false,false)).status);
  assertEquals(409,assertThrows(IssuanceFailure.class,()->service.reserve(request(UUID.randomUUID(),0,0,1),actor,terminal,false)).status);
 }
 @Test void confirmAckReplayAndOldReceiptNeverRegressSnapshot() {
  var first=service.reserve(request(UUID.randomUUID(),0,0,200),actor,terminal,false);var r=receipt(first,"SUCCESS",200);
  assertEquals("SUCCESS",service.confirm(first.id(),r,actor,terminal,false).status());
  service.confirm(first.id(),r,actor,terminal,false);
  var second=service.reserve(request(UUID.randomUUID(),1,200,100),actor,terminal,false);
  service.confirm(second.id(),receipt(second,"SUCCESS",300),actor,terminal,false);
  service.confirm(first.id(),r,actor,terminal,false);service.uncertain(first.id(),actor,terminal,false);
  assertEquals(2,service.snapshot(handle).counter());assertEquals(300,service.snapshot(handle).balance());
  assertEquals(2,service.list(handle).size());
  assertEquals(409,assertThrows(IssuanceFailure.class,()->service.confirm(first.id(),receipt(first,"SUCCESS",201),actor,terminal,false)).status);
  assertEquals(409,assertThrows(IssuanceFailure.class,()->service.reserve(request(UUID.randomUUID(),1,200,1),actor,terminal,false)).status);
 }
 @Test void rejectedOverCapReceiptAdvancesCounterWithoutChangingBalance() {
  var one=service.reserve(request(UUID.randomUUID(),0,0,5_000_000),actor,terminal,false);service.confirm(one.id(),receipt(one,"SUCCESS",5_000_000),actor,terminal,false);
  var two=service.reserve(request(UUID.randomUUID(),1,5_000_000,5_000_000),actor,terminal,false);service.confirm(two.id(),receipt(two,"SUCCESS",10_000_000),actor,terminal,false);
  var three=service.reserve(request(UUID.randomUUID(),2,10_000_000,1),actor,terminal,false);service.uncertain(three.id(),actor,terminal,false);
  assertEquals(409,assertThrows(IssuanceFailure.class,()->service.confirm(three.id(),receipt(three,"SUCCESS",10_000_001),actor,terminal,false)).status);
  service.confirm(three.id(),receipt(three,"REJECTED",10_000_000),actor,terminal,false);
  assertEquals(3,service.snapshot(handle).counter());assertEquals(10_000_000,service.snapshot(handle).balance());
  assertEquals("REJECTED",service.owned(three.id(),actor,terminal,false).status());
 }
 @Test void pendingMaintenanceBlocksFinance() {
  maintenance.reserve(maintenanceRequest(),actor,terminal,false,false);
  assertEquals(409,assertThrows(IssuanceFailure.class,()->service.reserve(request(UUID.randomUUID(),0,0,1),actor,terminal,false)).status);
 }
 @Test void roleTerminalAndMaskedReadContract() throws Exception {
  String path="/api/v1/cards/by-handle/"+handle+"/wallet";
  mvc.perform(get(path).with(user("audit").roles("AUDITOR"))).andExpect(status().isOk()).andExpect(jsonPath("masked").value(true)).andExpect(jsonPath("snapshot").doesNotExist()).andExpect(jsonPath("transactions").doesNotExist());
  mvc.perform(get(path).with(user("other").roles("OPERATOR"))).andExpect(status().isForbidden());
  mvc.perform(get(path).with(user("admin").roles("ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("transactions").isArray());
  String body="{\"id\":\""+UUID.randomUUID()+"\",\"cardHandle\":\""+handle+"\",\"expectedCounter\":0,\"balanceBefore\":0,\"amount\":1}";
  mvc.perform(post("/api/v1/terminal/top-ups").with(user(actor).roles("OPERATOR")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/terminal/top-ups").with(user("audit").roles("AUDITOR")).with(csrf()).header("X-Terminal-Id",terminal).header("X-Terminal-Key","e".repeat(64)).contentType("application/json").content(body)).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/terminal/top-ups").with(user(actor).roles("OPERATOR")).with(csrf()).header("X-Terminal-Id",terminal).header("X-Terminal-Key","e".repeat(64)).contentType("application/json").content(body.replace("\"amount\":1", "\"amount\":1.5"))).andExpect(status().isBadRequest());
  mvc.perform(post("/api/v1/terminal/top-ups").with(user(actor).roles("OPERATOR")).with(csrf()).header("X-Terminal-Id",terminal).header("X-Terminal-Key","e".repeat(64)).contentType("application/json").content(body)).andExpect(status().isOk()).andExpect(jsonPath("status").value("PENDING"));
 }
}

