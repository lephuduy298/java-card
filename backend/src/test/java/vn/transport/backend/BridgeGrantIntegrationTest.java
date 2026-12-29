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
 @Test void cardReadGrantAllowsOnlyItsIdentityAuthorizationAndCannotBeginOrConfirmWrites()throws Exception{
  var c=confirmedActionCard();UUID request=UUID.randomUUID();String read=grants.mintAction(request,terminal,c.cardHandle(),new BridgeGrants.ActionSpec("READ_CARD",null,null,null,null),actor,session).token();
  mvc.perform(get("/api/v1/terminal/bridge/action-authorizations/"+request).header("X-Bridge-Grant",read).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isOk()).andExpect(jsonPath("action.kind").value("READ_CARD")).andExpect(jsonPath("cardHandle").value(c.cardHandle()));
  for(String path:List.of("/api/v1/terminal/card-operations","/api/v1/terminal/card-operations/counter","/api/v1/terminal/card-operations/"+request+"/begin-write","/api/v1/terminal/card-operations/"+request+"/counter-authorize","/api/v1/terminal/card-operations/"+request+"/counter-confirm","/api/v1/terminal/travel-intents"))mvc.perform(creditPost(path,read,Map.of())).andExpect(status().isForbidden());
  assertThrows(IssuanceFailure.class,()->grants.check(read,terminal,"GET","/api/v1/terminal/bridge/action-authorizations/"+UUID.randomUUID()));assertThrows(IssuanceFailure.class,()->grants.check(read,"OTHER-TERMINAL","GET","/api/v1/terminal/bridge/action-authorizations/"+request));
 }
 @Autowired vn.transport.backend.wallet.CounterTopUpAuthority credit;
 @Autowired vn.transport.backend.travel.TravelService travel;
 @Autowired vn.transport.backend.issuance.CardAttempts attempts;
 @Test void discardUnwrittenPassReleasesCardAndRejectsReuseOfItsUuid()throws Exception{
  var enrolled=enrollCredit();String handle=enrolled.card().cardHandle();db.update("UPDATE card_issuances SET pin_change_required=FALSE WHERE card_handle=?",handle);db.update("INSERT INTO card_wallets(card_handle,counter,balance) VALUES(?,1,500000)",handle);
  LocalDate day=LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));var price=vn.transport.backend.pricing.PricingService.quote(pricing.current(),"RENEW",1,0);UUID request=UUID.randomUUID();var body=new vn.transport.backend.travel.TravelService.Request(request,handle,1,500000L,"RENEW",1,0,day,true,false,true,day,price);travel.reserveCounter(body,actor,terminal,true);
  mvc.perform(post("/api/v1/card-attempts/travel-intents/"+request+"/discard").session(session).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isOk()).andExpect(jsonPath("status").value("DISCARDED"));
  assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM travel_intents WHERE id=?",Integer.class,request.toString()));assertEquals(500000L,db.queryForObject("SELECT balance FROM card_wallets WHERE card_handle=?",Long.class,handle));assertTrue(attempts.pending(handle,actor,true).isEmpty());
  assertThrows(IssuanceFailure.class,()->travel.reserveCounter(body,actor,terminal,true));
  UUID next=UUID.randomUUID();var fresh=new vn.transport.backend.travel.TravelService.Request(next,handle,1,500000L,"RENEW",1,0,day,true,false,true,day,price);assertEquals(next,travel.reserveCounter(fresh,actor,terminal,true).id());
 }
 @Test void writeBoundaryPreventsDiscardAndSignedReceiptCanStillSettle()throws Exception{
  var card=enrollCredit();String handle=card.card().cardHandle();db.update("UPDATE card_issuances SET pin_change_required=FALSE WHERE card_handle=?",handle);db.update("INSERT INTO card_wallets(card_handle,counter,balance) VALUES(?,1,500000)",handle);UUID request=UUID.randomUUID();LocalDate day=LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));var price=vn.transport.backend.pricing.PricingService.quote(pricing.current(),"RENEW",1,0);String grant=grants.mintAction(request,terminal,handle,new BridgeGrants.ActionSpec("PASS",1,day,false,(long)price.payable()),actor,session).token(),root="/api/v1/terminal/travel-intents/"+request;
  var body=new vn.transport.backend.travel.TravelService.Request(request,handle,1,500000L,"RENEW",1,0,day,true,false,true,day,price);travel.reserveCounter(body,actor,terminal,true);String response=mvc.perform(creditPost(root+"/authorize",grant,Map.of("contextHex","01010001000000"+"00".repeat(16)))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
  mvc.perform(creditPost(root+"/begin-write",grant,Map.of())).andExpect(status().isOk()).andExpect(jsonPath("status").value("WRITE_STARTED"));
  for(String path:List.of(root+"/discard","/api/v1/card-attempts/travel-intents/"+request+"/discard")){var command=path.contains("/terminal/")?creditPost(path,grant,Map.of()):post(path).session(session).with(csrf()).contentType("application/json").content("{}");mvc.perform(command).andExpect(status().isConflict()).andExpect(jsonPath("code").value("WRITE_OUTCOME_PENDING"));}
  assertTrue((Boolean)attempts.pending(handle,actor,true).getFirst().get("writeStarted"));byte[] authorization=HexFormat.of().parseHex(json.readTree(response).path("authorizationHex").asText());String proof=passProof(request,authorization,card.key(),price,day,500000,true);mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex",proof))).andExpect(status().isOk()).andExpect(jsonPath("status").value("SUCCESS"));assertTrue(attempts.pending(handle,actor,true).isEmpty());
 }
 @Test void discardedProfileDoesNotBlockNewEditsAndCannotBeClaimedOrConfirmed()throws Exception{
  var card=enrollCredit();String handle=card.card().cardHandle();UUID request=UUID.randomUUID();var r=new vn.transport.backend.maintenance.MaintenanceService.Request(request,handle,"PROFILE",1,"Discarded profile",LocalDate.of(2000,1,1),0,null,null);maintenance.reserveCounter(r,actor,null,true);
  mvc.perform(post("/api/v1/card-attempts/card-operations/"+request+"/discard").session(session).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isOk());assertEquals("FAILED",db.queryForObject("SELECT status FROM card_operations WHERE id=?",String.class,request.toString()));assertEquals(1,maintenance.snapshot(handle).revision());assertThrows(IssuanceFailure.class,()->maintenance.claim(request,actor,terminal,true));
  UUID next=UUID.randomUUID();assertEquals(next,maintenance.reserveCounter(new vn.transport.backend.maintenance.MaintenanceService.Request(next,handle,"PROFILE",1,"New profile",LocalDate.of(2000,1,1),0,null,null),actor,null,true).id());
 }
 @Test void discardRequiresStaffOwnershipAndExactGrant()throws Exception{
  var card=enrollCredit();UUID request=UUID.randomUUID();String handle=card.card().cardHandle();db.update("INSERT INTO top_up_intents(id,card_handle,expected_counter,amount,balance_before,digest,created_by,terminal_id) VALUES(?,?,0,100000,0,?,?,?)",request.toString(),handle,"0".repeat(64),actor,terminal);
  assertThrows(IssuanceFailure.class,()->attempts.discard("top-ups",request,"different-staff",terminal));assertThrows(IssuanceFailure.class,()->attempts.discard("top-ups",request,actor,"OTHER-TERMINAL"));
  String read=grants.mintAction(UUID.randomUUID(),terminal,handle,new BridgeGrants.ActionSpec("READ_PASS",null,null,null,null),actor,session).token();mvc.perform(creditPost("/api/v1/terminal/top-ups/"+request+"/discard",read,Map.of())).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/card-attempts/top-ups/"+request+"/discard").session(session).contentType("application/json").content("{}")).andExpect(status().isForbidden());
  assertEquals("DISCARDED",attempts.discard("top-ups",request,actor,terminal).status());assertEquals("DISCARDED",attempts.discard("top-ups",request,actor,terminal).status());
 }
 @Test void selfServicePassRejectsNewCashRequestsButReconcilesExistingLegacyIntent()throws Exception{
  var c=confirmedActionCard();var day=LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));UUID refused=UUID.randomUUID();
  var cash=new vn.transport.backend.travel.TravelService.Request(refused,c.cardHandle(),0,0L,"RENEW",1,0,day,false,true);
  mvc.perform(deviceCreditPost("/api/v1/terminal/travel-intents",cash)).andExpect(status().isBadRequest()).andExpect(jsonPath("message").value("Vé tháng chỉ thanh toán bằng số dư ví."));
  assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM travel_intents WHERE id=?",Integer.class,refused.toString()));
  UUID legacy=UUID.randomUUID();String device=TerminalCredentialFilter.deviceActor(terminal);var old=new vn.transport.backend.travel.TravelService.Request(legacy,c.cardHandle(),0,0L,"RENEW",1,0,day,false,true);travel.reserve(old,device,terminal,true);
  mvc.perform(deviceCreditPost("/api/v1/terminal/travel-intents",old)).andExpect(status().isOk()).andExpect(jsonPath("allowWallet").value(false));
  var receipt=new vn.transport.backend.travel.TravelService.Receipt(legacy,c.cardHandle(),1,"RENEW",1,0,day,false,0L,0L,0L,"SUCCESS","OK",1,day,day.plusDays(29));
  for(int retry=0;retry<2;retry++)mvc.perform(deviceCreditPost("/api/v1/terminal/travel-intents/"+legacy+"/confirm",receipt)).andExpect(status().isOk()).andExpect(jsonPath("status").value("SUCCESS"));
  assertEquals(1,db.queryForObject("SELECT counter FROM card_wallets WHERE card_handle=?",Integer.class,c.cardHandle()));
 }
 record CreditCard(IssuanceService.Card card,byte[] key){}
 private CreditCard enrollCredit()throws Exception{
  var c=issuance.claim(id,actor,terminal);String publicJson=mvc.perform(get("/api/v1/terminal/issuances/"+id+"/credit-authority").header("X-Bridge-Grant",token).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isOk()).andExpect(jsonPath("keyHex").doesNotExist()).andReturn().getResponse().getContentAsString();
  byte[] modulus=HexFormat.of().parseHex(json.readTree(publicJson).path("modulusHex").asText());
  var publicKey=java.security.KeyFactory.getInstance("RSA").generatePublic(new java.security.spec.RSAPublicKeySpec(new java.math.BigInteger(1,modulus),java.math.BigInteger.valueOf(65537)));
  byte[] cardKey=new byte[16];new java.security.SecureRandom().nextBytes(cardKey);
  byte[] plain=java.nio.ByteBuffer.allocate(53).putInt(0x544b4559).put((byte)1).put(HexFormat.of().parseHex(c.cardHandle())).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).put(cardKey).array();
  var rsa=javax.crypto.Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");rsa.init(javax.crypto.Cipher.ENCRYPT_MODE,publicKey);String envelope=HexFormat.of().formatHex(rsa.doFinal(plain));Arrays.fill(plain,(byte)0);
  mvc.perform(post("/api/v1/terminal/issuances/"+id+"/credit-enrollment").header("X-Bridge-Grant",token).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key).contentType("application/json").content(json.writeValueAsBytes(Map.of("envelopeHex",envelope)))).andExpect(status().isOk());
  issuance.confirm(id,new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),c.priorityCode()),actor,terminal);return new CreditCard(c,cardKey);
 }
 private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder creditPost(String path,String grant,Object body)throws Exception{return post(path).header("X-Bridge-Grant",grant).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key).contentType("application/json").content(json.writeValueAsBytes(body));}
 private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder deviceCreditPost(String path,Object body)throws Exception{return post(path).with(csrf()).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key).contentType("application/json").content(json.writeValueAsBytes(body));}
 private void passDate(java.nio.ByteBuffer b,LocalDate date){if(date==null)b.putInt(0);else b.putShort((short)date.getYear()).put((byte)date.getMonthValue()).put((byte)date.getDayOfMonth());}
 private String passProof(UUID request,byte[] authorization,byte[] cardKey,vn.transport.backend.pricing.PricingService.Quote price,LocalDate day,int before,boolean success){return passProof(request,authorization,cardKey,price,day,before,success,true);}
 private String passProof(UUID request,byte[] authorization,byte[] cardKey,vn.transport.backend.pricing.PricingService.Quote price,LocalDate day,int before,boolean success,boolean wallet){
  var raw=java.nio.ByteBuffer.allocate(success?76:67).putLong(request.getMostSignificantBits()).putLong(request.getLeastSignificantBits()).putShort((short)2).put(new byte[]{3,1,0});passDate(raw,day);raw.put((byte)(wallet?1:0)).putInt(wallet?price.payable():0).putInt(before).putInt(success&&wallet?before-price.payable():before).put((byte)(success?1:2)).put((byte)(success?0:1)).put((byte)(success?1:0));passDate(raw,success?day:null);passDate(raw,success?day.plusDays(29):null);raw.put((byte)(success?1:0));if(success){raw.put((byte)1);passDate(raw,day);passDate(raw,day.plusDays(29));}passDate(raw,day);raw.putInt(price.version()).putInt(price.basePrice());for(int d:price.discounts())raw.put((byte)d);raw.put((byte)price.priorityCode());
  byte[] body=Arrays.copyOf(authorization,106),receipt=raw.array();byte[] message=java.nio.ByteBuffer.allocate(112+receipt.length).put(new byte[]{'T','P','V','R',1}).put(body).put((byte)receipt.length).put(receipt).array();return HexFormat.of().formatHex(java.nio.ByteBuffer.allocate(receipt.length+33).put((byte)receipt.length).put(receipt).put(vn.transport.backend.wallet.AesCmac.compute(cardKey,body)).put(vn.transport.backend.wallet.AesCmac.compute(cardKey,message)).array());
 }
 @Test void webPassUsesScopedCounterReadAndAuthenticatedDebitWithoutCustomerPin()throws Exception{
  var card=enrollCredit();String handle=card.card().cardHandle();db.update("UPDATE card_issuances SET pin_change_required=FALSE WHERE card_handle=?",handle);db.update("INSERT INTO card_wallets(card_handle,counter,balance) VALUES(?,1,500000)",handle);
  String context=HexFormat.of().formatHex(java.nio.ByteBuffer.allocate(23).put(new byte[]{1,1}).putShort((short)1).putShort((short)0).put((byte)0).put(new byte[16]).array());UUID read=UUID.randomUUID();String readGrant=grants.mintAction(read,terminal,handle,new BridgeGrants.ActionSpec("READ_PASS",null,null,null,null),actor,session).token();
  mvc.perform(creditPost("/api/v1/terminal/bridge/pass-read-authorizations/"+read,readGrant,Map.of("contextHex",context))).andExpect(status().isOk()).andExpect(jsonPath("authorizationHex").isString());
  UUID request=UUID.randomUUID();LocalDate day=LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));var price=vn.transport.backend.pricing.PricingService.quote(pricing.current(),"RENEW",1,0);String grant=grants.mintAction(request,terminal,handle,new BridgeGrants.ActionSpec("PASS",1,day,false,(long)price.payable()),actor,session).token(),root="/api/v1/terminal/travel-intents/"+request;
  var body=new vn.transport.backend.travel.TravelService.Request(request,handle,1,500000L,"RENEW",1,0,day,true,false,true,day,price);mvc.perform(creditPost("/api/v1/terminal/travel-intents/counter",grant,body)).andExpect(status().isOk());
  mvc.perform(creditPost("/api/v1/terminal/travel-intents/counter",readGrant,body)).andExpect(status().isForbidden());
  String response=mvc.perform(creditPost(root+"/authorize",grant,Map.of("contextHex",context))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();byte[] authorization=HexFormat.of().parseHex(json.readTree(response).path("authorizationHex").asText());assertEquals(122,authorization.length);assertArrayEquals(vn.transport.backend.wallet.AesCmac.compute(card.key(),Arrays.copyOf(authorization,106)),Arrays.copyOfRange(authorization,106,122));
  String proof=passProof(request,authorization,card.key(),price,day,500000,true);byte[] invalid=HexFormat.of().parseHex(proof);invalid[invalid.length-1]^=1;
  mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex",HexFormat.of().formatHex(invalid)))).andExpect(status().isConflict());assertEquals(500000L,db.queryForObject("SELECT balance FROM card_wallets WHERE card_handle=?",Long.class,handle));
  mvc.perform(creditPost(root+"/confirm",grant,Map.of())).andExpect(status().isConflict());
  for(int retry=0;retry<2;retry++)mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex",proof))).andExpect(status().isOk()).andExpect(jsonPath("status").value("SUCCESS"));
  assertEquals(500000L-price.payable(),db.queryForObject("SELECT balance FROM card_wallets WHERE card_handle=?",Long.class,handle));assertEquals(2,db.queryForObject("SELECT counter FROM card_wallets WHERE card_handle=?",Integer.class,handle));
 }
 @Test void collectedCashPassRequiresStaffGrantAndSignedCashProofWithoutDebitingWallet()throws Exception{
  var card=enrollCredit();String handle=card.card().cardHandle();db.update("UPDATE card_issuances SET pin_change_required=FALSE WHERE card_handle=?",handle);db.update("INSERT INTO card_wallets(card_handle,counter,balance) VALUES(?,1,0)",handle);
  UUID request=UUID.randomUUID();LocalDate day=LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));var price=vn.transport.backend.pricing.PricingService.quote(pricing.current(),"RENEW",1,0);String grant=grants.mintAction(request,terminal,handle,new BridgeGrants.ActionSpec("PASS",1,day,true,(long)price.payable()),actor,session).token(),root="/api/v1/terminal/travel-intents/"+request;
  var cash=new vn.transport.backend.travel.TravelService.Request(request,handle,1,0L,"RENEW",1,0,day,false,true,true,day,price);
  mvc.perform(deviceCreditPost("/api/v1/terminal/travel-intents/counter",cash)).andExpect(status().isForbidden());mvc.perform(creditPost("/api/v1/terminal/travel-intents/counter",grant,cash)).andExpect(status().isOk()).andExpect(jsonPath("allowWallet").value(false)).andExpect(jsonPath("feeConfirmed").value(true));
  var changed=new vn.transport.backend.travel.TravelService.Request(request,handle,1,0L,"RENEW",1,0,day,true,false,true,day,price);mvc.perform(creditPost("/api/v1/terminal/travel-intents/counter",grant,changed)).andExpect(status().isForbidden());
  String response=mvc.perform(creditPost(root+"/authorize",grant,Map.of("contextHex","01010001000000"+"00".repeat(16)))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();byte[] authorization=HexFormat.of().parseHex(json.readTree(response).path("authorizationHex").asText()),command=HexFormat.of().parseHex(json.readTree(response).path("commandHex").asText());assertEquals(0,command[23]);
  String wrongMode=passProof(request,authorization,card.key(),price,day,0,true,true);mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex",wrongMode))).andExpect(status().isConflict());
  String proof=passProof(request,authorization,card.key(),price,day,0,true,false);for(int retry=0;retry<2;retry++)mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex",proof))).andExpect(status().isOk()).andExpect(jsonPath("status").value("SUCCESS")).andExpect(jsonPath("charge").value(0)).andExpect(jsonPath("fee").value(price.payable())).andExpect(jsonPath("balanceAfter").value(0));
  assertEquals(0L,db.queryForObject("SELECT balance FROM card_wallets WHERE card_handle=?",Long.class,handle));assertEquals(2,db.queryForObject("SELECT counter FROM card_wallets WHERE card_handle=?",Integer.class,handle));assertEquals(1,db.queryForObject("SELECT pass_scope FROM card_wallets WHERE card_handle=?",Integer.class,handle));
 }
 @Test void counterPassRejectsMachineOnlySessionsAndReadBeforeFirstPinChange()throws Exception{
  var card=enrollCredit();UUID id=UUID.randomUUID();String grant=grants.mintAction(id,terminal,card.card().cardHandle(),new BridgeGrants.ActionSpec("READ_PASS",null,null,null,null),actor,session).token();String context="01010001000000"+"00".repeat(16);
  mvc.perform(creditPost("/api/v1/terminal/bridge/pass-read-authorizations/"+id,grant,Map.of("contextHex",context))).andExpect(status().isConflict());
  for(String path:List.of("/api/v1/terminal/travel-intents/counter","/api/v1/terminal/travel-intents/"+id+"/authorize","/api/v1/terminal/travel-intents/"+id+"/counter-confirm"))mvc.perform(deviceCreditPost(path,Map.of())).andExpect(status().isForbidden());
 }
 private String adminProof(UUID request,String grant,CreditCard card,int revision,int photoLength,int required)throws Exception{
  String root="/api/v1/terminal/card-operations/"+request;byte[] context=java.nio.ByteBuffer.allocate(23).put(new byte[]{1,1}).putShort((short)revision).putShort((short)maintenance.snapshot(card.card().cardHandle()).photoLength()).put((byte)0).put(new byte[16]).array();
  var response=mvc.perform(creditPost(root+"/counter-authorize",grant,Map.of("contextHex",HexFormat.of().formatHex(context)))).andExpect(status().isOk()).andReturn().getResponse();
  byte[] payload=HexFormat.of().parseHex(json.readTree(response.getContentAsString()).path("payloadHex").asText());assertEquals(122,payload.length);assertArrayEquals(vn.transport.backend.wallet.AesCmac.compute(card.key(),Arrays.copyOf(payload,106)),Arrays.copyOfRange(payload,106,122));
  byte[] message=java.nio.ByteBuffer.allocate(111).put(payload,0,106).putShort((short)(revision+1)).putShort((short)photoLength).put((byte)required).array();message[3]='R';byte[] tag=vn.transport.backend.wallet.AesCmac.compute(card.key(),message);message[3]='P';return HexFormat.of().formatHex(java.nio.ByteBuffer.allocate(127).put(message).put(tag).array());
 }
 @Test void webAdminUpdatesProfileWithoutPinUsingAuthenticatedCardProof()throws Exception{
  var card=enrollCredit();UUID request=UUID.randomUUID();String handle=card.card().cardHandle(),root="/api/v1/terminal/card-operations/"+request;
  var body=new vn.transport.backend.maintenance.MaintenanceService.Request(request,handle,"PROFILE",1,"New admin profile",LocalDate.of(2001,2,3),2,null,null);
  mvc.perform(post("/api/v1/card-operations/counter").session(session).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(body))).andExpect(status().isOk()).andExpect(jsonPath("authorizationMode").value("COUNTER"));
  String grant=grants.mintAction(request,terminal,handle,new BridgeGrants.ActionSpec("PROFILE",null,null,null,null),actor,session).token();
  mvc.perform(creditPost(root+"/claim",grant,Map.of())).andExpect(status().isOk());String proof=adminProof(request,grant,card,1,0,0);
  mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex","00".repeat(127)))).andExpect(status().isConflict());assertEquals(1,maintenance.snapshot(handle).revision());
  var report=new vn.transport.backend.maintenance.MaintenanceService.Observation(request,handle,"PROFILE",2,0,"New admin profile",LocalDate.of(2001,2,3),2,null);
  mvc.perform(creditPost(root+"/confirm",grant,report)).andExpect(status().isConflict());
  for(int retry=0;retry<2;retry++)mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex",proof))).andExpect(status().isOk()).andExpect(jsonPath("status").value("CONFIRMED"));
  assertEquals("New admin profile",maintenance.snapshot(handle).fullName());assertEquals(2,maintenance.snapshot(handle).revision());assertTrue(db.queryForObject("SELECT pin_change_required FROM card_issuances WHERE card_handle=?",Boolean.class,handle));
 }
 @Test void unlockKeepsPinPolicyAndRequiresExactAdminGrantAndConfirmedCardProof()throws Exception{
  var card=enrollCredit();String handle=card.card().cardHandle();db.update("UPDATE card_issuances SET pin_change_required=FALSE WHERE card_handle=?",handle);
  db.update("INSERT INTO card_pin_status(card_handle,remaining_attempts,terminal_id,locked) VALUES(?,0,?,TRUE)",handle,terminal);
  UUID request=UUID.randomUUID();String root="/api/v1/terminal/card-operations/"+request;
  String grant=grants.mintAction(request,terminal,handle,new BridgeGrants.ActionSpec("UNLOCK_PIN",null,null,null,null),actor,session).token();
  var body=new vn.transport.backend.maintenance.MaintenanceService.Request(request,handle,"UNLOCK_PIN",1,null,null,null,null,null);
  mvc.perform(creditPost("/api/v1/terminal/card-operations/counter",grant,new vn.transport.backend.maintenance.MaintenanceService.Request(request,handle,"RESET_PIN",1,null,null,null,null,null))).andExpect(status().isForbidden());
  mvc.perform(creditPost("/api/v1/terminal/card-operations/counter",grant,body)).andExpect(status().isOk()).andExpect(jsonPath("kind").value("UNLOCK_PIN"));
  mvc.perform(creditPost(root+"/confirm",grant,Map.of())).andExpect(status().isForbidden());
  mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex","00".repeat(127)))).andExpect(status().isConflict());
  assertTrue(vn.transport.backend.issuance.CardPinStatusService.locked(db,handle));
  String invalid=adminProof(request,grant,card,1,0,1);mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex",invalid))).andExpect(status().isConflict());
  String proof=adminProof(request,grant,card,1,0,0);mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex",proof))).andExpect(status().isOk());
  assertFalse(vn.transport.backend.issuance.CardPinStatusService.locked(db,handle));assertFalse(db.queryForObject("SELECT pin_change_required FROM card_issuances WHERE card_handle=?",Boolean.class,handle));
  db.update("INSERT INTO card_pin_status(card_handle,remaining_attempts,terminal_id,locked) VALUES(?,0,?,TRUE)",handle,terminal);
  mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex",proof))).andExpect(status().isOk());assertTrue(vn.transport.backend.issuance.CardPinStatusService.locked(db,handle));
 }
 @Test void lockedCardRejectsGenericManagementUnlockAndOrdinaryTransactions()throws Exception{
  var card=enrollCredit();String handle=card.card().cardHandle();db.update("UPDATE card_issuances SET pin_change_required=FALSE WHERE card_handle=?",handle);
  db.update("INSERT INTO card_pin_status(card_handle,remaining_attempts,terminal_id,locked) VALUES(?,0,?,TRUE)",handle,terminal);
  mvc.perform(get("/api/v1/cards/"+card.card().id()+"/management").session(session)).andExpect(status().isOk()).andExpect(jsonPath("status").value("LOCKED"));
  mvc.perform(patch("/api/v1/cards/"+card.card().id()+"/management").session(session).with(csrf()).contentType("application/json").content("{\"status\":\"ACTIVE\",\"expectedVersion\":0,\"reason\":\"Try generic unlock\"}")).andExpect(status().isConflict());
  assertThrows(vn.transport.backend.issuance.IssuanceFailure.class,()->vn.transport.backend.travel.TravelService.activeAndNoTravel(db,handle));
  db.update("INSERT INTO card_management(card_handle,status) VALUES(?,'SUSPENDED') ON DUPLICATE KEY UPDATE status='SUSPENDED'",handle);
  assertDoesNotThrow(()->vn.transport.backend.travel.TravelService.activeAndNoTravel(db,handle,true));
  assertThrows(vn.transport.backend.issuance.IssuanceFailure.class,()->vn.transport.backend.travel.TravelService.activeAndNoTravel(db,handle));
  db.update("UPDATE card_management SET status='LOST' WHERE card_handle=?",handle);
  assertThrows(vn.transport.backend.issuance.IssuanceFailure.class,()->vn.transport.backend.travel.TravelService.activeAndNoTravel(db,handle,true));
  var body=new vn.transport.backend.maintenance.MaintenanceService.Request(UUID.randomUUID(),handle,"UNLOCK_PIN",1,null,null,null,null,null);
  mvc.perform(deviceCreditPost("/api/v1/terminal/card-operations/counter",body)).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/terminal/card-operations/counter").with(user("ordinary-user").roles("USER")).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(body))).andExpect(status().isForbidden());
 }
 @Test void resetPinRequiresExactGrantAndProofThenRequiresFirstUsePinChange()throws Exception{
  var card=enrollCredit();String handle=card.card().cardHandle();db.update("UPDATE card_issuances SET pin_change_required=FALSE WHERE card_handle=?",handle);UUID request=UUID.randomUUID();String root="/api/v1/terminal/card-operations/"+request;
  db.update("INSERT INTO card_pin_status(card_handle,remaining_attempts,terminal_id,locked) VALUES(?,0,?,TRUE)",handle,terminal);
  String grant=grants.mintAction(request,terminal,handle,new BridgeGrants.ActionSpec("RESET_PIN",null,null,null,null),actor,session).token();var body=new vn.transport.backend.maintenance.MaintenanceService.Request(request,handle,"RESET_PIN",1,null,null,null,null,null);
  mvc.perform(creditPost("/api/v1/terminal/card-operations/counter",grant,body)).andExpect(status().isOk()).andExpect(jsonPath("kind").value("RESET_PIN"));
  mvc.perform(creditPost("/api/v1/terminal/card-operations/counter",grant,new vn.transport.backend.maintenance.MaintenanceService.Request(UUID.randomUUID(),handle,"RESET_PIN",1,null,null,null,null,null))).andExpect(status().isForbidden());
  mvc.perform(creditPost(root+"/confirm",grant,Map.of())).andExpect(status().isForbidden());String invalid=adminProof(request,grant,card,1,0,0);
  mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex",invalid))).andExpect(status().isConflict());assertFalse(db.queryForObject("SELECT pin_change_required FROM card_issuances WHERE card_handle=?",Boolean.class,handle));
  String proof=adminProof(request,grant,card,1,0,1);for(int retry=0;retry<2;retry++)mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex",proof))).andExpect(status().isOk());
  assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM card_pin_status WHERE card_handle=?",Integer.class,handle));
  mvc.perform(get("/api/v1/terminal/cards/"+handle+"/pin-policy").header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isOk()).andExpect(jsonPath("changeRequired").value(true));
  assertThrows(IssuanceFailure.class,()->vn.transport.backend.issuance.CardPinPolicy.requireChanged(db,handle));
  UUID change=UUID.randomUUID();maintenance.reserve(new vn.transport.backend.maintenance.MaintenanceService.Request(change,handle,"PIN",2,null,null,null,null,null),actor,terminal,false,false);
  maintenance.confirm(change,new vn.transport.backend.maintenance.MaintenanceService.Observation(change,handle,"PIN",3,0,null,null,null,null),actor,terminal);vn.transport.backend.issuance.CardPinPolicy.requireChanged(db,handle);
 }
 @Test void counterAdminRejectsMachineOnlySessionsAndGrantsForOtherActions()throws Exception{
  var card=enrollCredit();UUID request=UUID.randomUUID();String handle=card.card().cardHandle();var reset=new vn.transport.backend.maintenance.MaintenanceService.Request(request,handle,"RESET_PIN",1,null,null,null,null,null);
  for(String path:List.of("/api/v1/terminal/card-operations/counter","/api/v1/terminal/card-operations/"+request+"/counter-authorize","/api/v1/terminal/card-operations/"+request+"/counter-confirm"))mvc.perform(deviceCreditPost(path,Map.of())).andExpect(status().isForbidden());
  String grant=grants.mintAction(request,terminal,handle,new BridgeGrants.ActionSpec("PIN",null,null,null,null),actor,session).token();mvc.perform(creditPost("/api/v1/terminal/card-operations/counter",grant,reset)).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/card-operations/counter").with(user("audit").roles("USER")).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(reset))).andExpect(status().isForbidden());
 }
 @Test void authenticatedPhotoUpdateCommitsExactPreparedPhotoAndDeletesTemporaryCopy()throws Exception{
  var card=enrollCredit();UUID request=UUID.randomUUID();String handle=card.card().cardHandle(),root="/api/v1/terminal/card-operations/"+request;
  var image=new java.awt.image.BufferedImage(3,3,java.awt.image.BufferedImage.TYPE_INT_RGB);var bytes=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(image,"png",bytes);
  var photo=new vn.transport.backend.maintenance.MaintenanceService.PhotoRequest(request,handle,1,Base64.getEncoder().encodeToString(bytes.toByteArray()));
  String prepared=mvc.perform(post("/api/v1/card-photo-requests/counter").session(session).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(photo))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();int length=json.readTree(prepared).path("photoLength").asInt();
  String grant=grants.mintAction(request,terminal,handle,new BridgeGrants.ActionSpec("PHOTO",null,null,null,null),actor,session).token();mvc.perform(creditPost(root+"/claim",grant,Map.of())).andExpect(status().isOk());
  String proof=adminProof(request,grant,card,1,length,0);for(int retry=0;retry<2;retry++)mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex",proof))).andExpect(status().isOk());
  assertEquals(length,maintenance.snapshot(handle).photoLength());assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM operation_request_photos WHERE operation_id=?",Integer.class,request.toString()));
 }
 @Test void authenticatedCounterDeviceCreditsWebIssuedCardWithoutCustomerPin()throws Exception{
  var enrolled=enrollCredit();String handle=enrolled.card().cardHandle();UUID request=UUID.randomUUID();String root="/api/v1/terminal/top-ups/"+request;
  var reserve=new vn.transport.backend.wallet.TopUpService.Request(request,handle,0,0L,100000L);
  mvc.perform(deviceCreditPost("/api/v1/terminal/top-ups/counter",reserve)).andExpect(status().isOk()).andExpect(jsonPath("createdBy").value(TerminalCredentialFilter.deviceActor(terminal)));
  // Staff and devices cannot take over one another's transactions, even at the same counter.
  mvc.perform(deviceCreditPost(root+"/authorize",Map.of("contextHex","00".repeat(24))).session(session)).andExpect(status().isForbidden());
  String context=HexFormat.of().formatHex(java.nio.ByteBuffer.allocate(24).put(new byte[]{1,1}).putShort((short)0).putInt(0).put(new byte[16]).array());
  String authorized=mvc.perform(deviceCreditPost(root+"/authorize",Map.of("contextHex",context))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();byte[] payload=HexFormat.of().parseHex(json.readTree(authorized).path("payloadHex").asText());
  assertArrayEquals(vn.transport.backend.wallet.AesCmac.compute(enrolled.key(),Arrays.copyOf(payload,80)),Arrays.copyOfRange(payload,80,96));
  byte[] receipt=java.nio.ByteBuffer.allocate(31).putLong(request.getMostSignificantBits()).putLong(request.getLeastSignificantBits()).putShort((short)1).putInt(100000).putInt(0).putInt(100000).put((byte)1).array();
  byte[] message=new byte[112];System.arraycopy(payload,0,message,0,80);message[3]='R';System.arraycopy(receipt,0,message,80,31);
  byte[] proof=java.nio.ByteBuffer.allocate(127).put(receipt).put(payload,0,80).put(vn.transport.backend.wallet.AesCmac.compute(enrolled.key(),message)).array();
  mvc.perform(deviceCreditPost(root+"/counter-confirm",Map.of("proofHex","00".repeat(127)))).andExpect(status().isConflict());
  for(int retry=0;retry<2;retry++)mvc.perform(deviceCreditPost(root+"/counter-confirm",Map.of("proofHex",HexFormat.of().formatHex(proof)))).andExpect(status().isOk()).andExpect(jsonPath("status").value("SUCCESS"));
  assertEquals(100000L,db.queryForObject("SELECT balance FROM card_wallets WHERE card_handle=?",Long.class,handle));assertEquals(1,db.queryForObject("SELECT counter FROM card_wallets WHERE card_handle=?",Integer.class,handle));
  String other="CREDIT-OTHER";db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Other counter','QUAY_DICH_VU',?)",other,TerminalBootstrap.hash(key));
  mvc.perform(post(root+"/counter-confirm").with(csrf()).header("X-Terminal-Id",other).header("X-Terminal-Key",key).contentType("application/json").content(json.writeValueAsBytes(Map.of("proofHex",HexFormat.of().formatHex(proof))))).andExpect(status().isForbidden());
 }
 @Test void counterCashCreditNeedsNoCustomerPinAndRequiresAuthenticatedCardProof()throws Exception{
  var enrolled=enrollCredit();var c=enrolled.card();assertTrue(c.pinChangeRequired());UUID request=UUID.randomUUID();String grant=grants.mintTopUp(request,terminal,c.cardHandle(),100000L,actor,session).token();String root="/api/v1/terminal/top-ups/"+request;
  var reserve=new vn.transport.backend.wallet.TopUpService.Request(request,c.cardHandle(),0,0L,100000L);
  var unexpectedPin=json.valueToTree(reserve);((com.fasterxml.jackson.databind.node.ObjectNode)unexpectedPin).put("pin","123456");mvc.perform(creditPost("/api/v1/terminal/top-ups/counter",grant,unexpectedPin)).andExpect(status().isBadRequest());
  mvc.perform(creditPost("/api/v1/terminal/top-ups/counter",grant,reserve)).andExpect(status().isOk()).andExpect(jsonPath("status").value("PENDING"));
  // An enrolled card cannot be credited through the old PIN/terminal-reported path.
  mvc.perform(creditPost("/api/v1/terminal/top-ups",grant,reserve)).andExpect(status().isConflict());
  byte[] nonce=new byte[16];new java.security.SecureRandom().nextBytes(nonce);String context=HexFormat.of().formatHex(java.nio.ByteBuffer.allocate(24).put(new byte[]{1,1}).putShort((short)0).putInt(0).put(nonce).array());
  String authorized=mvc.perform(creditPost(root+"/authorize",grant,Map.of("contextHex",context))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();byte[] payload=HexFormat.of().parseHex(json.readTree(authorized).path("payloadHex").asText());
  assertArrayEquals(vn.transport.backend.wallet.AesCmac.compute(enrolled.key(),Arrays.copyOf(payload,80)),Arrays.copyOfRange(payload,80,96));
  byte[] receipt=java.nio.ByteBuffer.allocate(31).putLong(request.getMostSignificantBits()).putLong(request.getLeastSignificantBits()).putShort((short)1).putInt(100000).putInt(0).putInt(100000).put((byte)1).array();
  byte[] message=new byte[112];System.arraycopy(payload,0,message,0,80);message[3]='R';System.arraycopy(receipt,0,message,80,31);
  byte[] proof=java.nio.ByteBuffer.allocate(127).put(receipt).put(payload,0,80).put(vn.transport.backend.wallet.AesCmac.compute(enrolled.key(),message)).array();byte[] invalid=proof.clone();invalid[126]^=1;
  mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex",HexFormat.of().formatHex(invalid)))).andExpect(status().isConflict());
  assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM card_wallets WHERE card_handle=?",Integer.class,c.cardHandle()));
  var legacy=new vn.transport.backend.wallet.TopUpService.Receipt(request,c.cardHandle(),1,100000L,0L,100000L,"SUCCESS");mvc.perform(creditPost(root+"/confirm",grant,legacy)).andExpect(status().isConflict());
  for(int retry=0;retry<2;retry++)mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex",HexFormat.of().formatHex(proof)))).andExpect(status().isOk()).andExpect(jsonPath("status").value("SUCCESS"));
  assertEquals(100000L,db.queryForObject("SELECT balance FROM card_wallets WHERE card_handle=?",Long.class,c.cardHandle()));assertEquals(1,db.queryForObject("SELECT counter FROM card_wallets WHERE card_handle=?",Integer.class,c.cardHandle()));
  assertEquals(127,db.queryForObject("SELECT OCTET_LENGTH(card_proof) FROM top_up_intents WHERE id=?",Integer.class,request.toString()));
  session.invalidate();mvc.perform(creditPost(root+"/counter-confirm",grant,Map.of("proofHex",HexFormat.of().formatHex(proof)))).andExpect(status().isForbidden());
 }
 @Test void counterCreditRejectsLegacyCardsWrongScopeAndChangedCounter()throws Exception{
  var legacy=confirmedActionCard();UUID legacyId=UUID.randomUUID();String legacyGrant=grants.mintTopUp(legacyId,terminal,legacy.cardHandle(),100000L,actor,session).token();
  mvc.perform(creditPost("/api/v1/terminal/top-ups/counter",legacyGrant,new vn.transport.backend.wallet.TopUpService.Request(legacyId,legacy.cardHandle(),0,0L,100000L))).andExpect(status().isConflict());
  assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM top_up_intents WHERE id=?",Integer.class,legacyId.toString()));
  var enrolled=enrollCredit();UUID request=UUID.randomUUID();String grant=grants.mintTopUp(request,terminal,enrolled.card().cardHandle(),100000L,actor,session).token();
  mvc.perform(creditPost("/api/v1/terminal/top-ups/counter",grant,new vn.transport.backend.wallet.TopUpService.Request(request,enrolled.card().cardHandle(),0,0L,100001L))).andExpect(status().isForbidden());
  mvc.perform(creditPost("/api/v1/terminal/top-ups/counter",grant,new vn.transport.backend.wallet.TopUpService.Request(request,enrolled.card().cardHandle(),0,0L,100000L))).andExpect(status().isOk());
  String wrongContext=HexFormat.of().formatHex(java.nio.ByteBuffer.allocate(24).put(new byte[]{1,1}).putShort((short)1).putInt(0).put(new byte[16]).array());
  mvc.perform(creditPost("/api/v1/terminal/top-ups/"+request+"/authorize",grant,Map.of("contextHex",wrongContext))).andExpect(status().isConflict());
  db.update("UPDATE terminals SET enabled=0 WHERE terminal_id=?",terminal);
  mvc.perform(creditPost("/api/v1/terminal/top-ups/"+request+"/authorize",grant,Map.of("contextHex",wrongContext))).andExpect(status().isForbidden());
 }
 @Test void authorityKeySurvivesRestartAndIsNeverReplacedAfterEnrollment()throws Exception{
  enrollCredit();var restarted=new vn.transport.backend.wallet.CounterTopUpAuthority(db,new vn.transport.backend.wallet.TopUpService(db),"target/test-top-up-authority.key");
  assertEquals(credit.publicKey(terminal),restarted.publicKey(terminal));
  var missing=java.nio.file.Path.of("target/missing-authority-"+UUID.randomUUID()+".key");
  var wrongConfiguration=new vn.transport.backend.wallet.CounterTopUpAuthority(db,new vn.transport.backend.wallet.TopUpService(db),missing.toString());
  assertThrows(IllegalStateException.class,()->wrongConfiguration.publicKey(terminal));assertFalse(java.nio.file.Files.exists(missing));
 }
 @Autowired com.fasterxml.jackson.databind.ObjectMapper json;
 @Autowired vn.transport.backend.pricing.PricingService pricing;
 @Autowired vn.transport.backend.maintenance.MaintenanceService maintenance;
 @Test void preparedProfileGrantOnlyClaimsItsExactOperationAndCannotReadPhotoOrCreateAnother()throws Exception{
  var c=confirmedActionCard();UUID request=UUID.randomUUID();
  maintenance.reserve(new vn.transport.backend.maintenance.MaintenanceService.Request(request,c.cardHandle(),"PROFILE",1,"Updated web profile",LocalDate.of(2001,2,3),1,null,null),actor,null,false,true);
  var action=new BridgeGrants.ActionSpec("PROFILE",null,null,null,null);String g=grants.mintAction(request,terminal,c.cardHandle(),action,actor,session).token();
  String root="/api/v1/terminal/card-operations/"+request;
  mvc.perform(post(root+"/claim").header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isOk()).andExpect(jsonPath("fullName").value("Updated web profile")).andExpect(jsonPath("priorityCode").value(1));
  mvc.perform(get(root).header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isOk());
  for(String path:List.of(root+"/photo","/api/v1/terminal/card-operations/"+UUID.randomUUID(),"/api/v1/terminal/pricing"))mvc.perform(get(path).header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/terminal/card-operations").header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key).contentType("application/json").content("{}")).andExpect(status().isForbidden());
  assertThrows(IssuanceFailure.class,()->grants.mintAction(request,terminal,c.cardHandle(),new BridgeGrants.ActionSpec("PHOTO",null,null,null,null),actor,session));
  assertThrows(IssuanceFailure.class,()->grants.mintAction(UUID.randomUUID(),terminal,c.cardHandle(),action,actor,session));
 }
 @Test void preparedPhotoGrantCanDownloadOnlyItsClaimedPhotoAndConfirmIt()throws Exception{
  var c=confirmedActionCard();UUID request=UUID.randomUUID();var image=new java.awt.image.BufferedImage(2,2,java.awt.image.BufferedImage.TYPE_INT_RGB);var bytes=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(image,"png",bytes);
  var operation=maintenance.preparePhoto(new vn.transport.backend.maintenance.MaintenanceService.PhotoRequest(request,c.cardHandle(),1,Base64.getEncoder().encodeToString(bytes.toByteArray())),actor,false);
  String g=grants.mintAction(request,terminal,c.cardHandle(),new BridgeGrants.ActionSpec("PHOTO",null,null,null,null),actor,session).token();String root="/api/v1/terminal/card-operations/"+request;
  mvc.perform(post(root+"/claim").header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isOk());
  mvc.perform(get(root+"/photo").header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isOk()).andExpect(jsonPath("photoBase64").isString());
  var receipt=new vn.transport.backend.maintenance.MaintenanceService.Observation(request,c.cardHandle(),"PHOTO",2,operation.photoLength(),null,null,null,operation.photoDigest());
  mvc.perform(post(root+"/confirm").header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key).contentType("application/json").content(json.writeValueAsBytes(receipt))).andExpect(status().isOk()).andExpect(jsonPath("status").value("CONFIRMED"));
  assertEquals(2,maintenance.snapshot(c.cardHandle()).revision());
  assertThrows(IssuanceFailure.class,()->grants.mintAction(request,terminal,c.cardHandle(),new BridgeGrants.ActionSpec("PROFILE",null,null,null,null),actor,session));
 }
 private IssuanceService.Card confirmedActionCard(){
  var c=issuance.reserve(UUID.randomUUID(),"Web card action",LocalDate.of(2000,1,1),0,actor,terminal);
  issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),c.priorityCode()),actor,terminal);
  return c;
 }
 @Test void readPassGrantOnlyReadsPricingAndEndsWithWebSession()throws Exception{
  var c=confirmedActionCard();UUID request=UUID.randomUUID();
  String g=grants.mintAction(request,terminal,c.cardHandle(),new BridgeGrants.ActionSpec("READ_PASS",null,null,null,null),actor,session).token();
  for(String path:List.of("/api/v1/terminal/pricing","/api/v1/terminal/bridge/action-authorizations/"+request))mvc.perform(get(path).header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isOk());
  for(String path:List.of("/api/v1/terminal/card-operations","/api/v1/terminal/top-ups","/api/v1/terminal/travel-intents"))mvc.perform(post(path).header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key).contentType("application/json").content("{}")).andExpect(status().isForbidden());
  session.invalidate();assertThrows(IssuanceFailure.class,()->grants.check(g,terminal,"GET","/api/v1/terminal/pricing"));
 }
 @Test void pinGrantCannotChangeProfileOtherCardOrOtherRequest()throws Exception{
  var c=confirmedActionCard();UUID request=UUID.randomUUID();String g=grants.mintAction(request,terminal,c.cardHandle(),new BridgeGrants.ActionSpec("PIN",null,null,null,null),actor,session).token();
  var body=json.createObjectNode().put("id",request.toString()).put("cardHandle",c.cardHandle()).put("kind","PIN").put("expectedRevision",1);
  for(var invalid:List.of(body.deepCopy().put("kind","PROFILE"),body.deepCopy().put("cardHandle","0".repeat(32)),body.deepCopy().put("id",UUID.randomUUID().toString())))mvc.perform(post("/api/v1/terminal/card-operations").header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key).contentType("application/json").content(json.writeValueAsBytes(invalid))).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/terminal/card-operations").header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key).contentType("application/json").content(json.writeValueAsBytes(body))).andExpect(status().isOk()).andExpect(jsonPath("kind").value("PIN"));
  mvc.perform(get("/api/v1/terminal/travel-intents/"+request).header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isForbidden());
 }
 @Test void passGrantBindsSelectedProductPricePaymentAndStart()throws Exception{
  var c=confirmedActionCard();UUID request=UUID.randomUUID();var start=LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));var quote=vn.transport.backend.pricing.PricingService.quote(pricing.current(),"RENEW",1,0);
  String g=grants.mintAction(request,terminal,c.cardHandle(),new BridgeGrants.ActionSpec("PASS",1,start,false,(long)quote.payable()),actor,session).token();
  var r=new vn.transport.backend.travel.TravelService.Request(request,c.cardHandle(),0,0L,"RENEW",1,0,start,true,false,true,start,quote);
  com.fasterxml.jackson.databind.node.ObjectNode body=json.valueToTree(r);
  var changedPrice=body.deepCopy();((com.fasterxml.jackson.databind.node.ObjectNode)changedPrice.get("pricing")).put("payable",quote.payable()+1);
  for(var invalid:List.of(body.deepCopy().put("route",2),body.deepCopy().put("requestedStart",start.plusDays(1).toString()),body.deepCopy().put("feeConfirmed",true),changedPrice))mvc.perform(post("/api/v1/terminal/travel-intents").header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key).contentType("application/json").content(json.writeValueAsBytes(invalid))).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/terminal/travel-intents").header("X-Bridge-Grant",g).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key).contentType("application/json").content(json.writeValueAsBytes(body))).andExpect(status().isOk()).andExpect(jsonPath("status").value("PENDING"));
  assertThrows(IssuanceFailure.class,()->grants.mintAction(request,terminal,c.cardHandle(),new BridgeGrants.ActionSpec("PASS",2,start,false,(long)quote.payable()),actor,session));
 }
 @Test void actionGrantMintRequiresCsrfScopeAndRejectsPinPayload()throws Exception{
  var c=confirmedActionCard();var body=json.createObjectNode().put("requestId",UUID.randomUUID().toString()).put("terminalId",terminal).put("cardHandle",c.cardHandle());body.putObject("action").put("kind","PIN");
  mvc.perform(post("/api/v1/bridge/action-grants").session(session).contentType("application/json").content(json.writeValueAsBytes(body))).andExpect(status().isForbidden());
  mvc.perform(post("/api/v1/bridge/action-grants").session(session).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(body))).andExpect(status().isOk());
  mvc.perform(post("/api/v1/bridge/action-grants").session(session).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(body.deepCopy().put("pin","123456")))).andExpect(status().isBadRequest());
  mvc.perform(post("/api/v1/bridge/action-grants").with(user("audit").roles("USER")).with(csrf()).contentType("application/json").content(json.writeValueAsBytes(body))).andExpect(status().isForbidden());
 }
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
  assertNotNull(grants.mintTopUp(UUID.randomUUID(),terminal,c.cardHandle(),1L,actor,session));
  db.update("UPDATE terminals SET role='TRAM_XE_BUYT' WHERE terminal_id=?",terminal);assertThrows(IssuanceFailure.class,()->grants.mintTopUp(UUID.randomUUID(),terminal,c.cardHandle(),1L,actor,session));
  mvc.perform(post("/api/v1/bridge/top-up-grants").with(user("audit").roles("USER")).with(csrf()).contentType("application/json").content("{\"pin\":\"123456\"}")).andExpect(status().isForbidden());
 }
 @Autowired JdbcTemplate db;@Autowired IssuanceService issuance;@Autowired BridgeGrants grants;@Autowired MockMvc mvc;
 final String actor="bridge_staff",terminal="BRIDGE-TEST",key="f".repeat(64);MockHttpSession session;UUID id;String token;
 @BeforeEach void setup(){assertEquals("transport_admin_test",db.queryForObject("SELECT DATABASE()",String.class));db.update("INSERT IGNORE INTO users(username,display_name,password_hash,enabled) VALUES(?,'Bridge fixture','unused',1)",actor);db.update("INSERT IGNORE INTO user_roles(user_id,role_name) SELECT id,'ADMIN' FROM users WHERE username=?",actor);db.update("INSERT IGNORE INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Bridge test','QUAY_DICH_VU',?)",terminal,TerminalBootstrap.hash(key));id=UUID.fromString(issuance.prepareWeb(UUID.randomUUID(),"Bridge",LocalDate.of(2000,1,1),0,null,actor).id());session=new MockHttpSession();session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,new SecurityContextImpl(new UsernamePasswordAuthenticationToken(actor,null,List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))));token=grants.mint(id,terminal,actor,session).token();}
 @Test void validGrantAndTerminalKeyAuthorizeOnlyTheBoundIssuanceWithoutCookieCsrf()throws Exception{mvc.perform(get("/api/v1/terminal/issuances/"+id+"/request").header("X-Bridge-Grant",token).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isOk()).andExpect(jsonPath("createdBy").value(actor));mvc.perform(post("/api/v1/terminal/issuances/"+id+"/claim").header("X-Bridge-Grant",token).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isOk());}
 @Test void grantCannotListOtherCardsOrCreateOperationsOrUseOtherIssuance()throws Exception{for(String path:List.of("/api/v1/cards","/api/v1/admin/users","/api/v1/terminal/issuances/"+UUID.randomUUID()+"/request")){mvc.perform(get(path).header("X-Bridge-Grant",token).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key)).andExpect(status().isForbidden());}mvc.perform(post("/api/v1/terminal/card-operations").header("X-Bridge-Grant",token).header("X-Terminal-Id",terminal).header("X-Terminal-Key",key).contentType("application/json").content("{}")).andExpect(status().isForbidden());}
 @Test void wrongKeyInvalidatedWebSessionRevokedGrantAndDisabledStaffAreDenied()throws Exception{String path="/api/v1/terminal/issuances/"+id+"/request";mvc.perform(get(path).header("X-Bridge-Grant",token).header("X-Terminal-Id",terminal).header("X-Terminal-Key","a".repeat(64))).andExpect(status().isForbidden());db.update("UPDATE users SET enabled=0 WHERE username=?",actor);assertThrows(IssuanceFailure.class,()->grants.check(token,terminal,"GET",path));db.update("UPDATE users SET enabled=1 WHERE username=?",actor);session.invalidate();assertThrows(IssuanceFailure.class,()->grants.check(token,terminal,"GET",path));grants.revoke(token);assertThrows(IssuanceFailure.class,()->grants.check(token,terminal,"GET",path));}
 @Test void browserMintStillRequiresStaffCsrfAndRejectsPinField()throws Exception{String request="{\"issuanceId\":\""+id+"\",\"terminalId\":\""+terminal+"\"}";mvc.perform(post("/api/v1/bridge/grants").session(session).contentType("application/json").content(request)).andExpect(status().isForbidden());mvc.perform(post("/api/v1/bridge/grants").session(session).with(csrf()).contentType("application/json").content(request)).andExpect(status().isOk());mvc.perform(post("/api/v1/bridge/grants").session(session).with(csrf()).contentType("application/json").content(request.substring(0,request.length()-1)+",\"pin\":\"123456\"}")).andExpect(status().isBadRequest());}
}
