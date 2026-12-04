package vn.transport.backend;
import java.util.*;
import java.time.LocalDate;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import vn.transport.backend.bridge.*;
import vn.transport.backend.issuance.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Transactional
class BridgeGrantIntegrationTest {
 @Test void browserCanMintBoundTopUpGrantWithoutSendingPin()throws Exception{
  var c=issuance.reserve(UUID.randomUUID(),"Topup",LocalDate.of(2000,1,1),0,actor,terminal);
  issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),c.priorityCode()),actor,terminal);
  String request="{\"requestId\":\""+UUID.randomUUID()+"\",\"terminalId\":\""+terminal+"\",\"cardHandle\":\""+c.cardHandle()+"\",\"amount\":100000}";
  mvc.perform(post("/api/v1/bridge/top-up-grants").session(session).with(csrf()).contentType("application/json").content(request)).andExpect(status().isOk()).andExpect(jsonPath("token").isString());
 }
 @Test void topUpGrantBindsPayloadAndCannotUseIssuanceOrAnotherTransaction()throws Exception{
  var c=issuance.reserve(UUID.randomUUID(),"Topup bound",LocalDate.of(2000,1,1),0,actor,terminal);
  issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),c.priorityCode()),actor,terminal);
  UUID request=UUID.randomUUID();String g=grants.mintTopUp(request,terminal,c.cardHandle(),100000L,actor,session).token();
  mvc.perform(get("/api/v1/terminal/bridge/top-up-authorizations/"+request).header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isOk()).andExpect(jsonPath("amount").value(100000));
  for(String path:List.of("/api/v1/terminal/issuances/"+id+"/request","/api/v1/terminal/top-ups/"+UUID.randomUUID()))mvc.perform(get(path).header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isForbidden());
  String payload="{\"id\":\""+request+"\",\"cardHandle\":\""+c.cardHandle()+"\",\"expectedCounter\":0,\"balanceBefore\":0,\"amount\":100001}";
  mvc.perform(post("/api/v1/terminal/top-ups").header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key).contentType("application/json").content(payload)).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/terminal/top-ups").header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key).contentType("application/json").content(payload.replace("100001","100000"))).andExpect(status().isOk());
  assertThrows(IssuanceFailure.class,()->grants.mintTopUp(request,terminal,c.cardHandle(),100001L,actor,session));session.invalidate();assertThrows(IssuanceFailure.class,()->grants.check(g,terminal,"GET","/api/v1/terminal/top-ups/"+request));
 }
 @Test void topUpGrantRejectsAuditorForeignCardStationAndUnknownFields()throws Exception{
  var c=issuance.reserve(UUID.randomUUID(),"Scope",LocalDate.of(2000,1,1),0,"other_staff",terminal);
  issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),c.priorityCode()),"other_staff",terminal);
  assertThrows(IssuanceFailure.class,()->grants.mintTopUp(UUID.randomUUID(),terminal,c.cardHandle(),1L,actor,session));
  db.update("UPDATE terminals SET role='TRAM_XE_BUYT' WHERE terminal_id=?",terminal);assertThrows(IssuanceFailure.class,()->grants.mintTopUp(UUID.randomUUID(),terminal,c.cardHandle(),1L,actor,session));
  mvc.perform(post("/api/v1/bridge/top-up-grants").with(user("audit").roles("AUDITOR")).with(csrf()).contentType("application/json").content("{\"pin\":\"123456\"}")).andExpect(status().isBadRequest());
 }
 @Autowired JdbcTemplate db;@Autowired IssuanceService issuance;@Autowired BridgeGrants grants;@Autowired MockMvc mvc;
 final String actor="bridge_staff",terminal="BRIDGE-TEST",key="f".repeat(64);MockHttpSession session;UUID id;String token;
 @BeforeEach void setup(){assertEquals("transport_admin_test",db.queryForObject("SELECT DATABASE()",String.class));db.update("INSERT IGNORE INTO users(username,display_name,password_hash,enabled) VALUES(?,'Bridge fixture','unused',1)",actor);db.update("INSERT IGNORE INTO user_roles(user_id,role_name) SELECT id,'OPERATOR' FROM users WHERE username=?",actor);db.update("INSERT IGNORE INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Bridge test','QUAY_DICH_VU',?)",terminal,TerminalBootstrap.hash(key));id=UUID.fromString(issuance.prepareWeb(UUID.randomUUID(),"Bridge",LocalDate.of(2000,1,1),0,null,actor).id());session=new MockHttpSession();session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,new SecurityContextImpl(new UsernamePasswordAuthenticationToken(actor,null,List.of(new SimpleGrantedAuthority("ROLE_OPERATOR")))));token=grants.mint(id,terminal,actor,session).token();}
 @Test void validGrantAndTerminalKeyAuthorizeOnlyTheBoundIssuanceWithoutCookieCsrf()throws Exception{mvc.perform(get("/api/v1/terminal/issuances/"+id+"/request").header("X-Bridge-Grant",token).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isOk()).andExpect(jsonPath("createdBy").value(actor));mvc.perform(post("/api/v1/terminal/issuances/"+id+"/claim").header("X-Bridge-Grant",token).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isOk());}
 @Test void grantCannotListOtherCardsOrCreateOperationsOrUseOtherIssuance()throws Exception{for(String path:List.of("/api/v1/cards","/api/v1/admin/users","/api/v1/terminal/issuances/"+UUID.randomUUID()+"/request")){mvc.perform(get(path).header("X-Bridge-Grant",token).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isForbidden());}mvc.perform(post("/api/v1/terminal/card-operations").header("X-Bridge-Grant",token).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key).contentType("application/json").content("{}")).andExpect(status().isForbidden());}
 @Test void wrongKeyInvalidatedWebSessionRevokedGrantAndDisabledStaffAreDenied()throws Exception{String path="/api/v1/terminal/issuances/"+id+"/request";mvc.perform(get(path).header("X-Bridge-Grant",token).header("X-Terminal-Id",terminal).header("X-Terminal-Key","a".repeat(64))).andExpect(status().isForbidden());db.update("UPDATE users SET enabled=0 WHERE username=?",actor);assertThrows(IssuanceFailure.class,()->grants.check(token,terminal,"GET",path));db.update("UPDATE users SET enabled=1 WHERE username=?",actor);session.invalidate();assertThrows(IssuanceFailure.class,()->grants.check(token,terminal,"GET",path));grants.revoke(token);assertThrows(IssuanceFailure.class,()->grants.check(token,terminal,"GET",path));}
 @Test void browserMintStillRequiresStaffCsrfAndRejectsPinField()throws Exception{String request="{\"issuanceId\":\""+id+"\",\"terminalId\":\""+terminal+"\"}";mvc.perform(post("/api/v1/bridge/grants").session(session).contentType("application/json").content(request)).andExpect(status().isForbidden());mvc.perform(post("/api/v1/bridge/grants").session(session).with(csrf()).contentType("application/json").content(request)).andExpect(status().isOk());mvc.perform(post("/api/v1/bridge/grants").session(session).with(csrf()).contentType("application/json").content(request.substring(0,request.length()-1)+",\"pin\":\"123456\"}")).andExpect(status().isBadRequest());}
}
