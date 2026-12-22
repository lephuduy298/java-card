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
   String path=e.getRequestURI().getPath();int status=200;JsonNode body=json.createObjectNode();
   if(path.endsWith("/csrf"))body=json.valueToTree(Map.of("token","test"));
   else if(path.endsWith("/terminal/context"))body=json.valueToTree(Map.of("terminalId","TEST-COUNTER","actor","staff","role",stationRole));
   else if(path.endsWith("/login"))body=json.valueToTree(Map.of("username","staff","roles",List.of("OPERATOR")));
   else if(path.endsWith("/confirm")){
    JsonNode r=json.readTree(e.getRequestBody());r.fields().forEachRemaining(f->intent.set(f.getKey(),f.getValue()));intent.put("status",r.path("result").asText());body=intent;confirms++;
    if(loseAck){loseAck=false;status=503;body=json.valueToTree(Map.of("message","lost ACK"));}
   }else if(path.endsWith("/travel-intents")&&e.getRequestMethod().equals("POST")){
    intent=(ObjectNode)json.readTree(e.getRequestBody());intent.put("status","PENDING").put("createdBy","staff").put("terminalId","TEST-COUNTER").put("fee",0);body=intent;
   }else if(intent!=null)body=intent;else{status=404;body=json.valueToTree(Map.of("message","not found"));}
   byte[] bytes=json.writeValueAsBytes(body);e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(status,bytes.length);e.getResponseBody().write(bytes);
  }catch(Exception ex){e.sendResponseHeaders(500,-1);}finally{e.close();}});server.start();
  Path credentials=temporary.resolve("terminal.properties");Files.writeString(credentials,"terminal.id=TEST-COUNTER\nterminal.key="+"a".repeat(64));backend=new BackendClient("http://127.0.0.1:"+server.getAddress().getPort(),credentials);backend.login("staff","password".toCharArray());
 }
 @AfterEach void stop(){server.stop(0);}
 TravelRequest request(UUID id,boolean allow){return new TravelRequest(id,handle,0,50000,"TRIP",1,1,date,allow,false);}
 String identity(){return "02"+handle+"01".repeat(16)+"9000";}
 void remote(TravelRequest request){intent=json.valueToTree(request);intent.put("status","UNKNOWN").put("createdBy","staff").put("terminalId","TEST-COUNTER").put("fee",0);}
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
}
