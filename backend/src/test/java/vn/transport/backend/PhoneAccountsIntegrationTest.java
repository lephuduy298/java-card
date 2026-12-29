package vn.transport.backend;

import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Cipher;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.identity.*;
import vn.transport.backend.issuance.*;
import vn.transport.backend.maintenance.MaintenanceService;
import vn.transport.backend.wallet.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Transactional
class PhoneAccountsIntegrationTest {
    @Autowired JdbcTemplate db;@Autowired PassengerAccounts accounts;@Autowired PhoneChanges changes;
    @Autowired IssuanceService issuance;@Autowired MaintenanceService maintenance;@Autowired CardAttempts attempts;
    @Autowired UserStore users;@Autowired PasswordEncoder encoder;@Autowired CounterTopUpAuthority keys;
    @Autowired MockMvc mvc;@Autowired ObjectMapper json;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;
    static final String ACTOR="phone_admin",TERMINAL="PHONE-ACCOUNT-TEST",KEY="b".repeat(64),PASSWORD="Passenger-password-2026",NEXT="Replacement-password-2026";
    static final AtomicInteger numbers=new AtomicInteger(12345000);
    static String phone(){return "09"+numbers.incrementAndGet();}
    @BeforeEach void setup(){assertEquals("transport_admin_test",db.queryForObject("SELECT DATABASE()",String.class));db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Phone account test','QUAY_DICH_VU',?)",TERMINAL,TerminalBootstrap.hash(KEY));}
    IssuanceService.Card reserve(String phone,boolean requested){return issuance.reserve(UUID.randomUUID(),"Phone passenger",LocalDate.of(2000,1,1),0,ACTOR,TERMINAL,phone,requested);}
    IssuanceService.Card confirm(IssuanceService.Card card){return issuance.confirm(UUID.fromString(card.id()),new IssuanceService.Confirmation(2,1,card.cardHandle(),card.cardCode(),card.fullName(),card.birthDate(),0,card.phoneNumber()),ACTOR,TERMINAL);}
    IssuanceService.Card card(String phone){return confirm(reserve(phone,false));}
    PassengerAccounts.Status active(String handle){var user=accounts.enroll(handle,ACTOR);var code=accounts.issueCode(handle,"ACTIVATE",ACTOR);accounts.redeem(user.phoneNumber(),code.code(),PASSWORD,PASSWORD,"ACTIVATE","test-"+user.userId());return accounts.status(handle);}
    void confirmChange(MaintenanceService.Operation operation){maintenance.confirmCounter(operation.id(),new MaintenanceService.Observation(operation.id(),operation.cardHandle(),"PROFILE",operation.expectedRevision()+1,0,operation.fullName(),operation.birthDate(),operation.priorityCode(),null,operation.phoneNumber()),ACTOR,TERMINAL);}
    MaintenanceService.Operation change(String handle,String phone){db.update("UPDATE card_issuances SET credit_key_version=1 WHERE card_handle=?",handle);var o=changes.prepare(handle,new PhoneChanges.Request(UUID.randomUUID(),phone,"Customer changed SIM",false),ACTOR);return maintenance.claim(o.id(),ACTOR,TERMINAL,true);}
    @Test void activationCodesExpireAfterFiveMinutesAndReturnTheStoredDeadline(){
        var c=card(phone());var account=accounts.enroll(c.cardHandle(),ACTOR);Instant before=Instant.now();var code=accounts.issueCode(c.cardHandle(),"ACTIVATE",ACTOR);Instant after=Instant.now();
        assertFalse(code.expiresAt().isBefore(before.plusSeconds(300)));assertFalse(code.expiresAt().isAfter(after.plusSeconds(300)));
        Instant stored=db.queryForObject("SELECT expires_at FROM account_codes WHERE user_id=? AND consumed_at IS NULL",java.sql.Timestamp.class,account.userId()).toInstant();assertTrue(Math.abs(Duration.between(code.expiresAt(),stored).toNanos())<1000);
    }
    @Test void activationAgeLimitAlsoRejectsOlderLongLivedCodesAndRecoveryKeepsItsOwnLifetime(){
        var c=card(phone());var account=accounts.enroll(c.cardHandle(),ACTOR);var old=accounts.issueCode(c.cardHandle(),"ACTIVATE",ACTOR);
        db.update("UPDATE account_codes SET created_at=DATE_SUB(CURRENT_TIMESTAMP(6),INTERVAL 6 MINUTE),expires_at=DATE_ADD(CURRENT_TIMESTAMP(6),INTERVAL 1 DAY) WHERE user_id=?",account.userId());
        assertEquals("INVALID_ACCOUNT_CODE",assertThrows(IssuanceFailure.class,()->accounts.redeem(c.phoneNumber(),old.code(),PASSWORD,PASSWORD,"ACTIVATE","ttl-old")).code);assertEquals("PENDING_ACTIVATION",accounts.status(c.cardHandle()).state());
        var fresh=accounts.issueCode(c.cardHandle(),"ACTIVATE",ACTOR);accounts.redeem(c.phoneNumber(),fresh.code(),PASSWORD,PASSWORD,"ACTIVATE","ttl-fresh");
        Instant before=Instant.now();var reset=accounts.issueCode(c.cardHandle(),"RESET",ACTOR);Instant after=Instant.now();assertFalse(reset.expiresAt().isBefore(before.plus(Duration.ofHours(24))));assertFalse(reset.expiresAt().isAfter(after.plus(Duration.ofHours(24))));
        db.update("UPDATE account_codes SET created_at=DATE_SUB(CURRENT_TIMESTAMP(6),INTERVAL 6 MINUTE) WHERE user_id=? AND consumed_at IS NULL",account.userId());accounts.redeem(c.phoneNumber(),reset.code(),NEXT,NEXT,"RESET","ttl-reset");assertTrue(encoder.matches(NEXT,users.loadUserByUsername(c.phoneNumber()).getPassword()));
    }
    @Test void phoneNormalizationAndValidation(){assertEquals("0912345678",PhoneNumbers.required("+84 912.345.678"));assertNull(PhoneNumbers.optional(" "));for(String invalid:List.of("0123456789","091234567","09123456789","09abcdef12","+1 912345678"))assertThrows(IssuanceFailure.class,()->PhoneNumbers.required(invalid));}
    @Test void activationAndRecoveryAcceptEightCharacterPasswordsWithoutCompositionRules()throws Exception{
        var c=card(phone());var account=accounts.enroll(c.cardHandle(),ACTOR);
        for(String purpose:List.of("ACTIVATE","RESET")){
            var code=accounts.issueCode(c.cardHandle(),purpose,ACTOR);String password=purpose.equals("ACTIVATE")?"12345678":"abcdefgh";
            assertTrue(code.code().matches("[0-9]{6}"));
            assertEquals("INVALID_PASSWORD",assertThrows(IssuanceFailure.class,()->accounts.redeem(account.phoneNumber(),code.code(),"1234567","1234567",purpose,"password-boundary")).code);
            assertEquals("INVALID_PASSWORD",assertThrows(IssuanceFailure.class,()->accounts.redeem(account.phoneNumber(),code.code(),password,"mismatch",purpose,"password-boundary")).code);
            assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM account_codes WHERE user_id=? AND purpose=? AND consumed_at IS NULL",Integer.class,account.userId(),purpose));
            accounts.redeem(account.phoneNumber(),code.code(),password,password,purpose,"password-boundary");
            assertTrue(encoder.matches(password,users.loadUserByUsername(account.username()).getPassword()));assertEquals("ACTIVE",accounts.status(c.cardHandle()).state());
        }
    }
    @Test void accountIsPendingUntilItsSingleUseActivationCodeIsRedeemed(){var card=card(phone());var account=accounts.enroll(card.cardHandle(),ACTOR);assertEquals("PENDING_ACTIVATION",account.state());assertFalse(users.loadUserByUsername(account.username()).isEnabled());var code=accounts.issueCode(card.cardHandle(),"ACTIVATE",ACTOR);assertTrue(code.code().matches("[0-9]{6}"));assertEquals(TerminalBootstrap.hash(code.code()),db.queryForObject("SELECT code_hash FROM account_codes WHERE user_id=?",String.class,account.userId()));accounts.redeem(account.phoneNumber(),code.code(),PASSWORD,PASSWORD,"ACTIVATE","activation");assertEquals("ACTIVE",accounts.status(card.cardHandle()).state());assertTrue(encoder.matches(PASSWORD,users.loadUserByUsername(account.username()).getPassword()));assertThrows(IssuanceFailure.class,()->accounts.redeem(account.phoneNumber(),code.code(),PASSWORD,PASSWORD,"ACTIVATE","activation"));}
    @Test void reissuedAccountCodesAreSixDigitsAndNeverReuseHistoricalCodes(){
        var c=card(phone());accounts.enroll(c.cardHandle(),ACTOR);var seen=new HashSet<String>();
        for(String purpose:List.of("ACTIVATE","RESET")){
            for(int i=0;i<8;i++){var code=accounts.issueCode(c.cardHandle(),purpose,ACTOR);assertTrue(code.code().matches("[0-9]{6}"));assertTrue(seen.add(code.code()));}
            if(purpose.equals("ACTIVATE")){var code=accounts.issueCode(c.cardHandle(),purpose,ACTOR);accounts.redeem(c.phoneNumber(),code.code(),PASSWORD,PASSWORD,purpose,"reissue-codes");}
        }
    }
    @Test void alreadyIssuedLegacyAccountCodesStillWorkAfterTheUpdate(){
        var c=card(phone());var account=accounts.enroll(c.cardHandle(),ACTOR);
        for(String purpose:List.of("ACTIVATE","RESET")){
            String legacy=UUID.randomUUID().toString().replace("-","").substring(0,24);
            db.update("INSERT INTO account_codes(id,user_id,purpose,code_hash,auth_version,expires_at) SELECT ?,id,?,?,auth_version,DATE_ADD(CURRENT_TIMESTAMP(6),INTERVAL 1 HOUR) FROM users WHERE id=?",UUID.randomUUID().toString(),purpose,TerminalBootstrap.hash(legacy),account.userId());
            accounts.redeem(account.phoneNumber(),legacy,"12345678","12345678",purpose,"legacy-code");assertEquals("ACTIVE",accounts.status(c.cardHandle()).state());
        }
    }
    @Test void regeneratedExpiredAndWrongPurposeCodesCannotSetPassword(){var card=card(phone());var account=accounts.enroll(card.cardHandle(),ACTOR);var old=accounts.issueCode(card.cardHandle(),"ACTIVATE",ACTOR);var code=accounts.issueCode(card.cardHandle(),"ACTIVATE",ACTOR);assertThrows(IssuanceFailure.class,()->accounts.redeem(account.phoneNumber(),old.code(),PASSWORD,PASSWORD,"ACTIVATE","codes"));assertThrows(IssuanceFailure.class,()->accounts.redeem(account.phoneNumber(),code.code(),PASSWORD,PASSWORD,"RESET","codes"));db.update("UPDATE account_codes SET expires_at=DATE_SUB(CURRENT_TIMESTAMP(6),INTERVAL 1 SECOND) WHERE user_id=?",account.userId());assertThrows(IssuanceFailure.class,()->accounts.redeem(account.phoneNumber(),code.code(),PASSWORD,PASSWORD,"ACTIVATE","codes"));assertEquals("PENDING_ACTIVATION",accounts.status(card.cardHandle()).state());}
    @Test void enrollingAgainIsIdempotentAndDuplicatePhoneNeverStealsOwnership(){String phone=phone();var first=card(phone);var second=card(phone);var account=accounts.enroll(first.cardHandle(),ACTOR);assertEquals(account.userId(),accounts.enroll(first.cardHandle(),ACTOR).userId());assertThrows(IssuanceFailure.class,()->accounts.enroll(second.cardHandle(),ACTOR));assertEquals(first.cardHandle(),users.linkedCard(account.userId()).cardHandle());assertNull(accounts.status(second.cardHandle()).userId());}
    @Test void requestedAccountIsCreatedOnlyAfterConfirmedCardAndSurvivesRepeatedProcessing(){var card=reserve(phone(),true);assertThrows(IssuanceFailure.class,()->accounts.provision(card.cardHandle()));confirm(card);var account=accounts.provision(card.cardHandle());assertNotNull(account.userId());assertEquals(account.userId(),accounts.provision(card.cardHandle()).userId());assertEquals("PENDING_ACTIVATION",account.state());}
    @Test void recoveryDoesNotChangePasswordUntilRedeemedAndRevokesOtherCodes(){var card=card(phone());var user=active(card.cardHandle());var code=accounts.issueCode(card.cardHandle(),"RESET",ACTOR);assertTrue(encoder.matches(PASSWORD,users.loadUserByUsername(user.username()).getPassword()));accounts.redeem(user.phoneNumber(),code.code(),NEXT,NEXT,"RESET","recovery");assertTrue(encoder.matches(NEXT,users.loadUserByUsername(user.username()).getPassword()));assertThrows(IssuanceFailure.class,()->accounts.redeem(user.phoneNumber(),code.code(),PASSWORD,PASSWORD,"RESET","recovery"));}
    @Test void phoneChangeCommitsLoginOnlyWithCardResultAndKeepsAccountAndPassword(){var card=card(phone());var old=active(card.cardHandle());String next=phone();var operation=change(card.cardHandle(),next);assertEquals(old.username(),accounts.status(card.cardHandle()).username());assertThrows(IssuanceFailure.class,()->accounts.enroll(card.cardHandle(),ACTOR));confirmChange(operation);var current=accounts.status(card.cardHandle());assertEquals(next,current.phoneNumber());assertEquals(next,current.username());assertEquals(old.userId(),current.userId());assertEquals("ACTIVE",current.state());assertEquals(card.cardHandle(),users.linkedCard(current.userId()).cardHandle());assertTrue(encoder.matches(PASSWORD,users.loadUserByUsername(next).getPassword()));confirmChange(operation);assertEquals(2L,db.queryForObject("SELECT auth_version FROM users WHERE id=?",Long.class,current.userId()));}
    @Test void phoneChangeWithoutReasonUsesAnAutomaticAuditDescriptionAndStillWaitsForTheCard()throws Exception{
        var c=card(phone());var old=active(c.cardHandle());String next=phone();UUID id=UUID.randomUUID();db.update("UPDATE card_issuances SET credit_key_version=1 WHERE card_handle=?",c.cardHandle());
        mvc.perform(post("/api/v1/admin/cards/"+c.cardHandle()+"/phone-changes").with(csrf()).with(user(ACTOR).roles("ADMIN")).contentType("application/json").content(json.writeValueAsBytes(Map.of("id",id,"phoneNumber",next)))).andExpect(status().isOk()).andExpect(jsonPath("id").value(id.toString()));
        assertEquals("Cập nhật số điện thoại trên web",db.queryForObject("SELECT reason FROM account_phone_changes WHERE id=?",String.class,id.toString()));assertEquals(old.username(),accounts.status(c.cardHandle()).username());
        assertEquals(id,changes.prepare(c.cardHandle(),new PhoneChanges.Request(id,next,null,false),ACTOR).id());confirmChange(maintenance.claim(id,ACTOR,TERMINAL,true));assertEquals(next,accounts.status(c.cardHandle()).username());assertEquals(old.userId(),accounts.status(c.cardHandle()).userId());
        var passenger=users.loadUserByUsername(next);
        mvc.perform(get("/api/v1/customer/card").with(user(passenger))).andExpect(status().isOk()).andExpect(jsonPath("card.phoneNumber").value(next));
        mvc.perform(get("/api/v1/customer/workspace/cards").with(user(passenger))).andExpect(status().isOk()).andExpect(jsonPath("items[0].phoneNumber").value(next));
        mvc.perform(get("/api/v1/customer/workspace/cards/"+c.id()).with(user(passenger))).andExpect(status().isOk()).andExpect(jsonPath("phoneNumber").value(next));
        mvc.perform(get("/api/v1/customer/workspace/cards/by-handle/"+c.cardHandle()+"/maintenance").with(user(passenger))).andExpect(status().isOk()).andExpect(jsonPath("snapshot.phoneNumber").value(next));
        assertEquals(c.phoneNumber(),issuance.detail(UUID.fromString(c.id()),ACTOR,true,false).phoneNumber());
    }
    @Test void passengerProfileQueryWorksInAnIndependentMysqlReadOnlyTransaction(){
        var readOnly=new org.springframework.transaction.support.TransactionTemplate(transactionManager);readOnly.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);readOnly.setReadOnly(true);
        readOnly.executeWithoutResult(status->{var missing=assertThrows(IssuanceFailure.class,()->maintenance.readSnapshot("0".repeat(32)));assertEquals("MAINTENANCE_REJECTED",missing.code);assertEquals(409,missing.status);});
    }
    @Test void failedPrewritePhoneChangeCanBeDiscardedButStartedWriteCannot(){var card=card(phone());active(card.cardHandle());String next=phone();var operation=change(card.cardHandle(),next);attempts.discard("card-operations",operation.id(),ACTOR,TERMINAL);assertEquals("FAILED",db.queryForObject("SELECT status FROM account_phone_changes WHERE id=?",String.class,operation.id().toString()));assertNull(db.queryForObject("SELECT request_id FROM account_phone_claims WHERE phone_number=?",String.class,next));var started=change(card.cardHandle(),next);attempts.begin("card-operations",started.id(),ACTOR,TERMINAL);assertThrows(IssuanceFailure.class,()->attempts.discard("card-operations",started.id(),ACTOR,TERMINAL));assertEquals("PENDING",db.queryForObject("SELECT status FROM account_phone_changes WHERE id=?",String.class,started.id().toString()));}
    @Test void duplicatePhoneIsRejectedBeforeCardWriteAndPendingCodesAreRevokedOnChange(){var a=card(phone());var b=card(phone());var account=accounts.enroll(a.cardHandle(),ACTOR);active(b.cardHandle());assertThrows(IssuanceFailure.class,()->change(a.cardHandle(),b.phoneNumber()));var code=accounts.issueCode(a.cardHandle(),"ACTIVATE",ACTOR);String next=phone();confirmChange(change(a.cardHandle(),next));assertEquals("PENDING_ACTIVATION",accounts.status(a.cardHandle()).state());assertThrows(IssuanceFailure.class,()->accounts.redeem(next,code.code(),PASSWORD,PASSWORD,"ACTIVATE","changed-pending"));assertEquals(account.userId(),accounts.status(a.cardHandle()).userId());}
    @Test void changingContactDoesNotRenameLegacyLoginWithoutExplicitConsent(){var card=card(phone());var account=active(card.cardHandle());db.update("UPDATE users SET username='phone_legacy_login' WHERE id=?",account.userId());String next=phone();confirmChange(change(card.cardHandle(),next));assertEquals("phone_legacy_login",accounts.status(card.cardHandle()).username());assertEquals(next,accounts.status(card.cardHandle()).phoneNumber());}
    @Test void administratorCanExplicitlyMigrateLegacyLoginUsingTheAlreadyStoredPhone(){
        var card=card(phone());var account=active(card.cardHandle());
        db.update("UPDATE users SET username='legacy_phone_migration',phone_number=NULL WHERE id=?",account.userId());db.update("UPDATE card_issuances SET credit_key_version=1 WHERE card_handle=?",card.cardHandle());
        var prepared=changes.prepare(card.cardHandle(),new PhoneChanges.Request(UUID.randomUUID(),card.phoneNumber(),"Verified legacy account migration",true),ACTOR);
        confirmChange(maintenance.claim(prepared.id(),ACTOR,TERMINAL,true));
        assertEquals(account.userId(),accounts.status(card.cardHandle()).userId());assertEquals(card.phoneNumber(),accounts.status(card.cardHandle()).username());assertTrue(encoder.matches(PASSWORD,users.loadUserByUsername(card.phoneNumber()).getPassword()));
    }
    @Test void manualUserCreationCannotTakeANumberReservedForAnInFlightCardChange()throws Exception{
        var card=card(phone());active(card.cardHandle());String next=phone();var operation=change(card.cardHandle(),next);
        mvc.perform(post("/api/v1/admin/users").with(csrf()).with(user(ACTOR).roles("ADMIN")).contentType("application/json").content(json.writeValueAsBytes(Map.of("username",next,"displayName","Other person","password",PASSWORD,"roles",List.of("USER"))))).andExpect(status().isConflict());
        confirmChange(operation);assertEquals(next,accounts.status(card.cardHandle()).username());
    }
    @Test void manualLinkCannotAttachAPhoneLoginToAnotherPhonesCard()throws Exception{
        String phone=phone();db.update("INSERT INTO users(username,phone_number,display_name,password_hash) VALUES(?,?,?,?)",phone,phone,"Phone account",encoder.encode(PASSWORD));long userId=db.queryForObject("SELECT id FROM users WHERE username=?",Long.class,phone);db.update("INSERT INTO user_roles(user_id,role_name) VALUES(?,'USER')",userId);
        var other=card(phone());mvc.perform(put("/api/v1/admin/users/"+userId+"/card").with(csrf()).with(user(ACTOR).roles("ADMIN")).contentType("application/json").content(json.writeValueAsBytes(Map.of("cardCode",other.cardCode())))).andExpect(status().isConflict()).andExpect(jsonPath("code").value("ACCOUNT_PHONE_MISMATCH"));assertNull(users.linkedCard(userId));
    }
    @Test void cookieIsRevokedEvenWhenOldNumberIsReassignedWithMatchingVersion()throws Exception{
        var card=card(phone());var account=active(card.cardHandle());
        var login=mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType("application/json").content(json.writeValueAsBytes(Map.of("username",account.username(),"password",PASSWORD)))).andExpect(status().isOk()).andReturn();var cookie=(MockHttpSession)login.getRequest().getSession();
        confirmChange(change(card.cardHandle(),phone()));
        db.update("INSERT INTO users(username,display_name,password_hash,auth_version) VALUES(?,'Reassigned',?,1)",account.username(),encoder.encode(PASSWORD));
        mvc.perform(get("/api/v1/me").session(cookie)).andExpect(status().isUnauthorized());assertTrue(cookie.isInvalid());
    }
    byte[] enrollKey(IssuanceService.Card card)throws Exception{
        byte[] key=new byte[16];new SecureRandom().nextBytes(key);var provision=keys.publicKey(TERMINAL);
        var publicKey=KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(new java.math.BigInteger(1,HexFormat.of().parseHex(provision.modulusHex())),java.math.BigInteger.valueOf(65537)));
        UUID id=UUID.fromString(card.id());byte[] clear=ByteBuffer.allocate(53).put(new byte[]{'T','K','E','Y',1}).put(HexFormat.of().parseHex(card.cardHandle())).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).put(key).array();var cipher=Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");cipher.init(Cipher.ENCRYPT_MODE,publicKey);keys.enroll(id,HexFormat.of().formatHex(cipher.doFinal(clear)),ACTOR,TERMINAL);return key;
    }
    String proof(PassengerAccounts.Challenge challenge,byte[] key){byte[] body=HexFormat.of().parseHex(challenge.payloadHex());body[3]='R';return HexFormat.of().formatHex(ByteBuffer.allocate(96).put(body).put(AesCmac.compute(key,body)).array());}
    @Test void counterProofBindsCardPurposeTerminalAndSingleUseCodeIssuance()throws Exception{
        var card=reserve(phone(),false);byte[] key=enrollKey(card);confirm(card);
        var status=accounts.challenge(UUID.randomUUID(),card.cardHandle(),"STATUS",TERMINAL);assertEquals("NOT_ISSUED",accounts.complete(status.id(),proof(status,key),TERMINAL).account().state());
        var enrollment=accounts.challenge(UUID.randomUUID(),card.cardHandle(),"ENROLL",TERMINAL);String proof=proof(enrollment,key);var user=accounts.complete(enrollment.id(),proof,TERMINAL).account();assertEquals("PENDING_ACTIVATION",user.state());assertEquals(user.userId(),accounts.complete(enrollment.id(),proof,TERMINAL).account().userId());
        var code=accounts.challenge(UUID.randomUUID(),card.cardHandle(),"CODE",TERMINAL);String codeProof=proof(code,key);var result=accounts.complete(code.id(),codeProof,TERMINAL);assertNotNull(result.issuedCode());assertThrows(IssuanceFailure.class,()->accounts.complete(code.id(),codeProof,TERMINAL));
        var tamper=accounts.challenge(UUID.randomUUID(),card.cardHandle(),"STATUS",TERMINAL);byte[] invalid=HexFormat.of().parseHex(proof(tamper,key));invalid[10]^=1;assertThrows(IssuanceFailure.class,()->accounts.complete(tamper.id(),HexFormat.of().formatHex(invalid),TERMINAL));
        db.update("UPDATE account_enrollments SET expires_at=DATE_SUB(CURRENT_TIMESTAMP(6),INTERVAL 1 SECOND) WHERE id=?",tamper.id().toString());assertThrows(IssuanceFailure.class,()->accounts.complete(tamper.id(),proof(tamper,key),TERMINAL));
    }
    @Test void endpointsRequireAdminOrAuthorizedCounterAndRedemptionRequiresCsrf()throws Exception{
        var card=card(phone());mvc.perform(post("/api/v1/admin/cards/"+card.cardHandle()+"/account").with(csrf()).with(user("passenger").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/auth/account-code").contentType("application/json").content("{}")).andExpect(status().isForbidden());
        db.update("UPDATE terminals SET role='TRAM_XE_BUYT' WHERE terminal_id=?",TERMINAL);
        mvc.perform(post("/api/v1/terminal/account-enrollments").with(csrf()).header("X-Terminal-Id",TERMINAL).header("X-Terminal-Key",KEY).contentType("application/json").content(json.writeValueAsBytes(Map.of("id",UUID.randomUUID(),"cardHandle",card.cardHandle(),"purpose","STATUS")))).andExpect(status().isForbidden());
    }
}
