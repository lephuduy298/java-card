package vn.transport.backend;

import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.transport.backend.issuance.*;
import vn.transport.backend.notifications.CardUsageEvents;
import vn.transport.backend.wallet.TopUpService;
import vn.transport.backend.travel.TravelService;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Transactional
class CardUsageEventsIntegrationTest {
    @Autowired JdbcTemplate db;@Autowired IssuanceService issuance;@Autowired TopUpService topUps;@Autowired TravelService travel;@Autowired CardUsageEvents events;@Autowired MockMvc mvc;@Autowired PlatformTransactionManager manager;
    private final String terminal="EVENTS-COUNTER",admin="events_admin",alice="events_alice",bob="events_bob";
    private long aliceId,bobId;private String handle,cardId;
    @BeforeEach void setup(){
        assertEquals("transport_admin_test",db.queryForObject("SELECT DATABASE()",String.class));aliceId=account(alice);bobId=account(bob);
        db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Events test','QUAY_DICH_VU',?)",terminal,TerminalBootstrap.hash("e".repeat(64)));
        var c=issuance.reserve(UUID.randomUUID(),"Card events",LocalDate.of(2000,1,1),0,admin,terminal);issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),0),admin,terminal);handle=c.cardHandle();cardId=c.id();
        db.update("INSERT INTO user_cards(user_id,card_handle,linked_by) VALUES(?,?,?)",aliceId,handle,admin);
    }
    long account(String name){db.update("INSERT INTO users(username,display_name,password_hash) VALUES(?,?,'test-only-unused-hash')",name,name);long id=db.queryForObject("SELECT id FROM users WHERE username=?",Long.class,name);db.update("INSERT INTO user_roles VALUES(?,'USER')",id);return id;}
    Authentication auth(String name){return new UsernamePasswordAuthenticationToken(name,null,List.of(new SimpleGrantedAuthority("ROLE_USER")));}
    TopUpService.Intent reserve(){return topUps.reserve(new TopUpService.Request(UUID.randomUUID(),handle,0,0L,100000L),admin,terminal,true);}
    void confirm(TopUpService.Intent o){topUps.confirm(o.id(),new TopUpService.Receipt(o.id(),handle,1,100000L,0L,100000L,"SUCCESS"),admin,terminal,true);}
    @Test void firstSubscriptionEstablishesABaselineWithoutReplayingHistory(){
        confirm(reserve());var feed=events.after(auth(alice),null,null,50);
        assertTrue(feed.reset());assertTrue(feed.items().isEmpty());assertEquals(1,feed.cursor());assertEquals(cardId,feed.cardId());assertEquals(aliceId,feed.accountId());
    }
    @Test void confirmationCreatesOneEventAndReceiptReplayDoesNotDuplicateIt(){
        var o=reserve();assertTrue(events.after(auth(alice),UUID.fromString(cardId),0,50).items().isEmpty());confirm(o);confirm(o);
        var feed=events.after(auth(alice),UUID.fromString(cardId),0,50);assertEquals(1,feed.items().size());var event=feed.items().getFirst();
        assertEquals(o.id(),event.requestId());assertEquals("TOP_UP",event.kind());assertEquals(100000,event.balanceAfter());assertEquals(1,feed.cursor());assertFalse(feed.hasMore());
        assertTrue(events.after(auth(alice),UUID.fromString(cardId),feed.cursor(),50).items().isEmpty());
    }
    private String busTerminal(){String id="EVENTS-BUS";db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Events bus','TRAM_XE_BUYT',?)",id,TerminalBootstrap.hash("f".repeat(64)));return id;}
    @Test void failedPassPurchaseNotifiesButTheTripWalletConsentPromptDoesNot(){
        confirm(reserve());LocalDate today=LocalDate.now();UUID id=UUID.randomUUID();
        var req=new TravelService.Request(id,handle,1,100000L,"RENEW",1,0,today,true,false);
        travel.reserveSelfService(req,admin,terminal,true);
        var rejected=new TravelService.Receipt(id,handle,2,"RENEW",1,0,today,true,200000L,100000L,100000L,"REJECTED","INSUFFICIENT",0,null,null);
        travel.confirm(id,rejected,admin,terminal,true);travel.confirm(id,rejected,admin,terminal,true);
        var feed=events.after(auth(alice),UUID.fromString(cardId),1,50);assertEquals(1,feed.items().size());assertEquals("REJECTED",feed.items().getFirst().status());assertEquals("INSUFFICIENT",feed.items().getFirst().reason());
        String bus=busTerminal();UUID trip=UUID.randomUUID();var tripRequest=new TravelService.Request(trip,handle,2,100000L,"TRIP",1,1,today,false,false);travel.reserveSelfService(tripRequest,admin,bus,true);
        travel.confirm(trip,new TravelService.Receipt(trip,handle,3,"TRIP",1,1,today,false,0L,100000L,100000L,"REJECTED","NO_PASS",0,null,null),admin,bus,true);
        var waiting=events.after(auth(alice),UUID.fromString(cardId),2,50);assertTrue(waiting.items().isEmpty());assertFalse(waiting.hasMore());assertEquals(2,waiting.cursor());
        assertEquals("REJECTED",travel.owned(trip,admin,bus,true).status());assertEquals(3,topUps.snapshot(handle).counter());
        UUID payment=UUID.randomUUID();travel.reserveSelfService(new TravelService.Request(payment,handle,3,100000L,"TRIP",1,1,today,true,false),admin,bus,true);
        var paid=new TravelService.Receipt(payment,handle,4,"TRIP",1,1,today,true,8000L,100000L,92000L,"SUCCESS","OK",0,null,null);
        travel.confirm(payment,paid,admin,bus,true);travel.confirm(payment,paid,admin,bus,true);
        var result=events.after(auth(alice),UUID.fromString(cardId),2,50);assertEquals(1,result.items().size());assertEquals("SUCCESS",result.items().getFirst().status());assertEquals(8000,result.items().getFirst().amount());assertEquals(92000,result.items().getFirst().balanceAfter());assertEquals(4,result.cursor());assertFalse(result.hasMore());
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"NO_PASS","EXPIRED","WRONG_ROUTE","NOT_YET_VALID"})
    void allPassConsentReasonsStaySilentButAnActualInsufficientWalletPaymentNotifies(String reason){
        String bus=busTerminal();LocalDate today=LocalDate.now();int scope=reason.equals("NO_PASS")?0:reason.equals("WRONG_ROUTE")?2:1;
        LocalDate start=scope==0?null:reason.equals("EXPIRED")?today.minusDays(30):reason.equals("NOT_YET_VALID")?today.plusDays(1):today;
        LocalDate end=start==null?null:start.plusDays(29);
        db.update("INSERT INTO card_wallets(card_handle,counter,balance,pass_scope,pass_start,pass_end) VALUES(?,1,0,?,?,?)",handle,scope,start,end);
        UUID prompt=UUID.randomUUID();travel.reserveSelfService(new TravelService.Request(prompt,handle,1,0L,"TRIP",1,1,today,false,false),admin,bus,true);
        travel.confirm(prompt,new TravelService.Receipt(prompt,handle,2,"TRIP",1,1,today,false,0L,0L,0L,"REJECTED",reason,scope,start,end),admin,bus,true);
        assertTrue(events.after(auth(alice),UUID.fromString(cardId),0,50).items().isEmpty());assertEquals(2,topUps.snapshot(handle).counter());
        UUID payment=UUID.randomUUID();travel.reserveSelfService(new TravelService.Request(payment,handle,2,0L,"TRIP",1,1,today,true,false),admin,bus,true);
        travel.confirm(payment,new TravelService.Receipt(payment,handle,3,"TRIP",1,1,today,true,8000L,0L,0L,"REJECTED","INSUFFICIENT",scope,start,end),admin,bus,true);
        var feed=events.after(auth(alice),UUID.fromString(cardId),0,50);assertEquals(1,feed.items().size());assertEquals("INSUFFICIENT",feed.items().getFirst().reason());assertEquals(3,feed.cursor());assertFalse(feed.hasMore());
    }
    @Test void successfulTripUsingAMonthlyPassStillNotifiesWithoutDebitingWallet(){
        confirm(reserve());LocalDate today=LocalDate.now(),end=today.plusDays(29);String bus=busTerminal();
        db.update("UPDATE card_wallets SET pass_scope=1,pass_start=?,pass_end=? WHERE card_handle=?",today,end,handle);
        UUID id=UUID.randomUUID();travel.reserveSelfService(new TravelService.Request(id,handle,1,100000L,"TRIP",1,2,today,false,false),admin,bus,true);
        travel.confirm(id,new TravelService.Receipt(id,handle,2,"TRIP",1,2,today,false,0L,100000L,100000L,"SUCCESS","OK",1,today,end),admin,bus,true);
        var event=events.after(auth(alice),UUID.fromString(cardId),1,50).items().getFirst();assertEquals("SUCCESS",event.status());assertEquals(0,event.amount());assertEquals(100000,event.balanceAfter());assertEquals(2,event.station());
    }
    @Test void feedPagesByCardCounterAndNeverDropsALaterPage(){
        for(int n=1;n<=3;n++)CardUsageEvents.record(db,handle,n,"TRIP",UUID.randomUUID(),"SUCCESS",0,100000,1,1,"CARD","OK");
        var first=events.after(auth(alice),UUID.fromString(cardId),0,2);assertEquals(List.of(1,2),first.items().stream().map(CardUsageEvents.Item::counter).toList());assertTrue(first.hasMore());
        var last=events.after(auth(alice),UUID.fromString(cardId),first.cursor(),2);assertEquals(3,last.cursor());assertEquals(1,last.items().size());assertFalse(last.hasMore());
    }
    @Test void anotherAccountAndANewCardOwnerCannotReadPreviousOwnersEvents(){
        confirm(reserve());assertNull(events.after(auth(bob),UUID.fromString(cardId),0,50).cardId());
        db.update("DELETE FROM user_cards WHERE user_id=?",aliceId);db.update("INSERT INTO user_cards(user_id,card_handle,linked_by) VALUES(?,?,?)",bobId,handle,admin);
        assertTrue(events.after(auth(alice),UUID.fromString(cardId),0,50).items().isEmpty());assertTrue(events.after(auth(bob),UUID.fromString(cardId),0,50).items().isEmpty());
    }
    @Test void cardChangeAndInvalidCursorResetWithoutExposingAnotherCard(){
        confirm(reserve());var reset=events.after(auth(alice),UUID.randomUUID(),0,50);assertTrue(reset.reset());assertEquals(cardId,reset.cardId());assertTrue(reset.items().isEmpty());
        assertTrue(events.after(auth(alice),UUID.fromString(cardId),300,50).reset());assertThrows(IssuanceFailure.class,()->events.after(auth(alice),UUID.fromString(cardId),-1,50));
    }
    @Test void rollbackOfFinancialConfirmationAlsoRollsBackTheEvent(){
        var o=reserve();var nested=new TransactionTemplate(manager);nested.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
        assertThrows(IllegalStateException.class,()->nested.execute(status->{confirm(o);throw new IllegalStateException("Simulated transaction rollback");}));
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM card_usage_events WHERE card_handle=?",Integer.class,handle));assertEquals("PENDING",topUps.owned(o.id(),admin,terminal,true).status());
    }
    @Test void endpointIsUserOnlyPrivateAndCannotBeWrittenByPassengers()throws Exception{
        mvc.perform(get("/api/v1/customer/card-events")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/customer/card-events").with(user(admin).roles("ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/customer/card-events").with(user(alice).roles("USER"))).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("items").isEmpty()).andExpect(jsonPath("accountId").value(aliceId));
        mvc.perform(get("/api/v1/customer/card-events").param("after","-1").with(user(alice).roles("USER"))).andExpect(status().isBadRequest());
    }
}
