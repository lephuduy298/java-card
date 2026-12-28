package vn.transport.backend;

import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.issuance.*;
import vn.transport.backend.maintenance.MaintenanceService;
import vn.transport.backend.travel.TravelService;
import vn.transport.backend.wallet.TopUpService;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Transactional
class FirstUsePinIntegrationTest {
 @Autowired JdbcTemplate db;@Autowired IssuanceService issuance;@Autowired MaintenanceService maintenance;
 @Autowired TopUpService topups;@Autowired TravelService travel;@Autowired MockMvc mvc;
 @Autowired CardPinStatusService pinStatus;
 static final String ACTOR="first_pin_staff",COUNTER="FIRST-PIN-COUNTER",BUS="FIRST-PIN-BUS",KEY="b".repeat(64);
 @BeforeEach void setup(){
  assertEquals("transport_admin_test",db.queryForObject("SELECT DATABASE()",String.class));
  for(String id:List.of(COUNTER,BUS))db.update("INSERT IGNORE INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'First PIN',?,?)",id,id.equals(COUNTER)?"QUAY_DICH_VU":"TRAM_XE_BUYT",TerminalBootstrap.hash(KEY));
 }
 IssuanceService.Card issue(boolean web){
  var c=web?issuance.prepareWeb(UUID.randomUUID(),"Nguyễn Văn An",LocalDate.of(2000,1,1),0,null,ACTOR)
   :issuance.reserve(UUID.randomUUID(),"Nguyễn Văn An",LocalDate.of(2000,1,1),0,ACTOR,COUNTER);
  if(web)issuance.claim(UUID.fromString(c.id()),ACTOR,COUNTER);
  return issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),c.priorityCode()),ACTOR,COUNTER);
 }
 MaintenanceService.Operation reservePin(IssuanceService.Card c){return maintenance.reserve(new MaintenanceService.Request(UUID.randomUUID(),c.cardHandle(),"PIN",1,null,null,null,0,null),ACTOR,COUNTER,false,false);}
 MaintenanceService.Observation pinObservation(MaintenanceService.Operation operation,int revision){return new MaintenanceService.Observation(operation.id(),operation.cardHandle(),"PIN",revision,0,null,null,null,null);}
 void rejected(Runnable action){assertEquals("PIN_CHANGE_REQUIRED",assertThrows(IssuanceFailure.class,action::run).code);}

 @Test void newWebsiteCardsRequireChangeWhileExistingIssuanceFlowKeepsItsPolicy(){
  var fresh=issue(true);assertTrue(fresh.pinChangeRequired());assertTrue(CardPinPolicy.required(db,fresh.cardHandle()));
  assertFalse(issue(false).pinChangeRequired());
  assertTrue(issuance.prepareWeb(UUID.fromString(fresh.clientRequestId()),fresh.fullName(),fresh.birthDate(),0,null,ACTOR).pinChangeRequired());
 }
 @Test void initialPinBlocksMoneyTravelAndProfileChangesBeforeAnyWriteIsReserved(){
  var c=issue(true);String h=c.cardHandle();
  rejected(()->topups.reserve(new TopUpService.Request(UUID.randomUUID(),h,0,0L,100000L),ACTOR,COUNTER,false));
  rejected(()->travel.reserve(new TravelService.Request(UUID.randomUUID(),h,0,0L,"TRIP",1,1,LocalDate.of(2026,12,2),true,false),ACTOR,BUS,false));
  rejected(()->travel.reserve(new TravelService.Request(UUID.randomUUID(),h,0,0L,"RENEW",1,0,LocalDate.of(2026,12,2),false,true),ACTOR,COUNTER,false));
  rejected(()->maintenance.reserve(new MaintenanceService.Request(UUID.randomUUID(),h,"PROFILE",1,"Updated",c.birthDate(),0,0,null),ACTOR,COUNTER,false,false));
  assertEquals(0,db.queryForObject("SELECT (SELECT COUNT(*) FROM card_operations WHERE card_handle=?)+(SELECT COUNT(*) FROM top_up_intents WHERE card_handle=?)+(SELECT COUNT(*) FROM travel_intents WHERE card_handle=?)",Integer.class,h,h,h));
 }
 @Test void onlyConfirmedPinChangeClearsTheRequirementAndRetryNeverReactivatesIt(){
  var c=issue(true);var operation=reservePin(c);
  pinStatus.observe(c.cardHandle(),new CardPinStatusService.Observation(2,0),COUNTER);
  assertTrue(CardPinPolicy.required(db,c.cardHandle()));
  assertThrows(IssuanceFailure.class,()->maintenance.confirm(operation.id(),pinObservation(operation,3),ACTOR,COUNTER));
  assertTrue(CardPinPolicy.required(db,c.cardHandle()));
  var observed=pinObservation(operation,2);maintenance.confirm(operation.id(),observed,ACTOR,COUNTER);
  assertTrue(((CardPinStatusService.Snapshot)pinStatus.read(c.cardHandle()).get("snapshot")).blocked());
  pinStatus.observe(c.cardHandle(),new CardPinStatusService.Observation(2,0),COUNTER);
  assertFalse(CardPinPolicy.required(db,c.cardHandle()));
  maintenance.confirm(operation.id(),observed,ACTOR,COUNTER);
  assertTrue(((CardPinStatusService.Snapshot)pinStatus.read(c.cardHandle()).get("snapshot")).blocked());
  assertFalse(issuance.prepareWeb(UUID.fromString(c.clientRequestId()),c.fullName(),c.birthDate(),0,null,ACTOR).pinChangeRequired());
  assertEquals("CARD_LOCKED",assertThrows(IssuanceFailure.class,()->topups.reserve(new TopUpService.Request(UUID.randomUUID(),c.cardHandle(),0,0L,100000L),ACTOR,COUNTER,false)).code);
 }
 @Test void stationsAndCountersCanReadOnlyThePolicyUsingValidDeviceCredentials()throws Exception{
  var c=issue(true);String path="/api/v1/terminal/cards/"+c.cardHandle()+"/pin-policy";
  mvc.perform(get(path)).andExpect(status().isForbidden());
  for(String terminal:List.of(COUNTER,BUS))mvc.perform(get(path).header("X-Terminal-Id",terminal).header("X-Terminal-Key",KEY))
   .andExpect(status().isOk()).andExpect(jsonPath("cardHandle").value(c.cardHandle())).andExpect(jsonPath("changeRequired").value(true))
   .andExpect(jsonPath("pin").doesNotExist()).andExpect(jsonPath("fullName").doesNotExist());
  assertTrue(CardPinPolicy.required(db,c.cardHandle()));
 }
}
