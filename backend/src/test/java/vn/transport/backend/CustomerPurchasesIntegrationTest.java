package vn.transport.backend;

import java.time.*;
import java.util.*;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.identity.*;
import vn.transport.backend.bridge.BridgeGrants;
import vn.transport.backend.issuance.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Transactional
class CustomerPurchasesIntegrationTest {
    @Autowired MockMvc mvc;@Autowired JdbcTemplate db;@Autowired ObjectMapper json;@Autowired PasswordEncoder encoder;@Autowired IssuanceService issuance;@Autowired BridgeGrants grants;
    @MockitoBean CustomerCardRelay relay;
    private final String terminal="CUSTOMER-PURCHASE-TEST",key="e".repeat(64),password="Customer-purchase-test-2026";
    private static String hash;private long userId;private String handle;private Session user,admin;
    record Session(MockHttpSession session,String csrf){}
    @BeforeEach void setup()throws Exception{
        assertEquals("transport_admin_test",db.queryForObject("SELECT DATABASE()",String.class));if(hash==null)hash=encoder.encode(password);
        account("purchase_admin","ADMIN");userId=account("purchase_alice","USER");account("purchase_bob","USER");
        db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Customer purchase test','QUAY_DICH_VU',?)",terminal,TerminalBootstrap.hash(key));
        var c=issuance.reserve(UUID.randomUUID(),"Customer",LocalDate.of(2000,1,1),0,"purchase_admin",terminal);
        issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),0),"purchase_admin",terminal);handle=c.cardHandle();
        db.update("INSERT INTO user_cards(user_id,card_handle,linked_by) VALUES(?,?,'purchase_admin')",userId,handle);
        user=login("purchase_alice");admin=login("purchase_admin");
        when(relay.status()).thenReturn(json.valueToTree(Map.of("terminalId",terminal,"readers",List.of("isolated"))));
    }
    long account(String username,String role){db.update("INSERT INTO users(username,display_name,password_hash) VALUES(?,?,?)",username,username,hash);long id=db.queryForObject("SELECT id FROM users WHERE username=?",Long.class,username);db.update("INSERT INTO user_roles VALUES(?,?)",id,role);return id;}
    Session csrf(MockHttpSession session)throws Exception{var r=get("/api/v1/auth/csrf");if(session!=null)r.session(session);var response=mvc.perform(r).andReturn();return new Session((MockHttpSession)response.getRequest().getSession(),json.readTree(response.getResponse().getContentAsString()).path("token").asText());}
    Session login(String username)throws Exception{var s=csrf(null);mvc.perform(post("/api/v1/auth/login").session(s.session()).header("X-CSRF-TOKEN",s.csrf()).contentType("application/json").content(json.writeValueAsBytes(Map.of("username",username,"password",password)))).andExpect(status().isOk());return csrf(s.session());}
    ResultActions submit(String path,Object body,Session session)throws Exception{return mvc.perform(post("/api/v1/customer/"+path).session(session.session()).header("X-CSRF-TOKEN",session.csrf()).contentType("application/json").content(json.writeValueAsBytes(body)));}
    Map<String,Object> topUp(UUID id){return Map.of("id",id,"amount",100000);}
    Map<String,Object> pass(UUID id){return Map.of("id",id,"previewId",UUID.randomUUID(),"scope",1,"start",LocalDate.now(),"expectedFee",200000);}
    void topUpReceipt(UUID id){db.update("INSERT INTO top_up_intents(id,card_handle,expected_counter,amount,balance_before,status,digest,created_by,terminal_id,counter,balance_after,authorization_mode,card_proof) VALUES(?,?,0,100000,0,'SUCCESS',?,'purchase_alice',?,1,100000,'COUNTER',?)",id.toString(),handle,"d".repeat(64),terminal,new byte[]{1});}
    @Test void anonymousAdminMissingCsrfAndUnlinkedUserCannotDispatch()throws Exception{
        mvc.perform(post("/api/v1/customer/top-ups").contentType("application/json").content(json.writeValueAsBytes(topUp(UUID.randomUUID())))).andExpect(status().isForbidden());
        submit("top-ups",topUp(UUID.randomUUID()),admin).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/customer/top-ups").session(user.session()).contentType("application/json").content(json.writeValueAsBytes(topUp(UUID.randomUUID())))).andExpect(status().isForbidden());
        submit("top-ups",topUp(UUID.randomUUID()),login("purchase_bob")).andExpect(status().isConflict());verifyNoInteractions(relay);
    }
    @Test void userCannotSupplyAnotherCardTerminalCredentialsOrCashFlags()throws Exception{
        for(String extra:List.of("cardHandle","terminalId","feeConfirmed","allowWallet","grant")){
            var body=new HashMap<String,Object>(pass(UUID.randomUUID()));body.put(extra,extra.equals("feeConfirmed")?true:"forged");submit("pass-purchases",body,user).andExpect(status().isBadRequest());
        }
        for(long amount:List.of(-1L,0L,5000001L))submit("top-ups",Map.of("id",UUID.randomUUID(),"amount",amount),user).andExpect(status().isBadRequest());verifyNoInteractions(relay);
    }
    @Test void shopReturnsTheLiveBookingDateAndEveryPassPeriodForSharedActionLabels()throws Exception{
        var day=LocalDate.of(2026,12,24);
        var periods=List.of(Map.of("scope",1,"start","2026-12-01","end","2026-12-30"),Map.of("scope",2,"start","2027-01-01","end","2027-01-30"));
        var quotes=List.of(Map.of("basePrice",200000,"payable",200000),Map.of("basePrice",300000,"payable",300000),Map.of("basePrice",450000,"payable",450000));
        when(relay.call(eq("/bridge/card-action"),any())).thenReturn(json.valueToTree(Map.of("status","PREVIEW","previewId",UUID.randomUUID(),"bookingDate",day,"passes",periods,"quotes",quotes,"balance",500000)));
        mvc.perform(get("/api/v1/customer/shop").session(user.session())).andExpect(status().isOk())
            .andExpect(jsonPath("bookingDate").value("2026-12-24")).andExpect(jsonPath("passes.length()").value(2))
            .andExpect(jsonPath("passes[0].scope").value(1)).andExpect(jsonPath("passes[1].start").value("2027-01-01"))
            .andExpect(jsonPath("products[0].start").value("2026-12-31")).andExpect(jsonPath("products[2].start").value("2027-01-31"))
            .andExpect(jsonPath("paymentMethod").value("WALLET"));
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM customer_card_requests WHERE user_id=?",Integer.class,userId));
    }
    @Test void topUpUsesOwnedCardAndNarrowGrantThenRetriesWithoutDispatch()throws Exception{
        UUID id=UUID.randomUUID();when(relay.call(eq("/bridge/top-up"),any())).thenAnswer(invocation->{
            var body=(Map<?,?>)invocation.getArgument(1);assertEquals(handle,body.get("cardHandle"));String token=(String)body.get("grant");
            assertEquals(userId,grants.check(token,terminal,"GET","/api/v1/terminal/top-ups/"+id).customerId());
            for(String path:List.of("/api/v1/terminal/top-ups/"+id+"/confirm","/api/v1/admin/users","/api/v1/terminal/top-ups/"+UUID.randomUUID()))assertThrows(IssuanceFailure.class,()->grants.check(token,terminal,"POST",path));
            topUpReceipt(id);return json.valueToTree(Map.of("status","SUCCESS"));
        });
        submit("top-ups",topUp(id),user).andExpect(status().isOk()).andExpect(jsonPath("status").value("SUCCESS")).andExpect(jsonPath("paymentMethod").value("SIMULATED")).andExpect(jsonPath("balanceAfter").value(100000));
        submit("top-ups",topUp(id),user).andExpect(status().isOk()).andExpect(jsonPath("status").value("SUCCESS"));verify(relay,times(1)).call(eq("/bridge/top-up"),any());verify(relay,times(1)).status();
        submit("top-ups",Map.of("id",id,"amount",200000),user).andExpect(status().isConflict());submit("top-ups",topUp(id),login("purchase_bob")).andExpect(status().isConflict());
    }
    @Test void lostReplyRetainsUuidAndAReceiptAlreadyCommittedIsNotSentAgain()throws Exception{
        UUID id=UUID.randomUUID();when(relay.call(eq("/bridge/top-up"),any())).thenAnswer(invocation->{topUpReceipt(id);throw new IssuanceFailure(503,"LOST_REPLY","Lost reply");});
        submit("top-ups",topUp(id),user).andExpect(status().isServiceUnavailable());
        submit("top-ups",topUp(id),user).andExpect(status().isOk()).andExpect(jsonPath("status").value("SUCCESS"));verify(relay,times(1)).call(eq("/bridge/top-up"),any());
    }
    @Test void unverifiedSuccessNeverBecomesSuccessAndOtherRequestsAreBlockedUntilRetry()throws Exception{
        UUID id=UUID.randomUUID();when(relay.call(eq("/bridge/top-up"),any())).thenReturn(json.valueToTree(Map.of("status","SUCCESS")));
        submit("top-ups",topUp(id),user).andExpect(status().isConflict());submit("top-ups",topUp(UUID.randomUUID()),user).andExpect(status().isConflict());
        assertNull(db.queryForObject("SELECT result FROM customer_card_requests WHERE id=?",String.class,id.toString()));
    }
    @Test void definitivePrewriteFailureAllowsAFreshRequestAndNeverUpdatesWallet()throws Exception{
        when(relay.call(eq("/bridge/top-up"),any())).thenReturn(json.valueToTree(Map.of("status","FAILED","message","Chưa có thẻ")));
        for(int i=0;i<2;i++)submit("top-ups",topUp(UUID.randomUUID()),user).andExpect(status().isOk()).andExpect(jsonPath("status").value("FAILED"));
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM card_wallets WHERE card_handle=?",Integer.class,handle));
    }
    @Test void busyRelayCannotCloseAnEarlierUncertainCardWriteAsFailed()throws Exception{
        UUID id=UUID.randomUUID();
        when(relay.call(eq("/bridge/top-up"),any())).thenAnswer(invocation->{
            db.update("INSERT INTO top_up_intents(id,card_handle,expected_counter,amount,balance_before,status,digest,created_by,terminal_id,authorization_mode,write_started) VALUES(?,?,0,100000,0,'UNKNOWN',?,'purchase_alice',?,'COUNTER',TRUE)",id.toString(),handle,"d".repeat(64),terminal);
            return json.valueToTree(Map.of("status","FAILED","message","Reader became busy"));
        });
        submit("top-ups",topUp(id),user).andExpect(status().isConflict());
        assertNull(db.queryForObject("SELECT result FROM customer_card_requests WHERE id=?",String.class,id.toString()));
        submit("top-ups",topUp(UUID.randomUUID()),user).andExpect(status().isConflict());
    }
    @Test void passDelegationBindsWalletOnlyPriceScopeDateAndNoLegacyConfirmation()throws Exception{
        UUID id=UUID.randomUUID();var request=pass(id);
        when(relay.call(eq("/bridge/card-action"),any())).thenAnswer(invocation->{
            var body=(Map<?,?>)invocation.getArgument(1);String token=(String)body.get("grant");var grant=grants.check(token,terminal,"GET","/api/v1/terminal/bridge/action-authorizations/"+id);
            assertFalse(grant.action().feeConfirmed());assertEquals(200000,grant.action().expectedFee());assertEquals(1,grant.action().scope());
            assertThrows(IssuanceFailure.class,()->grants.check(token,terminal,"POST","/api/v1/terminal/travel-intents/"+id+"/confirm"));
            var forged=new vn.transport.backend.travel.TravelService.Request(id,handle,0,500000L,"RENEW",1,0,LocalDate.now(),false,true,true,(LocalDate)request.get("start"),new vn.transport.backend.pricing.PricingService.Quote(1,200000,List.of(0,60,40,80),0,200000));
            assertThrows(IssuanceFailure.class,()->BridgeGrants.bindPass(grant,forged));
            return json.valueToTree(Map.of("status","FAILED","message","Test prewrite failure"));
        });submit("pass-purchases",request,user).andExpect(status().isOk()).andExpect(jsonPath("status").value("FAILED"));
    }
    @Test void unlinkOrSessionVersionChangeImmediatelyRevokesRelayGrant()throws Exception{
        when(relay.call(eq("/bridge/top-up"),any())).thenAnswer(invocation->{
            var body=(Map<?,?>)invocation.getArgument(1);String token=(String)body.get("grant");String path="/api/v1/terminal/top-ups/"+body.get("requestId");
            db.update("UPDATE users SET auth_version=auth_version+1 WHERE id=?",userId);assertThrows(IssuanceFailure.class,()->grants.check(token,terminal,"GET",path));
            db.update("UPDATE users SET auth_version=auth_version-1 WHERE id=?",userId);db.update("DELETE FROM user_cards WHERE user_id=?",userId);assertThrows(IssuanceFailure.class,()->grants.check(token,terminal,"GET",path));
            return json.valueToTree(Map.of("status","FAILED","message","Revoked"));
        });submit("top-ups",topUp(UUID.randomUUID()),user).andExpect(status().isOk()).andExpect(jsonPath("status").value("FAILED"));
    }
}
