package vn.transport.backend;

import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.issuance.*;
import vn.transport.backend.maintenance.*;
import vn.transport.backend.security.storage.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"app.top-up.key-file=target/encrypted-test-authority.key","app.login.max-attempts=100"})
@org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
@ActiveProfiles("encrypted") @Transactional
class EncryptedMysqlIntegrationTest {
    private static final Path KEY=Path.of("target/encrypted-integration.keys").toAbsolutePath();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry)throws Exception{
        if(!Files.exists(KEY))DatabaseKeyRing.createNew(KEY);
        registry.add("app.storage.key-file",()->KEY.toString());
    }
    @Autowired JdbcTemplate db;
    @Autowired IssuanceService issuance;
    @Autowired MaintenanceService maintenance;
    @Autowired RequestPhotoStore photos;
    @Autowired StoredFields fields;
    @Autowired vn.transport.backend.identity.PassengerAccounts accounts;
    @Autowired vn.transport.backend.identity.UserStore users;
    @Autowired vn.transport.backend.wallet.TopUpService wallets;
    @Autowired vn.transport.backend.travel.TravelService travel;
    @Autowired vn.transport.backend.pricing.PricingService pricing;
    @Autowired vn.transport.backend.management.W2Service reports;
    @Autowired vn.transport.backend.identity.CustomerWorkspaceController workspace;
    @Autowired CardPinStatusService pinStatus;
    private static final String TERMINAL="CRYPTO-TEST-COUNTER",ACTOR="crypto_test_actor";
    @BeforeEach void setup(){
        assertEquals("transport_crypto_test",db.queryForObject("SELECT DATABASE()",String.class));
        db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Crypto test','QUAY_DICH_VU',?) ON DUPLICATE KEY UPDATE enabled=1",TERMINAL,TerminalBootstrap.hash("test-only"));
    }
    private IssuanceService.Card card(String name){
        var c=issuance.reserve(UUID.randomUUID(),name,LocalDate.of(2000,2,29),2,ACTOR,TERMINAL,"0912345678",false);
        return issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),c.priorityCode(),c.phoneNumber()),ACTOR,TERMINAL);
    }
    private void ciphertext(String table,String where,Object id,String... columns){
        var row=db.queryForMap("SELECT * FROM "+table+" WHERE "+where+"=?",id);
        for(String column:columns)assertTrue(row.get(column)!=null&&row.get(column).toString().startsWith("tdb1:"),table+"."+column+" must be ciphertext");
    }
    @Test void encryptedAccountsAlsoEnforceFiveMinuteActivationValidity(){
        var c=card("Five minute encrypted activation");accounts.enroll(c.cardHandle(),ACTOR);var before=java.time.Instant.now();var code=accounts.issueCode(c.cardHandle(),"ACTIVATE",ACTOR);assertFalse(code.expiresAt().isBefore(before.plusSeconds(300)));assertFalse(code.expiresAt().isAfter(java.time.Instant.now().plusSeconds(300)));
        db.update("UPDATE account_codes SET created_at=DATE_SUB(CURRENT_TIMESTAMP(6),INTERVAL 6 MINUTE),expires_at=DATE_ADD(CURRENT_TIMESTAMP(6),INTERVAL 1 DAY) WHERE code_hash=?",TerminalBootstrap.hash(code.code()));
        assertEquals("INVALID_ACCOUNT_CODE",assertThrows(IssuanceFailure.class,()->accounts.redeem(c.phoneNumber(),code.code(),"12345678","12345678","ACTIVATE","encrypted-activation-ttl")).code);
    }
    @Test void realMysqlPersistsEncryptedIssuanceAndProfile(){
        var c=card("Nguyễn Ánh Crypto");assertEquals("Nguyễn Ánh Crypto",c.fullName());assertEquals("0912345678",maintenance.snapshot(c.cardHandle()).phoneNumber());
        ciphertext("card_issuances","id",c.id(),"full_name","birth_date","priority_code","phone_number","card_code_value");
        ciphertext("card_profiles","card_handle",c.cardHandle(),"full_name","birth_date","priority_code","phone_number");
        assertEquals(fields.lookup("card_code",c.cardCode()),db.queryForObject("SELECT card_code FROM card_issuances WHERE id=?",String.class,c.id()));
        assertEquals(fields.lookup("phone",c.phoneNumber()),db.queryForObject("SELECT phone_lookup FROM card_profiles WHERE card_handle=?",String.class,c.cardHandle()));
    }
    @Test void encryptedDatabaseAlsoReturnsObservedPinLocksWithoutReadingProtectedProfileFields(){
        var c=card("PIN status encrypted");assertNull(pinStatus.read(c.cardHandle()).get("snapshot"));
        pinStatus.observe(c.cardHandle(),new CardPinStatusService.Observation(2,0),TERMINAL);
        var state=(CardPinStatusService.Snapshot)pinStatus.read(c.cardHandle()).get("snapshot");assertTrue(state.blocked());assertEquals(0,state.remainingAttempts());assertNotNull(state.observedAt());
        pinStatus.observe(c.cardHandle(),new CardPinStatusService.Observation(1,5),TERMINAL);
        assertTrue(((CardPinStatusService.Snapshot)pinStatus.read(c.cardHandle()).get("snapshot")).blocked());
        ciphertext("card_profiles","card_handle",c.cardHandle(),"full_name","birth_date","priority_code","phone_number");
    }
    @Test void profileUpdateEncryptsBothOperationAndSnapshot(){
        var c=card("Original Crypto");var id=UUID.randomUUID();
        var op=maintenance.reserve(new MaintenanceService.Request(id,c.cardHandle(),"PROFILE",1,"Hồ Sơ Đã Sửa",LocalDate.of(1999,1,2),2,null,null,c.phoneNumber()),ACTOR,TERMINAL,true,false);
        ciphertext("card_operations","id",id.toString(),"full_name","birth_date","priority_code","phone_number");
        maintenance.confirm(id,new MaintenanceService.Observation(id,c.cardHandle(),"PROFILE",2,0,op.fullName(),op.birthDate(),2,null,c.phoneNumber()),ACTOR,TERMINAL);
        assertEquals("Hồ Sơ Đã Sửa",maintenance.snapshot(c.cardHandle()).fullName());
        ciphertext("card_profiles","card_handle",c.cardHandle(),"full_name","birth_date","priority_code","phone_number");
    }
    @Test void photosAreReencryptedForTheirNewTableAndRow(){
        var c=card("Photo Crypto");byte[] jpeg={(byte)255,(byte)216,1,2,3};
        photos.saveIssuance(c.id(),jpeg);assertArrayEquals(jpeg,photos.issuance(c.id()));
        byte[] issuanceBytes=db.queryForObject("SELECT content FROM issuance_request_photos WHERE issuance_id=?",byte[].class,c.id());assertFalse(Arrays.equals(jpeg,issuanceBytes));
        var id=UUID.randomUUID();db.update("INSERT INTO card_operations(id,card_handle,kind,expected_revision,created_by,terminal_id) VALUES(?,?,'PHOTO',1,?,?)",id.toString(),c.cardHandle(),ACTOR,TERMINAL);
        photos.saveOperation(id,jpeg);photos.confirmOperation(id,c.cardHandle());
        byte[] operationBytes=db.queryForObject("SELECT content FROM operation_request_photos WHERE operation_id=?",byte[].class,id.toString());
        byte[] finalBytes=db.queryForObject("SELECT content FROM card_photos WHERE card_handle=?",byte[].class,c.cardHandle());
        assertFalse(Arrays.equals(operationBytes,finalBytes));assertArrayEquals(jpeg,photos.card(c.cardHandle(),c.id(),id.toString()));
        assertThrows(IllegalStateException.class,()->fields.readBytes("card_photos",c.cardHandle(),"content",operationBytes));
    }
    @Test void ownershipIsCheckedBeforeDecodingAProfile(){
        var c=card("Private Crypto");db.update("UPDATE card_issuances SET full_name='invalid-envelope' WHERE id=?",c.id());
        var denied=assertThrows(IssuanceFailure.class,()->issuance.detail(UUID.fromString(c.id()),"other_actor",false,false));assertEquals(403,denied.status);
        assertThrows(IllegalStateException.class,()->issuance.detail(UUID.fromString(c.id()),ACTOR,false,false));
    }
    @Test void encryptedSearchFiltersBeforePaginationAndPreservesVietnameseMatching(){
        var first=card("Đặng Ánh first");card("Other name");var last=card("Đặng Ánh last");
        db.update("INSERT INTO card_management(card_handle,status) VALUES(?,'LOST') ON DUPLICATE KEY UPDATE status='LOST'",last.cardHandle());
        for(var c:List.of(first,last))db.update("INSERT INTO card_pin_status(card_handle,remaining_attempts,terminal_id,locked) VALUES(?,0,?,TRUE)",c.cardHandle(),TERMINAL);
        var page=issuance.list(1,1,"dang anh","CONFIRMED",ACTOR,true,false);
        assertEquals(2,((Number)page.get("total")).intValue());assertEquals(1,((List<?>)page.get("items")).size());
        for(String status:List.of("LOCKED","LOST")){
            var filtered=issuance.list(0,1,"dang anh","CONFIRMED",ACTOR,true,false,status);
            assertEquals(1,((Number)filtered.get("total")).intValue());
            var match=(IssuanceService.Card)((List<?>)filtered.get("items")).getFirst();assertEquals(status.equals("LOCKED")?first.id():last.id(),match.id());
        }
        assertEquals(Map.of(first.cardHandle(),"LOCKED",last.cardHandle(),"LOST"),CardPinStatusService.statuses(db,List.of(first.cardHandle(),last.cardHandle())));
    }
    @Test void passengerAccountUsesEncryptedIdentityAndStableLookup(){
        var c=card("Encrypted Passenger");var status=accounts.enroll(c.cardHandle(),ACTOR);
        assertEquals(c.phoneNumber(),status.username());
        var user=users.viewById(status.userId());assertEquals("Encrypted Passenger",user.displayName());
        ciphertext("users","id",status.userId(),"display_name","phone_number","login_value");
        assertNotEquals(c.phoneNumber(),db.queryForObject("SELECT username FROM users WHERE id=?",String.class,status.userId()));
        assertEquals(fields.lookup("phone",c.phoneNumber()),db.queryForObject("SELECT phone_number FROM account_phone_claims WHERE user_id=?",String.class,status.userId()));
        var issued=accounts.issueCode(c.cardHandle(),"ACTIVATE",ACTOR);
        accounts.redeem("+84912345678",issued.code(),"12345678","12345678","ACTIVATE","test-address");
        assertTrue(users.loadUserByUsername(c.phoneNumber()).isEnabled());
    }
    @Test void topUpAndSnapshotMoneyAreEncryptedButReceiptsStayCorrect(){
        var c=card("Encrypted Wallet");var id=UUID.randomUUID();
        wallets.reserve(new vn.transport.backend.wallet.TopUpService.Request(id,c.cardHandle(),0,0L,1000000L),ACTOR,TERMINAL,true);
        ciphertext("top_up_intents","id",id.toString(),"amount","balance_before");
        var receipt=new vn.transport.backend.wallet.TopUpService.Receipt(id,c.cardHandle(),1,1000000L,0L,1000000L,"SUCCESS");
        wallets.confirm(id,receipt,ACTOR,TERMINAL,true);wallets.confirm(id,receipt,ACTOR,TERMINAL,true);
        assertEquals(1000000L,wallets.snapshot(c.cardHandle()).balance());
        ciphertext("card_wallets","card_handle",c.cardHandle(),"balance");
        ciphertext("top_up_intents","id",id.toString(),"amount","balance_before","balance_after");
    }
    @Test void monthlyPassAndReportsUseDecodedValuesWithoutStoringClearMoney(){
        var c=card("Encrypted Travel");var top=UUID.randomUUID();
        wallets.reserve(new vn.transport.backend.wallet.TopUpService.Request(top,c.cardHandle(),0,0L,1000000L),ACTOR,TERMINAL,true);
        wallets.confirm(top,new vn.transport.backend.wallet.TopUpService.Receipt(top,c.cardHandle(),1,1000000L,0L,1000000L,"SUCCESS"),ACTOR,TERMINAL,true);
        var day=LocalDate.of(2026,12,25);var id=UUID.randomUUID();
        var quote=vn.transport.backend.pricing.PricingService.quote(pricing.current(),"RENEW",1,2);assertEquals(120000L,quote.payable());
        travel.reserveSelfService(new vn.transport.backend.travel.TravelService.Request(id,c.cardHandle(),1,1000000L,"RENEW",1,0,day,true,false,true,day,quote),ACTOR,TERMINAL,true);
        ciphertext("travel_intents","id",id.toString(),"fee","balance_before","predicted_charge","predicted_balance","predicted_pass_bookings","pricing_quote");
        var passes=List.of(new vn.transport.backend.travel.TravelPolicy.Pass(1,day,day.plusDays(29)));
        var receipt=new vn.transport.backend.travel.TravelService.Receipt(id,c.cardHandle(),2,"RENEW",1,0,day,true,120000L,1000000L,880000L,"SUCCESS","OK",1,day,day.plusDays(29),passes,day,quote);
        travel.confirm(id,receipt,ACTOR,TERMINAL,true);travel.confirm(id,receipt,ACTOR,TERMINAL,true);
        assertEquals(880000L,wallets.snapshot(c.cardHandle()).balance());assertEquals(passes,travel.snapshot(c.cardHandle()).passes());
        ciphertext("card_wallets","card_handle",c.cardHandle(),"balance","pass_scope","pass_start","pass_end","pass_bookings");
        var auth=org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(ACTOR,"",List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN")));
        var summary=reports.summary(Map.of(),auth);assertEquals(1000000L,((Number)summary.get("topUpTotal")).longValue());assertEquals(120000L,((Number)summary.get("passFeeTotal")).longValue());
        var transactions=reports.transactions(Map.of("q",c.cardCode()),0,20,auth);assertEquals(2,((Number)transactions.get("total")).intValue());
        String csv=reports.export(Map.of("q",c.cardCode()),auth);assertTrue(csv.contains(c.cardCode()));assertTrue(csv.contains("120000"));assertFalse(csv.contains("tdb1:"));
    }
    @Test void unauthorizedTopUpDoesNotAttemptToDecodeACorruptReceipt(){
        var c=card("Scope Wallet");var id=UUID.randomUUID();wallets.reserve(new vn.transport.backend.wallet.TopUpService.Request(id,c.cardHandle(),0,0L,10L),ACTOR,TERMINAL,false);
        db.update("UPDATE top_up_intents SET amount='invalid-envelope' WHERE id=?",id.toString());
        var error=assertThrows(IssuanceFailure.class,()->wallets.owned(id,"other_actor",TERMINAL,false));assertEquals(403,error.status);
    }
    @Test void issuanceRetryAndClaimRejectForeignOwnersBeforeDecrypting(){
        var c=card("Private retry");db.update("UPDATE card_issuances SET full_name='invalid-envelope' WHERE id=?",c.id());
        var client=UUID.fromString(c.clientRequestId());
        assertEquals(403,assertThrows(IssuanceFailure.class,()->issuance.byClient(client,"other_actor",TERMINAL)).status);
        assertEquals(403,assertThrows(IssuanceFailure.class,()->issuance.claim(UUID.fromString(c.id()),"other_actor",TERMINAL)).status);
        assertEquals(403,assertThrows(IssuanceFailure.class,()->issuance.discardWeb(client,"other_actor")).status);
        assertEquals(403,assertThrows(IssuanceFailure.class,()->issuance.reserve(client,c.fullName(),c.birthDate(),c.priorityCode(),"other_actor",TERMINAL,c.phoneNumber(),false)).status);
    }
    @Test void operationClaimRejectsForeignOwnersBeforeDecrypting(){
        var c=card("Private operation");var id=UUID.randomUUID();
        maintenance.reserve(new MaintenanceService.Request(id,c.cardHandle(),"PROFILE",1,"Changed",c.birthDate(),2,null,null,c.phoneNumber()),ACTOR,TERMINAL,true,false);
        db.update("UPDATE card_operations SET full_name='invalid-envelope' WHERE id=?",id.toString());
        assertEquals(403,assertThrows(IssuanceFailure.class,()->maintenance.claim(id,"other_actor",TERMINAL,true)).status);
        assertEquals(403,assertThrows(IssuanceFailure.class,()->maintenance.owned(id,"other_actor",TERMINAL)).status);
    }
    @Test void phoneLoginNormalizationAndOpaqueActorAreSeparate(){
        var c=card("Canonical login");accounts.enroll(c.cardHandle(),ACTOR);
        var code=accounts.issueCode(c.cardHandle(),"ACTIVATE",ACTOR);accounts.redeem(c.phoneNumber(),code.code(),"12345678","12345678","ACTIVATE","canonical-login");
        var local=users.loadUserByUsername(c.phoneNumber());
        assertEquals(local.getUsername(),users.loadUserByUsername("+84 912-345-678").getUsername());
        assertEquals(local.getUsername(),users.loadUserByUsername("0912.345.678").getUsername());
        assertThrows(org.springframework.security.core.userdetails.UsernameNotFoundException.class,()->users.loadUserByUsername(local.getUsername()));
    }
    @Test @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentPhoneClaimsHaveExactlyOneOwner()throws Exception{
        String phone="09"+String.format("%08d",new java.security.SecureRandom().nextInt(100000000));
        var cards=new ArrayList<IssuanceService.Card>();
        long auditStart=db.queryForObject("SELECT COALESCE(MAX(id),0) FROM audit_logs",Long.class);
        try{
            for(int i=0;i<2;i++){
                var c=issuance.reserve(UUID.randomUUID(),"Concurrent encrypted phone "+i,LocalDate.of(2000,1,1),0,ACTOR,TERMINAL,phone,false);
                cards.add(c);issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),0,phone),ACTOR,TERMINAL);
            }
            var start=new java.util.concurrent.CountDownLatch(1);
            try(var executor=java.util.concurrent.Executors.newFixedThreadPool(2)){
                var calls=new ArrayList<java.util.concurrent.Future<Boolean>>();
                for(var c:cards)calls.add(executor.submit(()->{start.await();try{accounts.enroll(c.cardHandle(),ACTOR);return true;}catch(IssuanceFailure conflict){assertEquals(409,conflict.status);return false;}}));
                start.countDown();int success=0;for(var call:calls)if(call.get(15,java.util.concurrent.TimeUnit.SECONDS))success++;
                assertEquals(1,success);
            }
            assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM users WHERE phone_lookup=?",Integer.class,fields.lookup("phone",phone)));
            assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM account_phone_claims WHERE phone_number=? AND user_id IS NOT NULL",Integer.class,fields.lookup("phone",phone)));
        }finally{
            var identities=db.queryForList("SELECT id FROM users WHERE phone_lookup=?",Long.class,fields.lookup("phone",phone));
            db.update("DELETE FROM account_phone_claims WHERE phone_number=?",fields.lookup("phone",phone));
            for(var c:cards){db.update("DELETE FROM user_cards WHERE card_handle=?",c.cardHandle());db.update("DELETE FROM card_profiles WHERE card_handle=?",c.cardHandle());db.update("DELETE FROM card_issuances WHERE id=?",c.id());}
            for(long id:identities){db.update("DELETE FROM user_roles WHERE user_id=?",id);db.update("DELETE FROM users WHERE id=?",id);}
            db.update("DELETE FROM audit_logs WHERE id>? AND actor=?",auditStart,ACTOR);
        }
    }
    @Test void phoneChangeReencryptsEveryCopyAndRevokesTheOldLogin(){
        var c=card("Change Phone");var account=accounts.enroll(c.cardHandle(),ACTOR);
        var code=accounts.issueCode(c.cardHandle(),"ACTIVATE",ACTOR);accounts.redeem(c.phoneNumber(),code.code(),"12345678","12345678","ACTIVATE","phone-change");
        db.update("UPDATE card_issuances SET credit_key_version=1 WHERE card_handle=?",c.cardHandle());
        var id=UUID.randomUUID();var op=phoneChanges.prepare(c.cardHandle(),new vn.transport.backend.identity.PhoneChanges.Request(id,"0987654321","Verified new test number",true),ACTOR);
        maintenance.claim(id,ACTOR,TERMINAL,true);
        maintenance.confirmCounter(id,new MaintenanceService.Observation(id,c.cardHandle(),"PROFILE",2,0,op.fullName(),op.birthDate(),op.priorityCode(),null,"0987654321"),ACTOR,TERMINAL);
        assertEquals("0987654321",accounts.status(c.cardHandle()).username());assertEquals("0987654321",users.phone(account.userId()));
        assertThrows(org.springframework.security.core.userdetails.UsernameNotFoundException.class,()->users.loadUserByUsername(c.phoneNumber()));
        assertTrue(users.loadUserByUsername("0987654321").isEnabled());
        ciphertext("account_phone_changes","id",id.toString(),"old_phone","new_phone","reason");
        assertEquals(fields.lookup("phone","0987654321"),db.queryForObject("SELECT new_phone_lookup FROM account_phone_changes WHERE id=?",String.class,id.toString()));
        assertTrue(db.queryForObject("SELECT reason FROM audit_logs WHERE action='PHONE_CHANGED' AND target_id=?",String.class,c.cardHandle()).startsWith("tdb1:"));
    }
    @Test void reportsRespectVietnamDayBoundariesUnknownStatusAndPagination(){
        var c=card("Report day boundary");var before=UUID.randomUUID();var inside=UUID.randomUUID();var unknown=UUID.randomUUID();
        wallets.reserve(new vn.transport.backend.wallet.TopUpService.Request(before,c.cardHandle(),0,0L,100L),ACTOR,TERMINAL,true);
        wallets.confirm(before,new vn.transport.backend.wallet.TopUpService.Receipt(before,c.cardHandle(),1,100L,0L,100L,"SUCCESS"),ACTOR,TERMINAL,true);
        wallets.reserve(new vn.transport.backend.wallet.TopUpService.Request(inside,c.cardHandle(),1,100L,200L),ACTOR,TERMINAL,true);
        wallets.confirm(inside,new vn.transport.backend.wallet.TopUpService.Receipt(inside,c.cardHandle(),2,200L,100L,300L,"SUCCESS"),ACTOR,TERMINAL,true);
        wallets.reserve(new vn.transport.backend.wallet.TopUpService.Request(unknown,c.cardHandle(),2,300L,999L),ACTOR,TERMINAL,true);wallets.uncertain(unknown,ACTOR,TERMINAL,true);
        db.update("UPDATE top_up_intents SET created_at=? WHERE id=?",java.sql.Timestamp.from(java.time.Instant.parse("2026-12-24T16:59:59Z")),before.toString());
        db.update("UPDATE top_up_intents SET created_at=? WHERE id=?",java.sql.Timestamp.from(java.time.Instant.parse("2026-12-24T17:00:00Z")),inside.toString());
        db.update("UPDATE top_up_intents SET created_at=? WHERE id=?",java.sql.Timestamp.from(java.time.Instant.parse("2026-12-24T17:00:01Z")),unknown.toString());
        var filters=Map.of("from","2026-12-25","to","2026-12-25");var admin=auth(ACTOR,"ADMIN");var summary=reports.summary(filters,admin);
        assertEquals(200L,((Number)summary.get("topUpTotal")).longValue());assertEquals(1L,((Number)summary.get("pendingCount")).longValue());
        var first=reports.transactions(filters,0,1,admin);var second=reports.transactions(filters,1,1,admin);
        assertEquals(2,((Number)first.get("total")).intValue());assertNotEquals(first.get("items"),second.get("items"));
        String csv=reports.export(filters,admin);assertTrue(csv.contains(inside.toString()));assertTrue(csv.contains(unknown.toString()));assertFalse(csv.contains(before.toString()));assertFalse(csv.contains("tdb1:"));
        assertEquals(400,assertThrows(IssuanceFailure.class,()->reports.transactions(Map.of("q","x".repeat(121)),0,20,admin)).status);
    }
    @Test void reconciliationAndAuditReasonsAreEncryptedAndStillReadable(){
        var c=card("Reconciliation");var id=UUID.randomUUID();wallets.reserve(new vn.transport.backend.wallet.TopUpService.Request(id,c.cardHandle(),0,0L,123L),ACTOR,TERMINAL,true);
        var admin=auth(ACTOR,"ADMIN");var request=new vn.transport.backend.management.W2Service.ReconRequest("TOP_UP",id,"Kiểm tra biên nhận thử");
        var first=reports.request(request,admin);var replay=reports.request(request,admin);assertEquals(first.get("id"),replay.get("id"));assertEquals("Kiểm tra biên nhận thử",first.get("reason"));
        ciphertext("reconciliation_requests","operation_id",id.toString(),"reason");
        var audit=db.queryForMap("SELECT id,reason FROM audit_logs WHERE action='RECONCILIATION_REQUEST' AND target_id=?",id.toString());
        assertTrue(audit.get("reason").toString().startsWith("tdb1:"));assertEquals("Kiểm tra biên nhận thử",fields.readText("audit_logs",audit.get("id").toString(),"reason",audit.get("reason")));
    }
    @Autowired vn.transport.backend.identity.PhoneChanges phoneChanges;
    @Autowired org.springframework.test.web.servlet.MockMvc mvc;
    @Autowired com.fasterxml.jackson.databind.ObjectMapper json;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder passwords;
    @Autowired vn.transport.backend.wallet.CounterTopUpAuthority topUpAuthority;
    @Autowired vn.transport.backend.notifications.CardUsageEvents events;
    @Autowired vn.transport.backend.bridge.BridgeGrants grants;
    @Autowired vn.transport.backend.identity.CustomerService customer;
    @Autowired vn.transport.backend.identity.UserCardsController cardLinks;
    private org.springframework.security.core.Authentication auth(String actor,String role){return org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(actor,"",List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_"+role)));}
    @Test void adminPassRetryComparesDecryptedFeeAndStartInsteadOfCiphertext(){
        var c=card("Admin pass retry");long userId=users.create("crypto_pass_admin","Admin",passwords.encode("CryptoAdmin@123"),null,false);db.update("INSERT INTO user_roles(user_id,role_name) VALUES(?,'ADMIN')",userId);
        String actor=users.loginToken("crypto_pass_admin");var id=UUID.randomUUID();var day=LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        var quote=vn.transport.backend.pricing.PricingService.quote(pricing.current(),"RENEW",1,2);
        travel.reserveSelfService(new vn.transport.backend.travel.TravelService.Request(id,c.cardHandle(),0,0L,"RENEW",1,0,day,true,false,true,day,quote),actor,TERMINAL,true);
        var action=new vn.transport.backend.bridge.BridgeGrants.ActionSpec("PASS",1,day,false,(long)quote.payable());var session=new org.springframework.mock.web.MockHttpSession();
        assertNotNull(grants.mintAction(id,TERMINAL,c.cardHandle(),action,actor,session));
        assertNotNull(grants.mintAction(id,TERMINAL,c.cardHandle(),action,actor,session));
        assertThrows(IssuanceFailure.class,()->grants.mintAction(id,TERMINAL,c.cardHandle(),new vn.transport.backend.bridge.BridgeGrants.ActionSpec("PASS",1,day,false,(long)quote.payable()+1),actor,session));
    }
    @Test void pendingPassHistoryDecodesQuotedFeeWithItsOwnAad(){
        var c=card("Pending history");accounts.enroll(c.cardHandle(),ACTOR);var code=accounts.issueCode(c.cardHandle(),"ACTIVATE",ACTOR);accounts.redeem(c.phoneNumber(),code.code(),"12345678","12345678","ACTIVATE","pending-history");
        var id=UUID.randomUUID();var day=LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));var quote=vn.transport.backend.pricing.PricingService.quote(pricing.current(),"RENEW",1,2);
        travel.reserveSelfService(new vn.transport.backend.travel.TravelService.Request(id,c.cardHandle(),0,0L,"RENEW",1,0,day,true,false,true,day,quote),ACTOR,TERMINAL,true);
        var user=users.loadUserByUsername(c.phoneNumber());var auth=org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(user,"",user.getAuthorities());
        var history=customer.transactions(auth,0,20,"","","","");
        @SuppressWarnings("unchecked") var rows=(List<Map<String,Object>>)history.get("items");
        assertEquals(1,rows.size());assertEquals(120000L,rows.getFirst().get("amount"));assertEquals("PENDING",rows.getFirst().get("status"));assertNull(rows.getFirst().get("balanceAfter"));assertFalse(rows.getFirst().containsKey("amountField"));
    }
    @Test @SuppressWarnings("unchecked") void sharedWorkspaceUsesAccountIdsAndDecodedValuesForOwnedData(){
        var first=card("Đặng Ánh workspace");var second=card("Other workspace");
        long owner=users.create("workspace_crypto_user","Own account",passwords.encode("12345678"),null,false);
        db.update("INSERT INTO user_roles(user_id,role_name) VALUES(?,'USER')",owner);
        db.update("INSERT INTO user_cards(user_id,card_handle,linked_by) VALUES(?,?,?)",owner,first.cardHandle(),ACTOR);
        var principal=users.loadUserByUsername("workspace_crypto_user");
        var authentication=org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(principal,"",principal.getAuthorities());
        for(var c:List.of(first,second)){
            var id=UUID.randomUUID();wallets.reserve(new vn.transport.backend.wallet.TopUpService.Request(id,c.cardHandle(),0,0L,100000L),ACTOR,TERMINAL,true);
            wallets.confirm(id,new vn.transport.backend.wallet.TopUpService.Receipt(id,c.cardHandle(),1,100000L,0L,100000L,"SUCCESS"),ACTOR,TERMINAL,true);
        }
        var cards=(Map<String,Object>)workspace.cards(authentication,0,20,"dang anh","CONFIRMED");
        assertEquals(1,((Number)cards.get("total")).intValue());
        assertEquals(first.cardCode(),((List<Map<String,Object>>)cards.get("items")).getFirst().get("cardCode"));
        assertEquals(404,assertThrows(IssuanceFailure.class,()->workspace.card(UUID.fromString(second.id()),authentication)).status);
        assertEquals(404,assertThrows(IssuanceFailure.class,()->workspace.wallet(second.cardHandle(),authentication)).status);
        var history=reports.transactions(Map.of(),0,20,authentication);
        assertEquals(1,((Number)history.get("total")).intValue());
        var transaction=((List<Map<String,Object>>)history.get("items")).getFirst();
        assertEquals(first.cardCode(),transaction.get("cardCode"));assertEquals(100000L,((Number)transaction.get("amount")).longValue());assertFalse(transaction.containsKey("createdBy"));
        assertEquals(0,((Number)reports.transactions(Map.of("q",second.cardCode()),0,20,authentication).get("total")).intValue());
        var summary=reports.summary(Map.of(),authentication);assertEquals(1L,summary.get("confirmedCards"));assertEquals(100000L,summary.get("topUpTotal"));
        String csv=workspace.export(Map.of(),authentication).getBody();assertTrue(csv.contains(first.cardCode()));assertFalse(csv.contains(second.cardCode()));assertFalse(csv.contains("tdb1:"));
        db.update("DELETE FROM user_cards WHERE user_id=?",owner);
        assertEquals(0,((Number)reports.transactions(Map.of(),0,20,authentication).get("total")).intValue());
    }
    @Test void exactCardLookupAndLoginPreserveCaseInsensitiveBehavior(){
        var c=card("Case insensitive lookup");long id=users.create("Mixed.Case","Passenger",passwords.encode("12345678"),null,false);db.update("INSERT INTO user_roles(user_id,role_name) VALUES(?,'USER')",id);
        assertEquals(users.loadUserByUsername("mixed.case").getUsername(),users.loadUserByUsername("MIXED.CASE").getUsername());
        var linked=cardLinks.link(id,new vn.transport.backend.identity.UserCardsController.Link("  "+c.cardCode().toLowerCase(Locale.ROOT)+"  "),auth(ACTOR,"ADMIN"));
        assertEquals(c.cardHandle(),linked.card().cardHandle());assertEquals("Mixed.Case",linked.username());assertEquals(c.cardCode(),linked.card().cardCode());
    }
    @Test void realLoginUsesOpaqueActorButReturnsAuthorizedDisplayIdentity()throws Exception{
        long id=users.create("crypto_admin","Quản trị mã hóa",passwords.encode("CryptoAdmin@123"),null,false);db.update("INSERT INTO user_roles(user_id,role_name) VALUES(?,'ADMIN')",id);
        var response=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/auth/login").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()).contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("username","crypto_admin","password","CryptoAdmin@123")))).andReturn();
        assertEquals(200,response.getResponse().getStatus());var body=json.readTree(response.getResponse().getContentAsString());assertEquals("crypto_admin",body.path("username").asText());assertNotEquals("crypto_admin",body.path("actorId").asText());assertEquals("Quản trị mã hóa",body.path("displayName").asText());
        var session=(org.springframework.mock.web.MockHttpSession)response.getRequest().getSession(false);assertNotNull(session);
        assertEquals(200,mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/me").session(session)).andReturn().getResponse().getStatus());
    }
    @Test @SuppressWarnings("unchecked") void encryptedTripConsentIsOmittedFromPassengerHistoryAndNotifications(){
        var c=card("Encrypted station consent");accounts.enroll(c.cardHandle(),ACTOR);var code=accounts.issueCode(c.cardHandle(),"ACTIVATE",ACTOR);accounts.redeem(c.phoneNumber(),code.code(),"12345678","12345678","ACTIVATE","station-consent");
        var user=users.loadUserByUsername(c.phoneNumber());var authentication=org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(user,"",user.getAuthorities());
        var top=UUID.randomUUID();wallets.reserve(new vn.transport.backend.wallet.TopUpService.Request(top,c.cardHandle(),0,0L,100000L),ACTOR,TERMINAL,true);wallets.confirm(top,new vn.transport.backend.wallet.TopUpService.Receipt(top,c.cardHandle(),1,100000L,0L,100000L,"SUCCESS"),ACTOR,TERMINAL,true);
        String bus="CRYPTO-CONSENT-BUS";db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Consent bus','TRAM_XE_BUYT',?)",bus,TerminalBootstrap.hash("consent-test-only"));LocalDate day=LocalDate.now();
        UUID prompt=UUID.randomUUID();travel.reserveSelfService(new vn.transport.backend.travel.TravelService.Request(prompt,c.cardHandle(),1,100000L,"TRIP",1,1,day,false,false),ACTOR,bus,true);
        travel.confirm(prompt,new vn.transport.backend.travel.TravelService.Receipt(prompt,c.cardHandle(),2,"TRIP",1,1,day,false,0L,100000L,100000L,"REJECTED","NO_PASS",0,null,null),ACTOR,bus,true);
        assertTrue(events.after(authentication,UUID.fromString(c.id()),1,20).items().isEmpty());assertEquals(2,wallets.snapshot(c.cardHandle()).counter());
        var quote=vn.transport.backend.pricing.PricingService.quote(pricing.current(),"TRIP",1,c.priorityCode());long fare=quote.payable();
        UUID payment=UUID.randomUUID();travel.reserveSelfService(new vn.transport.backend.travel.TravelService.Request(payment,c.cardHandle(),2,100000L,"TRIP",1,1,day,true,false,true,null,quote),ACTOR,bus,true);
        var receipt=new vn.transport.backend.travel.TravelService.Receipt(payment,c.cardHandle(),3,"TRIP",1,1,day,true,fare,100000L,100000L-fare,"SUCCESS","OK",0,null,null,List.of(),null,quote);travel.confirm(payment,receipt,ACTOR,bus,true);travel.confirm(payment,receipt,ACTOR,bus,true);
        var feed=events.after(authentication,UUID.fromString(c.id()),1,20);assertEquals(1,feed.items().size());assertEquals("SUCCESS",feed.items().getFirst().status());assertEquals(fare,feed.items().getFirst().amount());assertEquals(100000L-fare,feed.items().getFirst().balanceAfter());assertEquals(3,feed.cursor());assertFalse(feed.hasMore());
        var history=customer.transactions(authentication,0,1,"TRIP","","","");assertEquals(1L,((Number)history.get("total")).longValue());var rows=(List<Map<String,Object>>)history.get("items");assertEquals(1,rows.size());assertEquals(payment.toString(),rows.getFirst().get("id"));assertEquals(fare,((Number)rows.getFirst().get("amount")).longValue());
        assertTrue(((List<?>)customer.transactions(authentication,1,1,"TRIP","","","").get("items")).isEmpty());assertEquals(0L,((Number)customer.transactions(authentication,0,20,"TRIP","REJECTED","","").get("total")).longValue());
        assertEquals(404,assertThrows(IssuanceFailure.class,()->customer.transaction(authentication,"TRIP",prompt)).status);assertEquals(2,db.queryForObject("SELECT COUNT(*) FROM travel_intents WHERE card_handle=?",Integer.class,c.cardHandle()));
        ciphertext("card_usage_events","request_id",payment.toString(),"amount","balance_after","reason");
    }
    @Test void authenticatedCounterCreditEncryptsAuthorityPayloadReceiptAndUsageEvent()throws Exception{
        var c=issuance.reserve(UUID.randomUUID(),"Counter Crypto",LocalDate.of(2000,2,29),2,ACTOR,TERMINAL,"0912345678",false);
        // Independent JCA constructs the same public provisioning envelope as the card.
        var provision=topUpAuthority.publicKey(TERMINAL);byte[] key=new byte[16];new java.security.SecureRandom().nextBytes(key);
        var publicKey=java.security.KeyFactory.getInstance("RSA").generatePublic(new java.security.spec.RSAPublicKeySpec(new java.math.BigInteger(1,HexFormat.of().parseHex(provision.modulusHex())),java.math.BigInteger.valueOf(65537)));
        var issuanceId=UUID.fromString(c.id());byte[] message=java.nio.ByteBuffer.allocate(53).put(new byte[]{'T','K','E','Y',1}).put(HexFormat.of().parseHex(c.cardHandle())).putLong(issuanceId.getMostSignificantBits()).putLong(issuanceId.getLeastSignificantBits()).put(key).array();
        var rsa=javax.crypto.Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");rsa.init(javax.crypto.Cipher.ENCRYPT_MODE,publicKey);topUpAuthority.enroll(issuanceId,HexFormat.of().formatHex(rsa.doFinal(message)),ACTOR,TERMINAL);
        issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),c.priorityCode(),c.phoneNumber()),ACTOR,TERMINAL);
        var account=accounts.enroll(c.cardHandle(),ACTOR);var code=accounts.issueCode(c.cardHandle(),"ACTIVATE",ACTOR);accounts.redeem(c.phoneNumber(),code.code(),"12345678","12345678","ACTIVATE","counter-credit");
        var id=UUID.randomUUID();topUpAuthority.reserve(new vn.transport.backend.wallet.TopUpService.Request(id,c.cardHandle(),0,0L,100000L),ACTOR,TERMINAL,true,true);
        byte[] nonce=new byte[16];Arrays.fill(nonce,(byte)7);byte[] context=java.nio.ByteBuffer.allocate(24).put(new byte[]{1,1}).putShort((short)0).putInt(0).put(nonce).array();
        byte[] authorization=HexFormat.of().parseHex(topUpAuthority.authorize(id,HexFormat.of().formatHex(context),ACTOR,TERMINAL,true).payloadHex());
        byte[] receipt=java.nio.ByteBuffer.allocate(31).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)1).putInt(100000).putInt(0).putInt(100000).put((byte)1).array();
        byte[] body=Arrays.copyOf(authorization,80),signedBody=body.clone();signedBody[3]='R';byte[] signed=java.nio.ByteBuffer.allocate(112).put(signedBody).put(receipt).put((byte)0).array();byte[] proof=java.nio.ByteBuffer.allocate(127).put(receipt).put(body).put(vn.transport.backend.wallet.AesCmac.compute(key,signed)).array();
        topUpAuthority.confirm(id,HexFormat.of().formatHex(proof),ACTOR,TERMINAL,true);topUpAuthority.confirm(id,HexFormat.of().formatHex(proof),ACTOR,TERMINAL,true);
        byte[] stored=db.queryForObject("SELECT card_proof FROM top_up_intents WHERE id=?",byte[].class,id.toString());assertFalse(Arrays.equals(proof,stored));assertArrayEquals(proof,fields.readBytes("top_up_intents",id.toString(),"card_proof",stored));
        ciphertext("card_usage_events","request_id",id.toString(),"amount","balance_after","reason");
        var user=users.loadUserByUsername(c.phoneNumber());var authentication=org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(user,"",user.getAuthorities());
        var feed=events.after(authentication,UUID.fromString(c.id()),0,20);assertEquals(c.cardCode(),feed.cardCode());assertEquals(1,feed.items().size());assertEquals(100000L,feed.items().getFirst().amount());
        Arrays.fill(key,(byte)0);Arrays.fill(message,(byte)0);
    }
}
