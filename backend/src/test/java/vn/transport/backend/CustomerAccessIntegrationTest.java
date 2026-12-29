package vn.transport.backend;

import java.time.LocalDate;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.issuance.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Transactional
class CustomerAccessIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired PasswordEncoder encoder;
    @Autowired IssuanceService issuance;
    private static final String PASSWORD="Customer-test-password-2026";
    private static String hash;
    private final String admin="customer_admin",alice="customer_alice",bob="customer_bob",terminal="CUSTOMER-ACCOUNT-TEST";
    private long aliceId,bobId,adminId;
    @BeforeEach void setup() {
        assertEquals("transport_admin_test",db.queryForObject("SELECT DATABASE()",String.class));
        if(hash==null)hash=encoder.encode(PASSWORD);
        adminId=account(admin,"ADMIN");aliceId=account(alice,"USER");bobId=account(bob,"USER");
        db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Customer account test','QUAY_DICH_VU',?)",terminal,TerminalBootstrap.hash("e".repeat(64)));
    }
    private long account(String name,String role) {
        db.update("INSERT INTO users(username,display_name,password_hash) VALUES(?,?,?)",name,name,hash);
        long id=db.queryForObject("SELECT id FROM users WHERE username=?",Long.class,name);
        db.update("INSERT INTO user_roles(user_id,role_name) VALUES(?,?)",id,role);return id;
    }
    private record Session(MockHttpSession session,String csrf) { }
    private Session csrfSession(MockHttpSession session)throws Exception {
        var request=get("/api/v1/auth/csrf");if(session!=null)request.session(session);
        var r=mvc.perform(request).andExpect(status().isOk()).andReturn();
        return new Session((MockHttpSession)r.getRequest().getSession(),json.readTree(r.getResponse().getContentAsString()).path("token").asText());
    }
    private Session login(String name)throws Exception {
        var s=csrfSession(null);
        mvc.perform(post("/api/v1/auth/login").session(s.session()).header("X-CSRF-TOKEN",s.csrf()).contentType("application/json")
            .content(json.writeValueAsBytes(Map.of("username",name,"password",PASSWORD)))).andExpect(status().isOk());
        return csrfSession(s.session());
    }
    private IssuanceService.Card card(String name,boolean confirmed) {
        var c=issuance.reserve(UUID.randomUUID(),name,LocalDate.of(2000,1,1),0,admin,terminal);
        if(!confirmed)return c;
        return issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),c.priorityCode()),admin,terminal);
    }
    private ResultActions link(Session admin,long id,String code)throws Exception {
        return mvc.perform(put("/api/v1/admin/users/"+id+"/card").session(admin.session()).header("X-CSRF-TOKEN",admin.csrf()).contentType("application/json").content(json.writeValueAsBytes(Map.of("cardCode",code))));
    }
    @Test void terminalPinLockIsVisibleOnlyToAdminsAndTheCurrentCardOwner()throws Exception {
        var first=card("PIN Alice",true);var second=card("PIN Bob",true);var staff=login(admin);
        link(staff,aliceId,first.cardCode()).andExpect(status().isOk());link(staff,bobId,second.cardCode()).andExpect(status().isOk());
        String path="/api/v1/cards/by-handle/"+first.cardHandle()+"/pin-status";
        mvc.perform(get(path).session(staff.session())).andExpect(status().isOk()).andExpect(jsonPath("snapshot").isEmpty());
        var device=csrfSession(null);
        mvc.perform(post("/api/v1/terminal/cards/"+first.cardHandle()+"/pin-status").session(device.session()).header("X-CSRF-TOKEN",device.csrf())
            .header("X-Terminal-Id",terminal).header("X-Terminal-Key","e".repeat(64)).contentType("application/json").content("{\"lifecycle\":2,\"remainingAttempts\":0}"))
            .andExpect(status().isNoContent());
        mvc.perform(get(path).session(staff.session())).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
            .andExpect(jsonPath("snapshot.blocked").value(true)).andExpect(jsonPath("snapshot.remainingAttempts").value(0)).andExpect(jsonPath("snapshot.observedAt").exists());
        var aliceSession=login(alice);var bobSession=login(bob);
        mvc.perform(get("/api/v1/customer/workspace/cards/by-handle/"+first.cardHandle()+"/pin-status").session(aliceSession.session()))
            .andExpect(status().isOk()).andExpect(jsonPath("snapshot.blocked").value(true)).andExpect(jsonPath("snapshot.terminalId").doesNotExist()).andExpect(jsonPath("snapshot.pin").doesNotExist());
        mvc.perform(get("/api/v1/customer/workspace/cards/by-handle/"+second.cardHandle()+"/pin-status").session(aliceSession.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/customer/workspace/cards/by-handle/"+first.cardHandle()+"/pin-status").session(bobSession.session())).andExpect(status().isNotFound());
        mvc.perform(get(path).session(aliceSession.session())).andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/admin/users/"+aliceId+"/card").session(staff.session()).header("X-CSRF-TOKEN",staff.csrf())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/customer/workspace/cards/by-handle/"+first.cardHandle()+"/pin-status").session(aliceSession.session())).andExpect(status().isNotFound());
    }
    @Test void pinObservationsRequireDeviceCredentialsCsrfAndConsistentValues()throws Exception {
        var c=card("PIN validation",true);var device=csrfSession(null);String path="/api/v1/terminal/cards/"+c.cardHandle()+"/pin-status";
        for(String body:List.of("{}","{\"lifecycle\":0,\"remainingAttempts\":5}","{\"lifecycle\":1,\"remainingAttempts\":0}","{\"lifecycle\":2,\"remainingAttempts\":1}","{\"lifecycle\":1,\"remainingAttempts\":6}","{\"lifecycle\":2,\"remainingAttempts\":-1}","{\"lifecycle\":2,\"remainingAttempts\":0,\"pin\":\"123456\"}"))
            mvc.perform(post(path).session(device.session()).header("X-CSRF-TOKEN",device.csrf()).header("X-Terminal-Id",terminal).header("X-Terminal-Key","e".repeat(64)).contentType("application/json").content(body)).andExpect(status().isBadRequest());
        mvc.perform(post(path).session(device.session()).header("X-Terminal-Id",terminal).header("X-Terminal-Key","e".repeat(64)).contentType("application/json").content("{\"lifecycle\":2,\"remainingAttempts\":0}")).andExpect(status().isForbidden());
        mvc.perform(post(path).session(device.session()).header("X-CSRF-TOKEN",device.csrf()).header("X-Terminal-Id",terminal).header("X-Terminal-Key","f".repeat(64)).contentType("application/json").content("{\"lifecycle\":2,\"remainingAttempts\":0}")).andExpect(status().isForbidden());
        var customer=login(alice);mvc.perform(post(path).session(customer.session()).header("X-CSRF-TOKEN",customer.csrf()).header("X-Terminal-Id",terminal).header("X-Terminal-Key","e".repeat(64)).contentType("application/json").content("{\"lifecycle\":2,\"remainingAttempts\":0}")).andExpect(status().isForbidden());
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM card_pin_status WHERE card_handle=?",Integer.class,c.cardHandle()));
    }
    @Test void stationPinObservationsCannotUnlockACardWithoutAdminProof()throws Exception {
        var c=card("PIN station",true);var device=csrfSession(null);String path="/api/v1/terminal/cards/"+c.cardHandle()+"/pin-status";
        db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES('PIN-STATUS-BUS','PIN status bus','TRAM_XE_BUYT',?)",TerminalBootstrap.hash("c".repeat(64)));
        for(int remaining:List.of(0,5))mvc.perform(post(path).session(device.session()).header("X-CSRF-TOKEN",device.csrf()).header("X-Terminal-Id","PIN-STATUS-BUS").header("X-Terminal-Key","c".repeat(64))
            .contentType("application/json").content(json.writeValueAsBytes(Map.of("lifecycle",remaining==0?2:1,"remainingAttempts",remaining)))).andExpect(status().isNoContent());
        var staff=login(admin);mvc.perform(get("/api/v1/cards/by-handle/"+c.cardHandle()+"/pin-status").session(staff.session())).andExpect(status().isOk()).andExpect(jsonPath("snapshot.blocked").value(true)).andExpect(jsonPath("snapshot.remainingAttempts").value(5));
        mvc.perform(get("/api/v1/cards/"+c.id()+"/management").session(staff.session())).andExpect(status().isOk()).andExpect(jsonPath("status").value("LOCKED"));
    }
    @Test void userLogsInRestoresIdentityAndLogsOutWithCsrf()throws Exception {
        var s=login(alice);
        mvc.perform(get("/api/v1/me").session(s.session())).andExpect(status().isOk()).andExpect(jsonPath("roles[0]").value("USER")).andExpect(jsonPath("password").doesNotExist()).andExpect(jsonPath("passwordHash").doesNotExist());
        mvc.perform(get("/api/v1/customer/card").session(s.session())).andExpect(status().isOk()).andExpect(jsonPath("card").isEmpty());
        mvc.perform(post("/api/v1/auth/logout").session(s.session())).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/auth/logout").session(s.session()).header("X-CSRF-TOKEN",s.csrf())).andExpect(status().isNoContent());
        assertTrue(s.session().isInvalid());
    }
    @Test void userCannotReachAnyAdministrativeOrTerminalApiEvenWithDeviceHeaders()throws Exception {
        var s=login(alice);
        for(String path:List.of("/admin/users","/cards","/reports/summary","/transactions","/catalog","/system/status","/audit-logs","/reconciliation"))
            mvc.perform(get("/api/v1"+path).session(s.session())).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/terminal/context").session(s.session()).header("X-Terminal-Id",terminal).header("X-Terminal-Key","e".repeat(64))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/bridge/top-up-grants").session(s.session()).header("X-CSRF-TOKEN",s.csrf()).contentType("application/json").content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/customer/card").session(s.session()).header("X-CSRF-TOKEN",s.csrf()).contentType("application/json").content("{}")).andExpect(status().isMethodNotAllowed());
    }
    @Test void passengerCardComesOnlyFromAccountLinkAndDoesNotExposeStaffEvidence()throws Exception {
        var first=card("Alice passenger",true);var second=card("Bob passenger",true);var staff=login(admin);
        link(staff,aliceId,first.cardCode()).andExpect(status().isOk());link(staff,bobId,second.cardCode()).andExpect(status().isOk());
        db.update("INSERT INTO card_wallets(card_handle,counter,balance) VALUES(?,1,125000)",first.cardHandle());
        var a=login(alice);
        var body=mvc.perform(get("/api/v1/customer/card").param("cardHandle",second.cardHandle()).session(a.session())).andExpect(status().isOk())
            .andExpect(jsonPath("card.cardCode").value(first.cardCode())).andExpect(jsonPath("wallet.balance").value(125000)).andExpect(jsonPath("dataSource").value("SYNCED_SNAPSHOT"))
            .andExpect(jsonPath("card.createdBy").doesNotExist()).andExpect(jsonPath("card.requestDigest").doesNotExist()).andReturn().getResponse().getContentAsString();
        assertFalse(body.contains(second.cardHandle()));assertFalse(body.contains(second.cardCode()));
        mvc.perform(get("/api/v1/cards/"+second.id()).session(a.session())).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/cards/by-handle/"+second.cardHandle()+"/wallet").session(a.session())).andExpect(status().isForbidden());
    }
    @Test void linkingIsAdminOnlyRequiresCsrfAndRejectsUnconfirmedOrDuplicateOwnership()throws Exception {
        var c=card("Linked",true);var pending=card("Not issued",false);var staff=login(admin);var a=login(alice);
        mvc.perform(put("/api/v1/admin/users/"+aliceId+"/card").session(staff.session()).contentType("application/json").content("{}")).andExpect(status().isForbidden());
        link(a,aliceId,c.cardCode()).andExpect(status().isForbidden());
        link(staff,aliceId,pending.cardCode()).andExpect(status().isConflict());
        link(staff,adminId,c.cardCode()).andExpect(status().isConflict());
        link(staff,aliceId,c.cardCode()).andExpect(status().isOk()).andExpect(jsonPath("card.cardCode").value(c.cardCode()));
        link(staff,aliceId,c.cardCode()).andExpect(status().isOk());
        link(staff,bobId,c.cardCode()).andExpect(status().isConflict());
        link(staff,aliceId,card("Another",true).cardCode()).andExpect(status().isConflict());
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM user_cards WHERE user_id=?",Integer.class,aliceId));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE action='USER_CARD_LINK' AND target_id=?",Integer.class,Long.toString(aliceId)));
    }
    @Test void unlinkImmediatelyRemovesPassengerAccessAndAllowsCardReplacement()throws Exception {
        var c=card("Old",true);var next=card("Replacement",true);var staff=login(admin);link(staff,aliceId,c.cardCode()).andExpect(status().isOk());var a=login(alice);
        mvc.perform(delete("/api/v1/admin/users/"+aliceId+"/card").session(staff.session()).header("X-CSRF-TOKEN",staff.csrf())).andExpect(status().isOk()).andExpect(jsonPath("card").isEmpty());
        mvc.perform(get("/api/v1/customer/card").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("card").isEmpty());
        link(staff,aliceId,next.cardCode()).andExpect(status().isOk());
        mvc.perform(get("/api/v1/customer/card").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("card.cardCode").value(next.cardCode()));
    }
    @Test void adminCreatesOnlyOneSupportedRoleAndLegacyAccountsHaveNoAccess()throws Exception {
        var staff=login(admin);
        for(var roles:List.of(List.of("OPERATOR"),List.of("AUDITOR"),List.of("ADMIN","USER"),List.of("UNKNOWN")))
            mvc.perform(post("/api/v1/admin/users").session(staff.session()).header("X-CSRF-TOKEN",staff.csrf()).contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("username","rejected_account","displayName","Rejected","password",PASSWORD,"roles",roles)))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/admin/users").session(staff.session()).header("X-CSRF-TOKEN",staff.csrf()).contentType("application/json")
            .content(json.writeValueAsBytes(Map.of("username","new_passenger","displayName","Passenger","password",PASSWORD,"roles",List.of("USER"))))).andExpect(status().isOk()).andExpect(jsonPath("roles[0]").value("USER"));
        for(String role:List.of("OPERATOR","AUDITOR")) {
            String name="retired_"+role.toLowerCase();account(name,role);var s=csrfSession(null);
            mvc.perform(post("/api/v1/auth/login").session(s.session()).header("X-CSRF-TOKEN",s.csrf()).contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("username",name,"password",PASSWORD)))).andExpect(status().isUnauthorized());
            mvc.perform(get("/api/v1/cards").with(user(name).roles(role))).andExpect(status().isForbidden());
        }
    }
    @Test void disablingOrChangingRoleRevokesExistingSessionsEvenAfterReenable()throws Exception {
        var staff=login(admin);var a=login(alice);
        mvc.perform(patch("/api/v1/admin/users/"+aliceId).session(staff.session()).header("X-CSRF-TOKEN",staff.csrf()).contentType("application/json").content("{\"enabled\":false}")).andExpect(status().isOk());
        mvc.perform(patch("/api/v1/admin/users/"+aliceId).session(staff.session()).header("X-CSRF-TOKEN",staff.csrf()).contentType("application/json").content("{\"enabled\":true}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/customer/card").session(a.session())).andExpect(status().isUnauthorized());
        var b=login(bob);
        mvc.perform(patch("/api/v1/admin/users/"+bobId).session(staff.session()).header("X-CSRF-TOKEN",staff.csrf()).contentType("application/json").content("{\"roles\":[\"ADMIN\"]}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/me").session(b.session())).andExpect(status().isUnauthorized());
    }
    @Test void linkedAccountCannotBecomeAdminUntilCardIsUnlinked()throws Exception {
        var staff=login(admin);link(staff,aliceId,card("Passenger",true).cardCode()).andExpect(status().isOk());
        mvc.perform(patch("/api/v1/admin/users/"+aliceId).session(staff.session()).header("X-CSRF-TOKEN",staff.csrf()).contentType("application/json").content("{\"roles\":[\"ADMIN\"]}")).andExpect(status().isConflict());
    }
    private String topUp(String handle,String at) {
        String id=UUID.randomUUID().toString();
        db.update("INSERT INTO top_up_intents(id,card_handle,expected_counter,amount,balance_before,status,digest,created_by,terminal_id,counter,balance_after,created_at,confirmed_at) VALUES(?,?,0,100000,0,'SUCCESS',?,?,?,1,100000,?,?)",id,handle,"a".repeat(64),admin,terminal,java.sql.Timestamp.from(java.time.Instant.parse(at)),java.sql.Timestamp.from(java.time.Instant.parse(at)));
        return id;
    }
    private String trip(String handle,String kind,String at,boolean cash) {
        String id=UUID.randomUUID().toString();
        db.update("INSERT INTO travel_intents(id,card_handle,expected_counter,balance_before,kind,route,station,request_date,allow_wallet,fee_confirmed,fee,status,digest,created_by,terminal_id,predicted_charge,predicted_balance,predicted_result,predicted_reason,predicted_pass_scope,charge,balance_after,created_at,confirmed_at) VALUES(?,?,1,100000,?,1,1,'2026-12-23',1,?,?,'SUCCESS',?,?,?,0,100000,'SUCCESS','OK',0,?,?,?,?)",id,handle,kind,cash,kind.equals("RENEW")?200000:0,"b".repeat(64),admin,terminal,kind.equals("RENEW")?0:8000,kind.equals("RENEW")?100000:92000,java.sql.Timestamp.from(java.time.Instant.parse(at)),java.sql.Timestamp.from(java.time.Instant.parse(at)));
        return id;
    }
    @Test void passengerHistoryIsPagedAndNeverIncludesAnotherLinkedCard()throws Exception {
        var first=card("Alice",true);var second=card("Bob",true);var staff=login(admin);link(staff,aliceId,first.cardCode());link(staff,bobId,second.cardCode());
        topUp(first.cardHandle(),"2026-12-22T17:00:00Z");String travel=trip(first.cardHandle(),"TRIP","2026-12-23T10:00:00Z",false);String foreign=topUp(second.cardHandle(),"2026-12-23T11:00:00Z");var a=login(alice);
        var body=mvc.perform(get("/api/v1/customer/transactions?size=1").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("total").value(2)).andExpect(jsonPath("items.length()").value(1)).andExpect(jsonPath("items[0].kind").value("TRIP")).andReturn().getResponse().getContentAsString();
        assertFalse(body.contains(foreign));assertFalse(body.contains("createdBy"));assertFalse(body.contains("terminalId"));assertFalse(body.contains("digest"));
        mvc.perform(get("/api/v1/customer/transactions?page=1&size=1").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("items[0].kind").value("TOP_UP"));
        mvc.perform(get("/api/v1/customer/transactions/TRIP/"+travel).session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("amount").value(8000));
        mvc.perform(get("/api/v1/customer/transactions/TOP_UP/"+foreign).session(a.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/customer/transactions?kind=TOP_UP&status=SUCCESS").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("total").value(1));
    }
    @Test void historyOmitsWalletConsentChecksBeforePaginationButKeepsRealFailuresAndFreeTrips()throws Exception {
        var c=card("Passenger history",true);var staff=login(admin);link(staff,aliceId,c.cardCode()).andExpect(status().isOk());var passenger=login(alice);
        var checks=new ArrayList<String>();int second=0;
        for(String reason:List.of("NO_PASS","WRONG_ROUTE","EXPIRED","NOT_YET_VALID")){
            String id=trip(c.cardHandle(),"TRIP","2026-12-23T10:00:0"+(second++)+"Z",false);checks.add(id);
            db.update("UPDATE travel_intents SET status='REJECTED',allow_wallet=FALSE,charge=0,reason=? WHERE id=?",reason,id);
        }
        String paid=trip(c.cardHandle(),"TRIP","2026-12-23T10:01:00Z",false);
        String failed=trip(c.cardHandle(),"TRIP","2026-12-23T10:02:00Z",false);
        db.update("UPDATE travel_intents SET status='REJECTED',reason='INSUFFICIENT',balance_after=balance_before WHERE id=?",failed);
        String free=trip(c.cardHandle(),"TRIP","2026-12-23T10:03:00Z",false);
        db.update("UPDATE travel_intents SET allow_wallet=FALSE,charge=0,balance_after=balance_before WHERE id=?",free);
        mvc.perform(get("/api/v1/customer/transactions?kind=TRIP&size=2").session(passenger.session())).andExpect(status().isOk()).andExpect(jsonPath("total").value(3)).andExpect(jsonPath("items.length()").value(2)).andExpect(jsonPath("items[0].id").value(free)).andExpect(jsonPath("items[0].amount").value(0)).andExpect(jsonPath("items[1].id").value(failed));
        mvc.perform(get("/api/v1/customer/transactions?kind=TRIP&size=2&page=1").session(passenger.session())).andExpect(status().isOk()).andExpect(jsonPath("total").value(3)).andExpect(jsonPath("items.length()").value(1)).andExpect(jsonPath("items[0].id").value(paid));
        mvc.perform(get("/api/v1/customer/transactions?status=REJECTED").session(passenger.session())).andExpect(status().isOk()).andExpect(jsonPath("total").value(1)).andExpect(jsonPath("items[0].id").value(failed));
        for(String id:checks)mvc.perform(get("/api/v1/customer/transactions/TRIP/"+id).session(passenger.session())).andExpect(status().isNotFound());
        assertEquals(7,db.queryForObject("SELECT COUNT(*) FROM travel_intents WHERE card_handle=?",Integer.class,c.cardHandle()));
    }
    @Test void historyDatesAreInclusiveInVietnamTimeAndCashPassFeeIsNotZero()throws Exception {
        var c=card("Alice",true);var staff=login(admin);link(staff,aliceId,c.cardCode());
        topUp(c.cardHandle(),"2026-12-22T16:59:59Z");topUp(c.cardHandle(),"2026-12-22T17:00:00Z");String cash=trip(c.cardHandle(),"RENEW","2026-12-23T16:59:59Z",true);topUp(c.cardHandle(),"2026-12-23T17:00:00Z");var a=login(alice);
        mvc.perform(get("/api/v1/customer/transactions?from=2026-12-23&to=2026-12-23").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("total").value(2));
        mvc.perform(get("/api/v1/customer/transactions/RENEW/"+cash).session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("paymentMethod").value("CASH")).andExpect(jsonPath("amount").value(200000)).andExpect(jsonPath("balanceBefore").value(100000)).andExpect(jsonPath("balanceAfter").value(100000));
        for(String query:List.of("size=0","size=101","page=-1","kind=ADMIN","status=OTHER","from=2026-02-30","from=2026-12-24&to=2026-12-23"))
            mvc.perform(get("/api/v1/customer/transactions?"+query).session(a.session())).andExpect(status().isBadRequest());
    }
    @Test void unlinkedUserHasEmptyHistoryAndBaseCatalogWithoutInventedDiscount()throws Exception {
        var a=login(alice);
        mvc.perform(get("/api/v1/customer/transactions").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("cardLinked").value(false)).andExpect(jsonPath("total").value(0));
        mvc.perform(get("/api/v1/customer/passes").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("items").isEmpty());
        mvc.perform(get("/api/v1/customer/catalog").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("priorityCode").isEmpty()).andExpect(jsonPath("passProducts.length()").value(3)).andExpect(jsonPath("passProducts[0].personalFare").isEmpty()).andExpect(jsonPath("routes.length()").value(2));
    }
    @Test void personalFaresUseConfirmedProfileAndIgnoreCallerSuppliedPriority()throws Exception {
        var c=card("Alice",true);var staff=login(admin);link(staff,aliceId,c.cardCode());db.update("UPDATE card_profiles SET priority_code=2 WHERE card_handle=?",c.cardHandle());var a=login(alice);
        mvc.perform(get("/api/v1/customer/catalog?priorityCode=3").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("priorityCode").value(2)).andExpect(jsonPath("category").value("Sinh viên")).andExpect(jsonPath("routes[0].stations.length()").value(3));
        db.update("UPDATE card_profiles SET priority_code=0 WHERE card_handle=?",c.cardHandle());
        var plain=mvc.perform(get("/api/v1/customer/catalog").session(a.session())).andExpect(status().isOk()).andReturn();var root=json.readTree(plain.getResponse().getContentAsString());assertEquals(root.path("passProducts").get(0).path("basePrice"),root.path("passProducts").get(0).path("personalFare"));
    }
    private static final String WORKSPACE="/api/v1/customer/workspace";
    @Test void customerCardReadsUseTheConfirmedProfileRatherThanOriginalIssuanceFields()throws Exception {
        var c=card("Original profile",true);var staff=login(admin);link(staff,aliceId,c.cardCode()).andExpect(status().isOk());
        db.update("UPDATE card_profiles SET full_name=?,birth_date=?,priority_code=?,phone_number=?,revision=2 WHERE card_handle=?","Updated profile",LocalDate.of(1999,2,3),2,"0987654321",c.cardHandle());
        var a=login(alice);
        mvc.perform(get(WORKSPACE+"/cards/"+c.id()).session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("phoneNumber").value("0987654321")).andExpect(jsonPath("fullName").value("Updated profile")).andExpect(jsonPath("birthDate").value("1999-02-03")).andExpect(jsonPath("priorityCode").value(2));
        mvc.perform(get(WORKSPACE+"/cards").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("items[0].phoneNumber").value("0987654321"));
        mvc.perform(get(WORKSPACE+"/cards?q=Updated").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("total").value(1));
        mvc.perform(get(WORKSPACE+"/cards?q=Original").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("total").value(0));
        mvc.perform(get("/api/v1/customer/card").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("card.phoneNumber").value("0987654321"));
    }
    @Test void sharedCardScreensResolveOnlyTheCurrentlyLinkedCard()throws Exception {
        var first=card("Đặng Ánh",true);var second=card("Bob",true);var staff=login(admin);
        link(staff,aliceId,first.cardCode());link(staff,bobId,second.cardCode());var a=login(alice);
        mvc.perform(get(WORKSPACE+"/cards").session(a.session())).andExpect(status().isOk())
            .andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("total").value(1))
            .andExpect(jsonPath("items[0].id").value(first.id())).andExpect(jsonPath("items[0].createdBy").doesNotExist())
            .andExpect(jsonPath("items[0].requestDigest").doesNotExist());
        mvc.perform(get(WORKSPACE+"/cards?q=dang anh").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("total").value(1));
        mvc.perform(get(WORKSPACE+"/cards").param("q",second.cardCode()).session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("total").value(0));
        mvc.perform(get(WORKSPACE+"/cards?page=1&size=1").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("items").isEmpty()).andExpect(jsonPath("total").value(1));
        mvc.perform(get(WORKSPACE+"/cards/"+first.id()).session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("fullName").value("Đặng Ánh"));
        for(String suffix:List.of("","/photo","/management"))
            mvc.perform(get(WORKSPACE+"/cards/"+second.id()+suffix).session(a.session())).andExpect(status().isNotFound());
        for(String suffix:List.of("/wallet","/travel","/maintenance")) {
            mvc.perform(get(WORKSPACE+"/cards/by-handle/"+first.cardHandle()+suffix).session(a.session())).andExpect(status().isOk());
            mvc.perform(get(WORKSPACE+"/cards/by-handle/"+second.cardHandle()+suffix).session(a.session())).andExpect(status().isNotFound());
        }
        for(String query:List.of("page=-1","size=101","status=OTHER"))
            mvc.perform(get(WORKSPACE+"/cards?"+query).session(a.session())).andExpect(status().isBadRequest());
    }
    @Test void sharedTransactionsExportsAndReportsNeverIncludeAnotherAccountsCard()throws Exception {
        var first=card("Alice",true);var second=card("Bob",true);var staff=login(admin);
        link(staff,aliceId,first.cardCode());link(staff,bobId,second.cardCode());
        String own=topUp(first.cardHandle(),"2026-12-23T10:00:00Z"),foreign=topUp(second.cardHandle(),"2026-12-23T11:00:00Z");
        trip(first.cardHandle(),"TRIP","2026-12-23T12:00:00Z",false);trip(second.cardHandle(),"RENEW","2026-12-23T13:00:00Z",true);
        var a=login(alice);
        mvc.perform(get(WORKSPACE+"/transactions").param("cardHandle",second.cardHandle()).session(a.session()))
            .andExpect(status().isOk()).andExpect(jsonPath("total").value(2)).andExpect(jsonPath("items[0].cardCode").value(first.cardCode()))
            .andExpect(jsonPath("items[0].createdBy").doesNotExist()).andExpect(jsonPath("items[0].terminalId").doesNotExist());
        mvc.perform(get(WORKSPACE+"/transactions").param("q",foreign).session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("total").value(0));
        mvc.perform(get(WORKSPACE+"/transactions?kind=TOP_UP&from=2026-12-23&to=2026-12-23").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("total").value(1));
        String csv=mvc.perform(get(WORKSPACE+"/transactions/export").session(a.session())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(csv.contains(own));assertFalse(csv.contains(foreign));assertFalse(csv.contains(second.cardCode()));assertFalse(csv.contains(terminal));
        mvc.perform(get(WORKSPACE+"/reports/summary").session(a.session())).andExpect(status().isOk())
            .andExpect(jsonPath("confirmedCards").value(1)).andExpect(jsonPath("topUpTotal").value(100000))
            .andExpect(jsonPath("tripFareTotal").value(8000)).andExpect(jsonPath("tripCount").value(1)).andExpect(jsonPath("passFeeTotal").value(0));
        for(String suffix:List.of("/wallet","/travel")) {
            String history=mvc.perform(get(WORKSPACE+"/cards/by-handle/"+first.cardHandle()+suffix).session(a.session())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertFalse(history.contains("digest"));assertFalse(history.contains("createdBy"));assertFalse(history.contains("terminalId"));assertFalse(history.contains(foreign));
        }
        mvc.perform(get(WORKSPACE+"/transactions?from=2026-12-24&to=2026-12-23").session(a.session())).andExpect(status().isBadRequest());
    }
    @Test void sharedAccountScreenIsSelfOnlyAndOffersNoAdministrativeMutations()throws Exception {
        var a=login(alice);
        mvc.perform(get(WORKSPACE+"/users").param("id",Long.toString(bobId)).session(a.session())).andExpect(status().isOk())
            .andExpect(jsonPath("total").value(1)).andExpect(jsonPath("items[0].id").value(aliceId))
            .andExpect(jsonPath("items[0].passwordHash").doesNotExist());
        mvc.perform(get(WORKSPACE+"/users?page=1").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("items").isEmpty());
        mvc.perform(get(WORKSPACE+"/users/"+bobId).session(a.session())).andExpect(status().isNotFound());
        mvc.perform(post(WORKSPACE+"/users").session(a.session()).header("X-CSRF-TOKEN",a.csrf()).contentType("application/json").content("{}")).andExpect(status().isMethodNotAllowed());
        mvc.perform(get(WORKSPACE+"/catalog").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("pricing.passPrices.length()").value(3));
        mvc.perform(get(WORKSPACE+"/cards").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("total").value(0));
        mvc.perform(get(WORKSPACE+"/reports/summary").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("confirmedCards").value(0)).andExpect(jsonPath("topUpTotal").value(0));
        mvc.perform(get(WORKSPACE+"/cards")).andExpect(status().isUnauthorized());
    }
    @Test void unlinkingImmediatelyRevokesEverySharedCardReadAndReport()throws Exception {
        var c=card("Alice",true);var staff=login(admin);link(staff,aliceId,c.cardCode());topUp(c.cardHandle(),"2026-12-23T10:00:00Z");var a=login(alice);
        mvc.perform(delete("/api/v1/admin/users/"+aliceId+"/card").session(staff.session()).header("X-CSRF-TOKEN",staff.csrf())).andExpect(status().isOk());
        mvc.perform(get(WORKSPACE+"/cards/"+c.id()).session(a.session())).andExpect(status().isNotFound());
        mvc.perform(get(WORKSPACE+"/cards/by-handle/"+c.cardHandle()+"/wallet").session(a.session())).andExpect(status().isNotFound());
        mvc.perform(get(WORKSPACE+"/cards").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("total").value(0));
        mvc.perform(get(WORKSPACE+"/transactions").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("total").value(0));
        mvc.perform(get(WORKSPACE+"/reports/summary").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("topUpTotal").value(0));
        mvc.perform(patch(WORKSPACE+"/cards/"+c.id()+"/management").session(a.session()).header("X-CSRF-TOKEN",a.csrf()).contentType("application/json").content("{}")).andExpect(status().isMethodNotAllowed());
    }
    @Test void monthlyPassStatusUsesServerDateAndPreservesEveryPeriod()throws Exception {
        var c=card("Alice",true);var staff=login(admin);link(staff,aliceId,c.cardCode());var today=LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        var periods=List.of(Map.of("scope",1,"start",today.minusDays(60).toString(),"end",today.minusDays(31).toString()),Map.of("scope",2,"start",today.minusDays(3).toString(),"end",today.plusDays(26).toString()),Map.of("scope",3,"start",today.plusDays(30).toString(),"end",today.plusDays(59).toString()));
        db.update("INSERT INTO card_wallets(card_handle,counter,balance,pass_bookings) VALUES(?,1,100000,?)",c.cardHandle(),json.writeValueAsString(periods));var a=login(alice);
        mvc.perform(get("/api/v1/customer/passes").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("today").value(today.toString())).andExpect(jsonPath("timeZone").value("Asia/Ho_Chi_Minh")).andExpect(jsonPath("items.length()").value(3)).andExpect(jsonPath("items[0].status").value("EXPIRED")).andExpect(jsonPath("items[1].status").value("ACTIVE")).andExpect(jsonPath("items[2].status").value("UPCOMING"));
    }
    @Test void changingAccountPasswordRevokesAllSessionsAndKeepsTheOtherUserLoggedIn()throws Exception {
        var first=login(alice);var second=login(alice);var other=login(bob);String replacement="12345678";
        mvc.perform(post("/api/v1/customer/password").session(first.session()).header("X-CSRF-TOKEN",first.csrf()).contentType("application/json").content(json.writeValueAsBytes(Map.of("currentPassword",PASSWORD,"newPassword",replacement)))).andExpect(status().isNoContent()).andExpect(header().string("Set-Cookie",org.hamcrest.Matchers.containsString("Max-Age=0")));
        assertTrue(first.session().isInvalid());mvc.perform(get("/api/v1/me").session(second.session())).andExpect(status().isUnauthorized());mvc.perform(get("/api/v1/me").session(other.session())).andExpect(status().isOk());
        String stored=db.queryForObject("SELECT password_hash FROM users WHERE username=?",String.class,alice);assertTrue(encoder.matches(replacement,stored));assertFalse(encoder.matches(PASSWORD,stored));
        var login=csrfSession(null);mvc.perform(post("/api/v1/auth/login").session(login.session()).header("X-CSRF-TOKEN",login.csrf()).contentType("application/json").content(json.writeValueAsBytes(Map.of("username",alice,"password",replacement)))).andExpect(status().isOk());
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE actor=? AND action='PASSWORD_CHANGE'",Integer.class,alice));
    }
    @Test void passwordChangeRejectsWrongOldPasswordShortNewValueUnknownFieldsAndMissingCsrf()throws Exception {
        var a=login(alice);String before=db.queryForObject("SELECT password_hash FROM users WHERE username=?",String.class,alice);
        for(var body:List.of(Map.of("currentPassword","wrong","newPassword","Valid-new-password-2026"),Map.of("currentPassword",PASSWORD,"newPassword","1234567"),Map.of("currentPassword",PASSWORD,"newPassword",PASSWORD),Map.of("currentPassword",PASSWORD,"newPassword","ế".repeat(30))))
            mvc.perform(post("/api/v1/customer/password").session(a.session()).header("X-CSRF-TOKEN",a.csrf()).contentType("application/json").content(json.writeValueAsBytes(body))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/customer/password").session(a.session()).contentType("application/json").content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/customer/password").session(a.session()).header("X-CSRF-TOKEN",a.csrf()).contentType("application/json").content("{\"currentPassword\":\"x\",\"newPassword\":\"y\",\"username\":\"other\"}")).andExpect(status().isBadRequest());
        assertEquals(before,db.queryForObject("SELECT password_hash FROM users WHERE username=?",String.class,alice));mvc.perform(get("/api/v1/me").session(a.session())).andExpect(status().isOk());
    }
}
