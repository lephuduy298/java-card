package vn.transport.backend;

import java.time.*;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import vn.transport.backend.issuance.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Transactional
class W2IntegrationTest {
 @Autowired MockMvc mvc;
 @Autowired JdbcTemplate db;
 @Autowired IssuanceService issuance;
 @Autowired ObjectMapper json;
 @Autowired PasswordEncoder encoder;
 String handle,id,topId;
 static final String STAFF="w2_staff",TERMINAL="W2-QUAY";
 @BeforeEach void fixture(){
  assertEquals("transport_admin_test",db.queryForObject("SELECT DATABASE()",String.class));
  db.update("INSERT IGNORE INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'W2','QUAY_DICH_VU',?)",TERMINAL,TerminalBootstrap.hash("a".repeat(64)));
  var c=issuance.reserve(UUID.randomUUID(),"Nguyễn W2",LocalDate.of(2000,1,1),0,STAFF,TERMINAL);
  issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),0),STAFF,TERMINAL);
  handle=c.cardHandle();id=c.id();topId=UUID.randomUUID().toString();
  db.update("INSERT INTO top_up_intents(id,card_handle,expected_counter,amount,balance_before,status,digest,created_by,terminal_id,counter,balance_after,confirmed_at) VALUES(?,?,0,100000,0,'SUCCESS',?,?,?,1,100000,CURRENT_TIMESTAMP(6))",topId,handle,"a".repeat(64),STAFF,TERMINAL);
 }
 private String travel(String kind,String status,long charge,long fee){
  String tid=UUID.randomUUID().toString();
  db.update("INSERT INTO travel_intents(id,card_handle,expected_counter,balance_before,kind,route,station,request_date,allow_wallet,fee_confirmed,fee,status,digest,created_by,terminal_id,predicted_charge,predicted_balance,predicted_result,predicted_reason,predicted_pass_scope,charge,confirmed_at) VALUES(?,?,1,100000,?,1,1,'2026-12-02',1,1,?,?,?,?,?,0,100000,'SUCCESS','OK',0,?,?)",tid,handle,kind,fee,status,"b".repeat(64),STAFF,TERMINAL,charge,status.equals("SUCCESS")?java.sql.Timestamp.from(Instant.now()):null);
  return tid;
 }
 @Test void unicodeSearchInTransactionAndReconciliationFiltersDoesNotFailSql()throws Exception{
  mvc.perform(get("/api/v1/transactions").param("q","Nguyễn").with(user(STAFF).roles("OPERATOR"))).andExpect(status().isOk());
  mvc.perform(get("/api/v1/reconciliation").param("q","Nguyễn").with(user(STAFF).roles("OPERATOR"))).andExpect(status().isOk());
 }
 @Test void transactionsAndReportsKeepThreeRevenueSourcesSeparate()throws Exception{
  travel("TRIP","SUCCESS",8000,0);travel("RENEW","SUCCESS",0,200000);travel("RENEW","PENDING",0,450000);travel("RENEW","REJECTED",0,300000);
  mvc.perform(get("/api/v1/transactions").with(user(STAFF).roles("OPERATOR"))).andExpect(status().isOk()).andExpect(jsonPath("total").value(5)).andExpect(jsonPath("items[0].evidenceLevel").value("TERMINAL_REPORTED"));
  mvc.perform(get("/api/v1/reports/summary").with(user(STAFF).roles("OPERATOR"))).andExpect(status().isOk()).andExpect(jsonPath("topUpTotal").value(100000)).andExpect(jsonPath("tripFareTotal").value(8000)).andExpect(jsonPath("passFeeTotal").value(200000)).andExpect(jsonPath("tripCount").value(1)).andExpect(jsonPath("pendingCount").value(1)).andExpect(jsonPath("confirmedCards").value(1));
 }
 @Test void scopeFiltersAndAuditorMaskingAreAppliedAtApi()throws Exception{
  travel("TRIP","SUCCESS",8000,0);
  mvc.perform(get("/api/v1/transactions").with(user("unrelated").roles("OPERATOR"))).andExpect(jsonPath("total").value(0));
  mvc.perform(get("/api/v1/transactions").param("kind","TRIP").param("terminal",TERMINAL).param("q",id).with(user(STAFF).roles("OPERATOR"))).andExpect(jsonPath("total").value(0));
  mvc.perform(get("/api/v1/transactions").param("q",handle).with(user("audit").roles("AUDITOR"))).andExpect(jsonPath("total").value(2)).andExpect(jsonPath("items[0].cardHandle").value("***")).andExpect(jsonPath("items[0].cardCode").value("***"));
  mvc.perform(get("/api/v1/transactions").param("from","2026-02-31").with(user(STAFF).roles("OPERATOR"))).andExpect(status().isBadRequest());
 }
 @Test void csvEscapesFormulasAndWritesAudit()throws Exception{
  db.update("UPDATE top_up_intents SET created_by=' =HYPERLINK(1)' WHERE id=?",topId);
  var content=mvc.perform(get("/api/v1/transactions/export").param("q",handle).with(user("admin").roles("ADMIN"))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
  assertTrue(content.contains("\"' =HYPERLINK(1)\""));
  assertEquals(1L,db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE action='TRANSACTIONS_EXPORT' AND actor='admin'",Long.class));
 }
 @Test void reconciliationIsIdempotentAndNeverConfirmsCard()throws Exception{
  String tid=travel("TRIP","UNKNOWN",0,0);
  String body=json.writeValueAsString(Map.of("kind","TRIP","id",tid,"reason","Mất kết nối"));
  for(int i=0;i<2;i++)mvc.perform(post("/api/v1/reconciliation/requests").with(user(STAFF).roles("OPERATOR")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isOk()).andExpect(jsonPath("status").value("REQUESTED"));
  assertEquals(1L,db.queryForObject("SELECT COUNT(*) FROM reconciliation_requests WHERE operation_id=?",Long.class,tid));
  assertEquals("UNKNOWN",db.queryForObject("SELECT status FROM travel_intents WHERE id=?",String.class,tid));
  mvc.perform(get("/api/v1/reconciliation").with(user(STAFF).roles("OPERATOR"))).andExpect(jsonPath("items[0].requestStatus").value("REQUESTED"));
  mvc.perform(post("/api/v1/reconciliation/requests").with(user("audit").roles("AUDITOR")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isForbidden());
 }
 @Test void managementUsesVersionAndRejectsOtherOwner()throws Exception{
  mvc.perform(get("/api/v1/cards/"+id+"/management").with(user(STAFF).roles("OPERATOR"))).andExpect(jsonPath("status").value("ACTIVE")).andExpect(jsonPath("version").value(0));
  String body="{\"status\":\"LOST\",\"expectedVersion\":0,\"reason\":\"Báo mất\"}";
  mvc.perform(patch("/api/v1/cards/"+id+"/management").with(user("other").roles("OPERATOR")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isForbidden());
  mvc.perform(patch("/api/v1/cards/"+id+"/management").with(user(STAFF).roles("OPERATOR")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isOk()).andExpect(jsonPath("version").value(1));
  mvc.perform(patch("/api/v1/cards/"+id+"/management").with(user(STAFF).roles("OPERATOR")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isConflict());
 }
 @Test void terminalKeyIsReturnedOnlyOnceAndNeverAudited()throws Exception{
  var response=mvc.perform(post("/api/v1/admin/terminals").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"terminalId\":\"W2-NEW\",\"name\":\"Trạm mới\",\"role\":\"TRAM_XE_BUYT\"}")).andExpect(status().isOk()).andExpect(jsonPath("key_hash").doesNotExist()).andReturn().getResponse().getContentAsString();
  String key=json.readTree(response).get("key").asText();assertEquals(64,key.length());assertEquals(TerminalBootstrap.hash(key),db.queryForObject("SELECT key_hash FROM terminals WHERE terminal_id='W2-NEW'",String.class));
  String list=mvc.perform(get("/api/v1/admin/terminals").with(user("admin").roles("ADMIN"))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();assertFalse(list.contains(key));assertFalse(list.contains("key_hash"));
  String patch=mvc.perform(patch("/api/v1/admin/terminals/W2-NEW").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"enabled\":false}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();assertFalse(patch.contains(key));
 }
 @Test void usersUseBcryptAndProtectSelfAndLastAdmin()throws Exception{
  String body="{\"username\":\"w2_admin\",\"displayName\":\"Quản trị\",\"password\":\"Testing-password-2026\",\"roles\":[\"ADMIN\"]}";
  var response=mvc.perform(post("/api/v1/admin/users").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isOk()).andExpect(jsonPath("password").doesNotExist()).andExpect(jsonPath("passwordHash").doesNotExist()).andReturn().getResponse().getContentAsString();
  long uid=json.readTree(response).get("id").asLong();assertTrue(encoder.matches("Testing-password-2026",db.queryForObject("SELECT password_hash FROM users WHERE id=?",String.class,uid)));
  mvc.perform(patch("/api/v1/admin/users/"+uid).with(user("w2_admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"enabled\":false}")).andExpect(status().isConflict());
  db.update("UPDATE users SET enabled=0 WHERE id<>?",uid);
  mvc.perform(patch("/api/v1/admin/users/"+uid).with(user("external_admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"roles\":[\"OPERATOR\"]}")).andExpect(status().isConflict());
 }
 @Test void adminMutationsRequireAdminAndRejectUnsafeInputs()throws Exception{
  mvc.perform(post("/api/v1/admin/terminals").with(user(STAFF).roles("OPERATOR")).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/admin/terminals").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isBadRequest());
 }
}
