package vn.transport.backend;

import java.nio.ByteBuffer;
import java.time.*;
import java.util.*;
import java.security.*;
import java.security.spec.*;
import java.math.BigInteger;
import javax.crypto.Cipher;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.identity.*;
import vn.transport.backend.issuance.*;
import vn.transport.backend.security.storage.StoredFields;
import vn.transport.backend.travel.TravelPolicy;
import vn.transport.backend.wallet.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Transactional
class LostCardReissueIntegrationTest extends LostCardReissueContract {}

@Transactional
abstract class LostCardReissueContract {
 @Autowired JdbcTemplate db;@Autowired IssuanceService issuance;@Autowired LostCardReissues reissues;@Autowired StoredFields fields;
 @Autowired PassengerAccounts accounts;@Autowired UserStore users;@Autowired PasswordEncoder encoder;@Autowired MockMvc mvc;@Autowired ObjectMapper json;@Autowired CounterTopUpAuthority authority;
 final String ADMIN="lost_reissue_"+UUID.randomUUID().toString().substring(0,8),TERMINAL="REISSUE-"+UUID.randomUUID().toString().substring(0,8).toUpperCase();
 static final String KEY="d".repeat(64),PASSWORD="12345678";
 static final java.util.concurrent.atomic.AtomicInteger serial=new java.util.concurrent.atomic.AtomicInteger(new SecureRandom().nextInt(10000000,80000000));
 Authentication admin=UsernamePasswordAuthenticationToken.authenticated(ADMIN,"",List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
 IssuanceService.Card old;long owner;String phone;List<TravelPolicy.Pass> valid;String originalHash;
 @BeforeEach void fixture()throws Exception{
  assertEquals(fields.enabled()?"transport_crypto_test":"transport_admin_test",db.queryForObject("SELECT DATABASE()",String.class));
  long adminId=users.create(ADMIN,"Reissue admin",encoder.encode(PASSWORD),null,false);db.update("INSERT INTO user_roles VALUES(?,'ADMIN')",adminId);
  // Encrypted storage uses an opaque actor internally.
  admin=UsernamePasswordAuthenticationToken.authenticated(users.internal(ADMIN),"",List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
  db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Reissue fixture','QUAY_DICH_VU',?)",TERMINAL,TerminalBootstrap.hash(KEY));
  phone="09"+serial.incrementAndGet();old=issuance.reserve(UUID.randomUUID(),"Khách cấp lại",LocalDate.of(2000,1,1),0,admin.getName(),TERMINAL,phone,false);
  old=issuance.confirm(UUID.fromString(old.id()),new IssuanceService.Confirmation(2,1,old.cardHandle(),old.cardCode(),old.fullName(),old.birthDate(),0,phone),admin.getName(),TERMINAL);
  owner=accounts.enroll(old.cardHandle(),admin.getName()).userId();var code=accounts.issueCode(old.cardHandle(),"ACTIVATE",admin.getName());accounts.redeem(phone,code.code(),PASSWORD,PASSWORD,"ACTIVATE","reissue-fixture");
  originalHash=db.queryForObject("SELECT password_hash FROM users WHERE id=?",String.class,owner);
  var day=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));valid=List.of(new TravelPolicy.Pass(1,day.minusDays(2),day.plusDays(27)),new TravelPolicy.Pass(3,day.plusDays(28),day.plusDays(57)));
  var all=new ArrayList<TravelPolicy.Pass>();all.add(new TravelPolicy.Pass(1,day.minusDays(60),day.minusDays(31)));all.addAll(valid);
  db.update("INSERT INTO card_wallets(card_handle,counter,balance,pass_bookings) VALUES(?,4,?,?)",old.cardHandle(),fields.write("card_wallets",old.cardHandle(),"balance",125000),fields.write("card_wallets",old.cardHandle(),"pass_bookings",json.writeValueAsString(all)));
  db.update("INSERT INTO card_management(card_handle,status,reason) VALUES(?,'LOST',?)",old.cardHandle(),fields.write("card_management",old.cardHandle(),"reason","Khách báo mất"));
 }
 LostCardReissues.Request request(){return new LostCardReissues.Request(UUID.randomUUID(),"Khách đã xác minh cấp lại",true,true);}
 LostCardReissues.Result prepare(){return reissues.prepare(old.cardHandle(),request(),admin);}
 record Ready(LostCardReissues.Result plan,byte[] proof,byte[] key){}
 Ready ready(LostCardReissues.Result plan)throws Exception{
  var card=issuance.claim(UUID.fromString(plan.newCard().id()),admin.getName(),TERMINAL);var id=UUID.fromString(card.id());
  var provision=authority.publicKey(TERMINAL);byte[] key=new byte[16];new SecureRandom().nextBytes(key);
  var pub=KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(new BigInteger(1,HexFormat.of().parseHex(provision.modulusHex())),BigInteger.valueOf(65537)));
  byte[] enrollment=ByteBuffer.allocate(53).put(new byte[]{'T','K','E','Y',1}).put(HexFormat.of().parseHex(card.cardHandle())).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).put(key).array();
  var rsa=Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");rsa.init(Cipher.ENCRYPT_MODE,pub);authority.enroll(id,HexFormat.of().formatHex(rsa.doFinal(enrollment)),admin.getName(),TERMINAL);
  issuance.confirm(id,new IssuanceService.Confirmation(2,1,card.cardHandle(),card.cardCode(),card.fullName(),card.birthDate(),card.priorityCode(),card.phoneNumber()),admin.getName(),TERMINAL);
  byte[] nonce=new byte[16];new SecureRandom().nextBytes(nonce);byte[] context=ByteBuffer.allocate(23).put(new byte[]{1,1}).putShort((short)1).putShort((short)0).put((byte)0).put(nonce).array();
  var command=reissues.authorize(id,HexFormat.of().formatHex(context),admin.getName(),TERMINAL);byte[] auth=HexFormat.of().parseHex(command.authorizationHex()),body=Arrays.copyOf(auth,106);
  assertArrayEquals(AesCmac.compute(key,body),Arrays.copyOfRange(auth,106,122));assertArrayEquals(LostCardReissues.data(125000,valid),HexFormat.of().parseHex(command.commandHex()));
  byte[] message=ByteBuffer.allocate(111).put(body).putShort((short)2).putShort((short)0).put((byte)1).array();message[3]='R';
  byte[] proof=ByteBuffer.allocate(127).put(body).putShort((short)2).putShort((short)0).put((byte)1).put(AesCmac.compute(key,message)).array();return new Ready(plan,proof,key);
 }
 LostCardReissues.Result finish(Ready ready){return reissues.confirm(UUID.fromString(ready.plan.newCard().id()),HexFormat.of().formatHex(ready.proof),admin.getName(),TERMINAL);}
 @Test void restoresBalanceAndAllUnexpiredPeriodsAndKeepsAccountOnlyAfterProof()throws Exception{
  var reset=accounts.issueCode(old.cardHandle(),"RESET",admin.getName()).code();long count=db.queryForObject("SELECT COUNT(*) FROM users",Long.class);var p=prepare();
  assertEquals(125000,p.balance());assertEquals(valid,p.passes());assertEquals(old.cardHandle(),users.linkedCard(owner).cardHandle());assertFalse(p.newCard().accountRequested());
  assertEquals("ISSUING",p.newCard().status());
  var ready=ready(p);var result=finish(ready);assertEquals("CONFIRMED",result.status());assertEquals(p.newCard().cardHandle(),users.linkedCard(owner).cardHandle());
  assertEquals(originalHash,db.queryForObject("SELECT password_hash FROM users WHERE id=?",String.class,owner));assertEquals(phone,users.viewById(owner).username());assertEquals(count,db.queryForObject("SELECT COUNT(*) FROM users",Long.class));
  var wallet=db.queryForMap("SELECT * FROM card_wallets WHERE card_handle=?",p.newCard().cardHandle());assertEquals(125000,fields.readLong("card_wallets",p.newCard().cardHandle(),"balance",wallet.get("balance")));assertEquals(json.valueToTree(valid),json.readTree(fields.readText("card_wallets",p.newCard().cardHandle(),"pass_bookings",wallet.get("pass_bookings"))));assertEquals(1,((Number)wallet.get("counter")).intValue());
  assertEquals("LOST",db.queryForObject("SELECT status FROM card_management WHERE card_handle=?",String.class,old.cardHandle()));assertEquals("ACTIVE",db.queryForObject("SELECT status FROM card_management WHERE card_handle=?",String.class,p.newCard().cardHandle()));
  assertThrows(IssuanceFailure.class,()->accounts.redeem(phone,reset,PASSWORD,PASSWORD,"RESET","old-code"));
  long version=db.queryForObject("SELECT auth_version FROM users WHERE id=?",Long.class,owner);finish(ready);assertEquals(version,db.queryForObject("SELECT auth_version FROM users WHERE id=?",Long.class,owner));
  assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE action='LOST_CARD_REISSUED' AND target_id=?",Integer.class,old.cardHandle()));
  if(fields.enabled()){var stored=db.queryForMap("SELECT * FROM lost_card_reissues WHERE id=?",p.id().toString());for(String column:List.of("balance","pass_bookings","reason"))assertTrue(stored.get(column).toString().startsWith("tdb1:"));assertFalse(Arrays.equals(ready.proof,(byte[])stored.get("card_proof")));}
 }
 @Test void phoneIsMandatoryAndNormalIssuanceCannotReuseAnAccountPhoneEvenWithoutAccountCreation()throws Exception{
  assertEquals("PHONE_REQUIRED",assertThrows(IssuanceFailure.class,()->issuance.prepareWeb(UUID.randomUUID(),"Khách mới",LocalDate.of(2000,1,1),0,null,admin.getName(),"",false)).code);
  assertEquals("PHONE_IN_USE",assertThrows(IssuanceFailure.class,()->issuance.prepareWeb(UUID.randomUUID(),"Khách mới",LocalDate.of(2000,1,1),0,null,admin.getName(),phone,false)).code);
  mvc.perform(post("/api/v1/issuance-requests").with(user(admin.getName()).roles("ADMIN")).with(csrf()).contentType("application/json").content(json.writeValueAsString(Map.of("clientRequestId",UUID.randomUUID(),"fullName","Missing phone","birthDate","2000-01-01","priorityCode",0)))).andExpect(status().isBadRequest());
 }
 @Test void duplicatePrepareResumesSameNewCardAndCannotCreateASecondReplacement(){var body=request();var p=reissues.prepare(old.cardHandle(),body,admin);assertEquals(p.newCard().id(),reissues.prepare(old.cardHandle(),body,admin).newCard().id());assertEquals("REISSUE_EXISTS",assertThrows(IssuanceFailure.class,()->prepare()).code);assertEquals(p.id(),reissues.current(old.cardHandle(),admin).id());}
 @Test void onlyLostCardsWithVerifiedOwnerAndSnapshotCanBeReissued(){
  assertEquals(400,assertThrows(IssuanceFailure.class,()->reissues.prepare(old.cardHandle(),new LostCardReissues.Request(UUID.randomUUID(),"reason",false,true),admin)).status);
  db.update("UPDATE card_management SET status='ACTIVE' WHERE card_handle=?",old.cardHandle());assertEquals("LOST_CARD_REQUIRED",assertThrows(IssuanceFailure.class,()->prepare()).code);
 }
 @Test void missingFinancialSnapshotBlocksRatherThanInventingBalance(){db.update("INSERT INTO top_up_intents(id,card_handle,expected_counter,amount,balance_before,digest,created_by,terminal_id,status,counter,balance_after) VALUES(?,?,0,?,?,?, ?,?,'SUCCESS',1,?)",UUID.randomUUID().toString(),old.cardHandle(),fields.write("top_up_intents","fixture","amount",1),fields.write("top_up_intents","fixture","balance_before",0),"0".repeat(64),admin.getName(),TERMINAL,fields.write("top_up_intents","fixture","balance_after",1));db.update("DELETE FROM card_wallets WHERE card_handle=?",old.cardHandle());assertEquals("SNAPSHOT_REQUIRED",assertThrows(IssuanceFailure.class,()->prepare()).code);}
 @Test void unusedCardWithoutFinancialIntentsHasKnownZeroBalance(){db.update("DELETE FROM card_wallets WHERE card_handle=?",old.cardHandle());var p=prepare();assertEquals(0,p.balance());assertTrue(p.passes().isEmpty());}
 @Test void unresolvedMoneyAndPhoneRequestsBlockReissue(){db.update("INSERT INTO top_up_intents(id,card_handle,expected_counter,amount,balance_before,digest,created_by,terminal_id) VALUES(?,?,4,?,?,?, ?,?)",UUID.randomUUID().toString(),old.cardHandle(),fields.write("top_up_intents","fixture","amount",1),fields.write("top_up_intents","fixture","balance_before",125000),"0".repeat(64),admin.getName(),TERMINAL);assertEquals("CARD_OPERATION_PENDING",assertThrows(IssuanceFailure.class,()->prepare()).code);}
 @Test void invalidProofCannotRelinkOrCreditAndWrongTerminalCannotRead()throws Exception{var p=prepare();var ready=ready(p);byte[] proof=ready.proof.clone();proof[110]=0;assertThrows(IssuanceFailure.class,()->reissues.confirm(UUID.fromString(p.newCard().id()),HexFormat.of().formatHex(proof),admin.getName(),TERMINAL));assertEquals(old.cardHandle(),users.linkedCard(owner).cardHandle());assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM card_wallets WHERE card_handle=?",Integer.class,p.newCard().cardHandle()));assertThrows(IssuanceFailure.class,()->reissues.terminalResult(UUID.fromString(p.newCard().id()),admin.getName(),"OTHER-COUNTER"));finish(ready);}
 @Test void searchByNormalizedPhoneFindsLostAndCurrentCardAndTheirAccountLink()throws Exception{var p=prepare();finish(ready(p));mvc.perform(get("/api/v1/cards").param("status","CONFIRMED").param("q","+84 "+phone.substring(1)).with(user(admin.getName()).roles("ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("total").value(2)).andExpect(jsonPath("items[?(@.accountLinked == true)]").isNotEmpty());}
 @Test void pendingReissueCannotBeBypassedWithManualActivationOrUnlink()throws Exception{
  var p=prepare();ready(p);
  for(var card:List.of(old,p.newCard()))mvc.perform(patch("/api/v1/cards/"+card.id()+"/management").with(user(admin.getName()).roles("ADMIN")).with(csrf()).contentType("application/json").content(json.writeValueAsString(Map.of("status","ACTIVE","expectedVersion",0,"reason","manual bypass")))).andExpect(status().isConflict()).andExpect(jsonPath("code").value("REISSUE_MANAGED"));
  mvc.perform(delete("/api/v1/admin/users/"+owner+"/card").with(user(admin.getName()).roles("ADMIN")).with(csrf())).andExpect(status().isConflict()).andExpect(jsonPath("code").value("REISSUE_PENDING"));
 }
 @Test void replacementCanBeReportedLostAndReissuedAgainAfterCompletion()throws Exception{
  var p=prepare();finish(ready(p));
  mvc.perform(patch("/api/v1/cards/"+p.newCard().id()+"/management").with(user(admin.getName()).roles("ADMIN")).with(csrf()).contentType("application/json").content(json.writeValueAsString(Map.of("status","LOST","expectedVersion",1,"reason","Khách mất lần nữa")))).andExpect(status().isOk()).andExpect(jsonPath("status").value("LOST"));
  var next=reissues.prepare(p.newCard().cardHandle(),request(),admin);assertEquals(125000,next.balance());assertEquals(owner,next.userId());assertEquals(valid,next.passes());assertNotEquals(p.newCard().id(),next.newCard().id());
 }
 @Test void changedSourceAfterPrepareCannotBeCommitted()throws Exception{
  var p=prepare();var ready=ready(p);db.update("UPDATE card_wallets SET balance=? WHERE card_handle=?",fields.write("card_wallets",old.cardHandle(),"balance",123456),old.cardHandle());
  assertEquals("SNAPSHOT_CHANGED",assertThrows(IssuanceFailure.class,()->finish(ready)).code);assertEquals(old.cardHandle(),users.linkedCard(owner).cardHandle());assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM card_wallets WHERE card_handle=?",Integer.class,p.newCard().cardHandle()));
 }
 @Test void userCannotReissueAndOldApiIsRetired()throws Exception{mvc.perform(post("/api/v1/admin/cards/"+old.cardHandle()+"/reissue").with(user("passenger").roles("USER")).with(csrf()).contentType("application/json").content(json.writeValueAsString(request()))).andExpect(status().isForbidden());mvc.perform(post("/api/v1/admin/users/"+owner+"/card-replacements").with(user(admin.getName()).roles("ADMIN")).with(csrf()).contentType("application/json").content(json.writeValueAsString(new CardReplacements.Request(UUID.randomUUID(),old.cardHandle(),"OLD","reason",true)))).andExpect(status().isGone());}
}
