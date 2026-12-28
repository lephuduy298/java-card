package vn.transport.desktop;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import com.sun.net.httpserver.HttpServer;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.net.*;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.model.TravelReceipt;
import vn.transport.desktop.persistence.IssuanceJournal;

class TravelServiceTest {
 @TempDir Path temporary;HttpServer server;BackendClient backend;ObjectNode intent;boolean loseAck;int confirms;String stationRole="TRAM_XE_BUYT";
 final ObjectMapper json=new ObjectMapper().registerModule(new JavaTimeModule()).disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
 final String handle="a".repeat(32);final LocalDate date=LocalDate.of(2026,12,2);
 @BeforeEach void setup()throws Exception {
  server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);server.createContext("/",e->{try{
   if(AttemptHttpFixture.begin(e))return;
   String path=e.getRequestURI().getPath();int status=200;JsonNode body=json.createObjectNode();
   if(path.endsWith("/csrf"))body=json.valueToTree(Map.of("token","test"));
   else if(path.endsWith("/terminal/context"))body=json.valueToTree(Map.of("terminalId","TEST-COUNTER","actor","staff","role",stationRole));
   else if(path.endsWith("/pin-policy"))body=json.valueToTree(Map.of("cardHandle",handle,"changeRequired",false));
   else if(path.endsWith("/terminal/pricing"))body=json.valueToTree(PricingClientTest.policy());
   else if(path.endsWith("/login"))body=json.valueToTree(Map.of("username","staff","roles",List.of("ADMIN")));
   else if(path.endsWith("/confirm")){
    JsonNode r=json.readTree(e.getRequestBody());r.fields().forEachRemaining(f->intent.set(f.getKey(),f.getValue()));intent.put("status",r.path("result").asText());body=intent;confirms++;
    if(loseAck){loseAck=false;status=503;body=json.valueToTree(Map.of("message","lost ACK"));}
   }else if(path.endsWith("/travel-intents")&&e.getRequestMethod().equals("POST")){
    intent=(ObjectNode)json.readTree(e.getRequestBody());intent.put("status","PENDING").put("createdBy","staff").put("terminalId","TEST-COUNTER").put("fee",intent.path("kind").asText().equals("RENEW")?(intent.path("pricing").isObject()?intent.path("pricing").path("payable").asInt():TravelService.fee(intent.path("route").asInt())):0);body=intent;
   }else if(intent!=null)body=intent;else{status=404;body=json.valueToTree(Map.of("message","not found"));}
   byte[] bytes=json.writeValueAsBytes(body);e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(status,bytes.length);e.getResponseBody().write(bytes);
  }catch(Exception ex){e.sendResponseHeaders(500,-1);}finally{e.close();}});server.start();
  Path credentials=temporary.resolve("terminal.properties");Files.writeString(credentials,"terminal.id=TEST-COUNTER\nterminal.key="+"a".repeat(64));backend=new BackendClient("http://127.0.0.1:"+server.getAddress().getPort(),credentials);backend.login("staff","password".toCharArray());
 }
 @AfterEach void stop(){server.stop(0);}
 TravelRequest request(UUID id,boolean allow){return new TravelRequest(id,handle,0,50000,"TRIP",1,1,date,allow,false);}
 String identity(){return "02"+handle+"01".repeat(16)+"9000";}
 void remote(TravelRequest request){intent=json.valueToTree(request);intent.put("status","UNKNOWN").put("createdBy","staff").put("terminalId","TEST-COUNTER").put("fee",request.kind().equals("RENEW")?(request.pricing()==null?TravelService.fee(request.route()):request.pricing().payable()):0);}
 @Test void rejectedPassDoesNotAutomaticallyCreateWalletPayment()throws Exception {
  UUID id=UUID.randomUUID();var script=new CardClientTest.Script(identity(),"0201050F9000","9000","00000000C3509000",identity(),TravelClientTest.receipt(id,1,2,1,1,false,0,50000,50000,2,2,0,null,null),"9000");
  try(var j=new IssuanceJournal(temporary.resolve("journal.sqlite"))){j.startTravel(id,json.writeValueAsString(request(id,false)),backend.base(),backend.actor(),backend.terminalId());var result=new TravelService(new CardClient(script),backend,j).recover("123456".toCharArray());assertEquals("REJECTED",result.status());assertEquals("NO_PASS",result.reason());assertNull(j.pending());}
  assertEquals(1,script.commands.stream().filter(c->c.getINS()==0x64).count());assertEquals(1,confirms);
 }
 @Test void lostCardResultIsReadWithoutReplayingTrip()throws Exception {
  UUID id=UUID.randomUUID();var r=request(id,true);remote(r);var script=new CardClientTest.Script(identity(),"0201050F9000","9000",TravelClientTest.receipt(id,1,2,1,1,true,8000,50000,42000,1,0,0,null,null),"9000");
  try(var j=new IssuanceJournal(temporary.resolve("journal.sqlite"))){j.startTravel(id,json.writeValueAsString(r),backend.base(),backend.actor(),backend.terminalId());j.state(id,"RESERVED");j.state(id,"WRITE_STARTED");assertEquals(42000,new TravelService(new CardClient(script),backend,j).recover("123456".toCharArray()).balanceAfter());assertNull(j.pending());}
  assertEquals(0,script.commands.stream().filter(c->c.getINS()==0x64||c.getINS()==0x65).count());
 }
 @Test void outboxSurvivesLostHttpAckAndNeedsNoCardOrPin()throws Exception {
  UUID id=UUID.randomUUID();var request=request(id,true);remote(request);loseAck=true;Path file=temporary.resolve("journal.sqlite");var script=new CardClientTest.Script();
  try(var j=new IssuanceJournal(file)){j.startTravel(id,json.writeValueAsString(request),backend.base(),backend.actor(),backend.terminalId());j.state(id,"RESERVED");j.state(id,"WRITE_STARTED");j.saveTravelReceipt(id,json.writeValueAsString(new TravelReceipt(id,1,"TRIP",1,1,date,true,8000,50000,42000,"SUCCESS","OK",0,null,null)));assertThrows(BackendClient.Failure.class,()->new TravelService(new CardClient(script),backend,j).recover(new char[0]));assertNotNull(j.pending());}
  try(var j=new IssuanceJournal(file)){assertEquals("SUCCESS",new TravelService(new CardClient(script),backend,j).recover(new char[0]).status());assertNull(j.pending());}assertTrue(script.commands.isEmpty());assertEquals(2,confirms);
 }
 @Test void stationReadsWalletAndPassWithoutPresentingPin()throws Exception {
  var script=new CardClientTest.Script("0201051F9000",identity(),"00000000C350"+"00".repeat(9)+"9000",identity(),"9000");
  try(var j=new IssuanceJournal(temporary.resolve("station.sqlite"))){var value=new TravelService(new CardClient(script),backend,j).readStation();assertEquals(handle,value.cardHandle());assertEquals(50000,value.wallet().balance());}
  assertEquals(List.of(0x10,0x12,0x67,0x12,0x11),script.commands.stream().map(c->c.getINS()).toList());
 }
 @Test void stationRecoveryUsesOnlyTravelCommandsAndKeepsJournalSemantics()throws Exception {
  UUID id=UUID.randomUUID();var r=request(id,false);remote(r);
  var script=new CardClientTest.Script(identity(),"0201051F9000","00000000C350"+"00".repeat(9)+"9000",identity(),TravelClientTest.receipt(id,1,2,1,1,false,0,50000,50000,2,2,0,null,null),"9000");
  try(var j=new IssuanceJournal(temporary.resolve("station.sqlite"))){j.startTravel(id,json.writeValueAsString(r),backend.base(),backend.actor(),backend.terminalId());assertEquals("REJECTED",new TravelService(new CardClient(script),backend,j).recoverTrip().status());assertNull(j.pending());}
  assertEquals(1,script.commands.stream().filter(c->c.getINS()==0x68).count());assertTrue(script.commands.stream().noneMatch(c->c.getINS()==0x20||c.getINS()==0x65));
 }
 @Test void stationCannotRecoverAnotherRoute()throws Exception {
  UUID id=UUID.randomUUID();var r=request(id,false);stationRole="TRAM_TAU_DIEN";var script=new CardClientTest.Script();
  try(var j=new IssuanceJournal(temporary.resolve("station.sqlite"))){j.startTravel(id,json.writeValueAsString(r),backend.base(),backend.actor(),backend.terminalId());assertThrows(IllegalStateException.class,()->new TravelService(new CardClient(script),backend,j).recoverTrip());assertNotNull(j.pending());}
  assertTrue(script.commands.isEmpty());
 }
 @Test void stationCannotRecoverRenewal()throws Exception {
  UUID id=UUID.randomUUID();var r=new TravelRequest(id,handle,0,50000,"RENEW",1,0,date,false,true);var script=new CardClientTest.Script();
  try(var j=new IssuanceJournal(temporary.resolve("station.sqlite"))){j.startTravel(id,json.writeValueAsString(r),backend.base(),backend.actor(),backend.terminalId());assertThrows(IllegalStateException.class,()->new TravelService(new CardClient(script),backend,j).recoverTrip());assertNotNull(j.pending());}
  assertTrue(script.commands.isEmpty());
 }
 @Test void newPassCannotChooseCashAndPinIsWipedBeforeAnyCardCommand()throws Exception{
  var script=new CardClientTest.Script();char[] pin="123456".toCharArray();try(var j=new IssuanceJournal(temporary.resolve("cash-refused.sqlite"))){
   var error=assertThrows(IllegalArgumentException.class,()->new TravelService(new CardClient(script),backend,j).submit(handle,"RENEW",1,0,date,false,true,pin));assertEquals("Vé tháng chỉ thanh toán bằng số dư ví.",error.getMessage());assertNull(j.pending());
  }assertArrayEquals(new char[6],pin);assertTrue(script.commands.isEmpty());assertNull(intent);
 }
 @Test void unwrittenLegacyCashIntentIsRetainedAndCannotWrite()throws Exception{
  UUID id=UUID.randomUUID();var request=new TravelRequest(id,handle,0,50000,"RENEW",1,0,date,false,true);var script=new CardClientTest.Script();
  try(var j=new IssuanceJournal(temporary.resolve("cash-prewrite.sqlite"))){j.startTravel(id,json.writeValueAsString(request),backend.base(),backend.actor(),backend.terminalId());var service=new TravelService(new CardClient(script),backend,j);assertThrows(IllegalStateException.class,()->service.recover("123456".toCharArray()));assertEquals(id,j.pending().requestId());assertEquals("PREPARING",j.pending().state());}assertTrue(script.commands.isEmpty());
 }
 @Test void stationLostResponseReadsReceiptWithoutReplayingTrip()throws Exception {
  UUID id=UUID.randomUUID();var r=request(id,true);remote(r);
  var script=new CardClientTest.Script(identity(),"0201051F9000",TravelClientTest.receipt(id,1,2,1,1,true,8000,50000,42000,1,0,0,null,null),"9000");
  try(var j=new IssuanceJournal(temporary.resolve("station.sqlite"))){j.startTravel(id,json.writeValueAsString(r),backend.base(),backend.actor(),backend.terminalId());j.state(id,"RESERVED");j.state(id,"WRITE_STARTED");assertEquals(42000,new TravelService(new CardClient(script),backend,j).recoverTrip().balanceAfter());assertNull(j.pending());}
  assertEquals(1,script.commands.stream().filter(c->c.getINS()==0x69).count());assertTrue(script.commands.stream().noneMatch(c->c.getINS()==0x68||c.getINS()==0x20));
 }
 @Test void oldAppletNeverReceivesPinOrStationWrite()throws Exception {
  var script=new CardClientTest.Script("0201050F9000","9000");
  try(var j=new IssuanceJournal(temporary.resolve("station.sqlite"))){assertThrows(IllegalStateException.class,()->new TravelService(new CardClient(script),backend,j).readStation());}
  assertEquals(List.of(0x10,0x11),script.commands.stream().map(c->c.getINS()).toList());
 }
 TravelRequest monthly(UUID id){return new TravelRequest(id,handle,1,500000,"RENEW",1,0,date,true,false);}
 TravelReceipt monthlyReceipt(UUID id){return new TravelReceipt(id,2,"RENEW",1,0,date,true,200000,500000,300000,"SUCCESS","OK",1,date,date.plusDays(29));}
 @Test void walletMonthlyRecoveryBeforeWriteUsesPaymentFlagAndDebitsOnce()throws Exception{
  UUID id=UUID.randomUUID();var r=monthly(id);remote(r);
  var script=new CardClientTest.Script("0201057F9000",identity(),"0201057F9000","9000","00010007A1209000",identity(),TravelClientTest.receipt(id,2,3,1,0,true,200000,500000,300000,1,0,1,date,date.plusDays(29)),"9000");
  try(var j=new IssuanceJournal(temporary.resolve("monthly.sqlite"))){j.startTravel(id,json.writeValueAsString(r),backend.base(),backend.actor(),backend.terminalId());j.state(id,"RESERVED");assertEquals(300000,new TravelService(new CardClient(script),backend,j).recover("123456".toCharArray()).balanceAfter());assertNull(j.pending());}
  var writes=script.commands.stream().filter(c->c.getINS()==0x65).toList();assertEquals(1,writes.size());assertEquals(24,writes.getFirst().getNc());assertEquals(1,writes.getFirst().getData()[23]);assertEquals(1,confirms);
 }
 @Test void walletMonthlyLostCardResultOnlyReadsReceipt()throws Exception{
  UUID id=UUID.randomUUID();var r=monthly(id);remote(r);
  var script=new CardClientTest.Script(identity(),"0201057F9000","9000",TravelClientTest.receipt(id,2,3,1,0,true,200000,500000,300000,1,0,1,date,date.plusDays(29)),"9000");
  try(var j=new IssuanceJournal(temporary.resolve("monthly.sqlite"))){j.startTravel(id,json.writeValueAsString(r),backend.base(),backend.actor(),backend.terminalId());j.state(id,"RESERVED");j.state(id,"WRITE_STARTED");assertEquals(300000,new TravelService(new CardClient(script),backend,j).recover("123456".toCharArray()).balanceAfter());assertNull(j.pending());}
  assertTrue(script.commands.stream().noneMatch(c->c.getINS()==0x65));assertEquals(1,script.commands.stream().filter(c->c.getINS()==0x66).count());
 }
 @Test void walletMonthlyLostBackendAckNeedsNoCardAndDoesNotDoubleDebit()throws Exception{
  UUID id=UUID.randomUUID();var r=monthly(id);remote(r);loseAck=true;var script=new CardClientTest.Script();
  try(var j=new IssuanceJournal(temporary.resolve("monthly.sqlite"))){j.startTravel(id,json.writeValueAsString(r),backend.base(),backend.actor(),backend.terminalId());j.state(id,"RESERVED");j.state(id,"WRITE_STARTED");j.saveTravelReceipt(id,json.writeValueAsString(monthlyReceipt(id)));var service=new TravelService(new CardClient(script),backend,j);assertThrows(BackendClient.Failure.class,()->service.recover(new char[0]));assertNotNull(j.pending());assertEquals(300000,service.recover(new char[0]).balanceAfter());assertNull(j.pending());}
  assertEquals(2,confirms);assertTrue(script.commands.isEmpty());
 }
 @Test void oldAppletBlocksWalletMonthlyBeforeReserveJournalOrPin()throws Exception{
  var script=new CardClientTest.Script("0201053F9000");
  try(var j=new IssuanceJournal(temporary.resolve("monthly.sqlite"))){var service=new TravelService(new CardClient(script),backend,j);assertTrue(assertThrows(IllegalStateException.class,()->service.submit(handle,"RENEW",1,0,date,true,false,"123456".toCharArray())).getMessage().contains("CAP"));assertNull(j.pending());assertNull(intent);}
  assertEquals(List.of(0x10),script.commands.stream().map(c->c.getINS()).toList());
 }
 @Test void monthlyOutboxCannotConfirmChangedPaymentMode()throws Exception{
  UUID id=UUID.randomUUID();var r=monthly(id);remote(r);intent.put("allowWallet",false).put("feeConfirmed",true);var script=new CardClientTest.Script();
  try(var j=new IssuanceJournal(temporary.resolve("monthly.sqlite"))){j.startTravel(id,json.writeValueAsString(r),backend.base(),backend.actor(),backend.terminalId());j.state(id,"RESERVED");j.state(id,"WRITE_STARTED");j.saveTravelReceipt(id,json.writeValueAsString(monthlyReceipt(id)));assertThrows(IllegalStateException.class,()->new TravelService(new CardClient(script),backend,j).recover(new char[0]));assertNotNull(j.pending());}
  assertEquals(0,confirms);assertTrue(script.commands.isEmpty());
 }
 TravelRequest scheduled(UUID id){return new TravelRequest(id,handle,1,500000,"RENEW",2,0,date,true,false,true);}
 List<vn.transport.desktop.model.PassPeriod> scheduledPasses(){return List.of(ScheduledPassTest.p(1,"2026-12-02","2026-12-31"),ScheduledPassTest.p(2,"2026-12-02","2026-12-31"));}
 @Test void scheduledLostCardResponseReadsReceiptWithoutRepeatingFinancialWrite()throws Exception{
  UUID id=UUID.randomUUID();var r=scheduled(id);remote(r);var passes=scheduledPasses();
  var script=new CardClientTest.Script(identity(),"020105FF9000","9000",ScheduledPassTest.receipt(id,2,3,2,true,300000,500000,200000,1,0,passes),"9000");
  try(var j=new IssuanceJournal(temporary.resolve("scheduled.sqlite"))){j.startTravel(id,json.writeValueAsString(r),backend.base(),backend.actor(),backend.terminalId());j.state(id,"RESERVED");j.state(id,"WRITE_STARTED");var result=new TravelService(new CardClient(script),backend,j).recover("123456".toCharArray());assertEquals(passes,result.passes());assertEquals(200000,result.balanceAfter());assertNull(j.pending());}
  assertTrue(script.commands.stream().noneMatch(c->Set.of(0x65,0x7B,0x7C,0x7E).contains(c.getINS())));assertEquals(1,confirms);
 }
 @Test void scheduledLostHttpAckUsesPersistedFullCalendarWithoutCardOrPin()throws Exception{
  UUID id=UUID.randomUUID();var r=scheduled(id);remote(r);loseAck=true;var script=new CardClientTest.Script();var passes=scheduledPasses();
  try(var j=new IssuanceJournal(temporary.resolve("scheduled.sqlite"))){j.startTravel(id,json.writeValueAsString(r),backend.base(),backend.actor(),backend.terminalId());j.state(id,"RESERVED");j.state(id,"WRITE_STARTED");j.saveTravelReceipt(id,json.writeValueAsString(new TravelReceipt(id,2,"RENEW",2,0,date,true,300000,500000,200000,"SUCCESS","OK",1,date,date.plusDays(29),passes)));var service=new TravelService(new CardClient(script),backend,j);assertThrows(BackendClient.Failure.class,()->service.recover(new char[0]));assertNotNull(j.pending());assertEquals(passes,service.recover(new char[0]).passes());assertNull(j.pending());}
  assertTrue(script.commands.isEmpty());assertEquals(2,confirms);
 }
 @Test void changedSnapshotCannotBuyADifferentPeriodThanThePreview()throws Exception{
  var script=new CardClientTest.Script("020105FF9000",identity(),"020105FF9000","9000","00020007A1209000","9000");
  var preview=new TravelService.Readback(handle,new vn.transport.desktop.model.WalletState(1,500000),vn.transport.desktop.model.PassState.scheduled(scheduledPasses()));
  try(var j=new IssuanceJournal(temporary.resolve("stale-preview.sqlite"))){var service=new TravelService(new CardClient(script),backend,j);assertTrue(assertThrows(IllegalStateException.class,()->service.buyPass(preview,3,date,false,"123456".toCharArray())).getMessage().contains("đã thay đổi"));assertNull(j.pending());assertNull(intent);}
  assertTrue(script.commands.stream().noneMatch(c->Set.of(0x65,0x7B).contains(c.getINS())));assertEquals(0,confirms);
 }
 @Test void oldAppletRejectsChosenStartBeforePinJournalOrReservation()throws Exception{
  var script=new CardClientTest.Script("020105FF9000",identity(),"6D00","9000");var preview=new TravelService.Readback(handle,new vn.transport.desktop.model.WalletState(1,500000),vn.transport.desktop.model.PassState.scheduled(scheduledPasses()));
  try(var j=new IssuanceJournal(temporary.resolve("old-custom.sqlite"))){var service=new TravelService(new CardClient(script),backend,j);assertTrue(assertThrows(IllegalStateException.class,()->service.buyPass(preview,3,date,false,"123456".toCharArray(),date.plusDays(40))).getMessage().contains("CAP"));assertNull(j.pending());assertNull(intent);}
  assertTrue(script.commands.stream().noneMatch(c->Set.of(0x20,0x7B,0x7F).contains(c.getINS())));
 }
 @Test void chosenStartOutboxSurvivesLostAckAndPreservesTheExactDate()throws Exception{
  UUID id=UUID.randomUUID();LocalDate chosen=date.plusDays(50);var r=new TravelRequest(id,handle,1,500000,"RENEW",2,0,date,true,false,true,chosen);remote(r);loseAck=true;var script=new CardClientTest.Script();
  var passes=List.of(ScheduledPassTest.p(1,"2026-12-02","2026-12-31"),new vn.transport.desktop.model.PassPeriod(2,chosen,chosen.plusDays(29)));
  try(var j=new IssuanceJournal(temporary.resolve("custom-outbox.sqlite"))){j.startTravel(id,json.writeValueAsString(r),backend.base(),backend.actor(),backend.terminalId());j.state(id,"RESERVED");j.state(id,"WRITE_STARTED");j.saveTravelReceipt(id,json.writeValueAsString(new TravelReceipt(id,2,"RENEW",2,0,date,true,300000,500000,200000,"SUCCESS","OK",1,date,date.plusDays(29),passes,chosen)));var service=new TravelService(new CardClient(script),backend,j);assertThrows(BackendClient.Failure.class,()->service.recover(new char[0]));assertNotNull(j.pending());var confirmed=service.recover(new char[0]);assertEquals(chosen,confirmed.requestedStart());assertEquals(passes,confirmed.passes());assertNull(j.pending());}
  assertEquals(2,confirms);assertTrue(script.commands.isEmpty());
 }
 @Test void discountedPriceRemainsFrozenWhenReplayingHttpOutbox()throws Exception{
  UUID id=UUID.randomUUID();var quote=PricingClientTest.policy().quote("RENEW",1,1);var request=new TravelRequest(id,handle,1,500000,"RENEW",1,0,date,true,false,true,null,quote);remote(request);loseAck=true;var script=new CardClientTest.Script();
  var passes=List.of(new vn.transport.desktop.model.PassPeriod(1,date,date.plusDays(29)));var receipt=new TravelReceipt(id,2,"RENEW",1,0,date,true,80000,500000,420000,"SUCCESS","OK",1,date,date.plusDays(29),passes,null,quote);
  try(var j=new IssuanceJournal(temporary.resolve("discounted.sqlite"))){j.startTravel(id,json.writeValueAsString(request),backend.base(),backend.actor(),backend.terminalId());j.state(id,"RESERVED");j.state(id,"WRITE_STARTED");j.saveTravelReceipt(id,json.writeValueAsString(receipt));var service=new TravelService(new CardClient(script),backend,j);assertThrows(BackendClient.Failure.class,()->service.recover(new char[0]));assertNotNull(j.pending());var result=service.recover(new char[0]);assertEquals(80000,result.fee());assertEquals(quote,result.pricing());assertEquals(420000,result.balanceAfter());assertNull(j.pending());}
  assertEquals(2,confirms);assertTrue(script.commands.isEmpty());
 }
 @Test void receiptWithDifferentCategoryOrDiscountCannotBeConfirmed()throws Exception{
  UUID id=UUID.randomUUID();var quote=PricingClientTest.policy().quote("RENEW",1,1);var request=new TravelRequest(id,handle,1,500000,"RENEW",1,0,date,true,false,true,null,quote);remote(request);var script=new CardClientTest.Script();
  var passes=List.of(new vn.transport.desktop.model.PassPeriod(1,date,date.plusDays(29)));var bad=new TravelReceipt(id,2,"RENEW",1,0,date,true,80000,500000,420000,"SUCCESS","OK",1,date,date.plusDays(29),passes,null,PricingClientTest.policy().quote("RENEW",1,2));
  try(var j=new IssuanceJournal(temporary.resolve("bad-discount.sqlite"))){j.startTravel(id,json.writeValueAsString(request),backend.base(),backend.actor(),backend.terminalId());j.state(id,"RESERVED");j.state(id,"WRITE_STARTED");j.saveTravelReceipt(id,json.writeValueAsString(bad));assertThrows(IllegalStateException.class,()->new TravelService(new CardClient(script),backend,j).recover(new char[0]));assertNotNull(j.pending());}assertEquals(0,confirms);assertTrue(script.commands.isEmpty());
 }
 @Test void olderScheduledCardsCanReadBalanceAndPreviewTheirActualDiscountWithoutNewInstructions()throws Exception{
  for(String features:List.of("6D00","019000")){
   var script=new CardClientTest.Script(identity(),"020105FF9000","9000","00010007A1209000","009000",features,"010001430200014E03000407D00101040001019000","9000");
   try(var j=new IssuanceJournal(temporary.resolve("preview-"+features+".sqlite"))){
    char[] pin="123456".toCharArray();var value=new TravelService(new CardClient(script),backend,j).read(pin);
    assertEquals(500000,value.wallet().balance());assertTrue(value.pass().periods().isEmpty());assertEquals("Học sinh",value.pricing().category());assertEquals(80000,value.pricing().quote("RENEW",1).payable());assertFalse(value.pricing().cardSupportsPricing());assertArrayEquals(new char[6],pin);assertNull(j.pending());assertNull(intent);
   }
   assertEquals(List.of(0x12,0x10,0x20,0x60,0x7A,0x15,0x30,0x11),script.commands.stream().map(c->c.getINS()).toList());
  }
 }
 @Test void previewOnOldCardCannotBecomeAPaymentOrCreatePendingWork()throws Exception{
  var script=new CardClientTest.Script();var preview=new TravelService.Readback(handle,new vn.transport.desktop.model.WalletState(1,500000),vn.transport.desktop.model.PassState.scheduled(List.of()),new vn.transport.desktop.model.FareView(PricingClientTest.policy(),1,false));
  try(var j=new IssuanceJournal(temporary.resolve("preview-no-write.sqlite"))){
   char[] pin="123456".toCharArray();var error=assertThrows(IllegalStateException.class,()->new TravelService(new CardClient(script),backend,j).buyPass(preview,1,date,false,pin,date));assertEquals(TravelService.PRICING_UPGRADE_REQUIRED,error.getMessage());assertArrayEquals(new char[6],pin);assertNull(j.pending());assertNull(intent);
  }
  assertTrue(script.commands.isEmpty());assertEquals(0,confirms);
 }
}
