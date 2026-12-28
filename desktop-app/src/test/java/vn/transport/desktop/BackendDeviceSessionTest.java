package vn.transport.desktop;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.time.*;
import org.junit.jupiter.api.*;
import vn.transport.desktop.application.BackendClient;
import vn.transport.desktop.application.CardPinStatusReporter;
import vn.transport.desktop.model.CardStatus;
import static org.junit.jupiter.api.Assertions.*;

class BackendDeviceSessionTest {
 HttpServer server;String token="",actor="device-test",device="DEVICE-TEST",received="";int logins;
 BackendClient backend;
 final List<String> pinObservations=new ArrayList<>();boolean reportFails;String reportTerminal="",reportCsrf="";
 static class TestClock extends Clock {
  Instant now=Instant.parse("2026-12-27T00:00:00Z");
  public ZoneId getZone(){return ZoneOffset.UTC;}
  public Clock withZone(ZoneId zone){return this;}
  public Instant instant(){return now;}
 }
 @BeforeEach void setup()throws Exception{
  server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/",exchange->{try{
   String path=exchange.getRequestURI().getPath(),body;
   if(path.endsWith("/csrf")){token=UUID.randomUUID().toString();body="{\"token\":\""+token+"\"}";}
   else if(path.endsWith("/context"))body="{\"terminalId\":\""+device+"\",\"actor\":\""+actor+"\",\"role\":\"QUAY_DICH_VU\"}";
   else if(path.endsWith("/card-operations")){received=exchange.getRequestHeaders().getFirst("X-CSRF-TOKEN");body="{}";}
   else if(path.endsWith("/pin-status")){
    pinObservations.add(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
    reportTerminal=exchange.getRequestHeaders().getFirst("X-Terminal-Id");reportCsrf=exchange.getRequestHeaders().getFirst("X-CSRF-TOKEN");
    body="{}";if(reportFails){byte[] bytes=body.getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(503,bytes.length);exchange.getResponseBody().write(bytes);return;}
   }
   else{logins++;body="{}";}
   byte[] bytes=body.getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);
  }finally{exchange.close();}});server.start();
  backend=new BackendClient("http://127.0.0.1:"+server.getAddress().getPort(),new BackendClient.TerminalCredential("DEVICE-TEST","d".repeat(64)));
 }
 @AfterEach void stop(){server.stop(0);}
 @Test void autoDeviceConnectionUsesNoStaffLogin()throws Exception{
  backend.connectDevice();assertEquals(actor,backend.actor());assertEquals(0,logins);
 }
 @Test void refreshRenewsCsrfForLongRunningTerminal()throws Exception{
  backend.connectDevice();String previous=token;backend.refreshDeviceContext();assertNotEquals(previous,token);
  backend.reserveOperation(Map.of());assertEquals(token,received);assertEquals(0,logins);
 }
 @Test void missingActorOrWrongTerminalCannotEstablishDeviceSession(){
  actor="";assertThrows(IllegalStateException.class,backend::connectDevice);assertEquals("",backend.actor());
  actor="device-test";device="OTHER-DEVICE";assertThrows(IllegalStateException.class,backend::connectDevice);assertEquals("",backend.actor());
 }
 @Test void pinReporterSendsChangesImmediatelyAndRefreshesUnchangedObservationsEveryThirtySeconds()throws Exception{
  backend.connectDevice();var clock=new TestClock();var reporter=new CardPinStatusReporter(clock);String handle="a".repeat(32);
  var active=new CardStatus(2,1,5,255);var blocked=new CardStatus(2,2,0,255);
  reporter.observe(backend,handle,active);reporter.observe(backend,handle,active);assertEquals(1,pinObservations.size());
  reporter.observe(backend,handle,blocked);assertEquals(2,pinObservations.size());
  assertEquals(Map.of("lifecycle",2,"remainingAttempts",0),new com.fasterxml.jackson.databind.ObjectMapper().readValue(pinObservations.get(1),Map.class));
  reporter.observe(backend,handle,active);assertEquals(3,pinObservations.size());
  clock.now=clock.now.plusSeconds(31);reporter.observe(backend,handle,active);assertEquals(4,pinObservations.size());
  assertEquals("DEVICE-TEST",reportTerminal);assertEquals(token,reportCsrf);assertEquals(0,logins);
 }
 @Test void failedPinReportingDoesNotFailTheCardWorkflowAndRetriesAfterFiveSeconds()throws Exception{
  backend.connectDevice();var clock=new TestClock();var reporter=new CardPinStatusReporter(clock);var blocked=new CardStatus(2,2,0,255);reportFails=true;
  assertDoesNotThrow(()->reporter.observe(backend,"a".repeat(32),blocked));reporter.observe(backend,"a".repeat(32),blocked);assertEquals(1,pinObservations.size());
  clock.now=clock.now.plusSeconds(5);reportFails=false;reporter.observe(backend,"a".repeat(32),blocked);reporter.observe(backend,"a".repeat(32),blocked);assertEquals(2,pinObservations.size());
 }
 @Test void pinReporterDoesNotReportMissingDevicesUnknownCardsOrBlankCards(){
  var reporter=new CardPinStatusReporter();reporter.observe(null,"a".repeat(32),new CardStatus(2,2,0,255));reporter.observe(backend,null,new CardStatus(2,2,0,255));reporter.observe(backend,"a".repeat(32),new CardStatus(2,0,5,255));assertTrue(pinObservations.isEmpty());
 }
}
