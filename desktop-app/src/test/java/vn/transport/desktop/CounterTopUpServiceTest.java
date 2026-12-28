package vn.transport.desktop;

import java.util.*;
import java.nio.*;
import java.nio.file.*;
import java.net.*;
import com.fasterxml.jackson.databind.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.persistence.IssuanceJournal;
import static org.junit.jupiter.api.Assertions.*;

class CounterTopUpServiceTest {
 @TempDir Path temp;HttpServer server;BackendClient backend;final ObjectMapper json=new ObjectMapper();
 final String handle="a".repeat(32);UUID id=UUID.randomUUID();Map<String,Object> intent;boolean loseAck,loseBeginAck,denyAuthorization,writeStarted;int confirms;
 final List<String> paths=new ArrayList<>();
 @BeforeEach void setup()throws Exception{
  server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/",x->{try{
   if(x.getRequestURI().getPath().endsWith("/begin-write")){writeStarted=true;if(loseBeginAck){loseBeginAck=false;byte[] bytes=json.writeValueAsBytes(Map.of("message","Lost write boundary ACK"));x.sendResponseHeaders(503,bytes.length);x.getResponseBody().write(bytes);}else AttemptHttpFixture.begin(x);return;}
   String path=x.getRequestURI().getPath();paths.add(path);Object body=Map.of();int status=200;
   if(path.endsWith("/discard")){if(writeStarted){status=409;body=Map.of("message","Write outcome pending");}else{intent=null;body=Map.of("id",id,"status","DISCARDED");}}
   else if(path.endsWith("/csrf"))body=Map.of("token","csrf");
   else if(path.endsWith("/login"))body=Map.of("username","staff","roles",List.of("ADMIN"));
   else if(path.contains("/top-up-authorizations/"))body=Map.of("requestId",id.toString(),"actor","staff","terminalId","TEST-COUNTER","cardHandle",handle,"amount",100000);
   else if(path.endsWith("/counter")){
    JsonNode request=json.readTree(x.getRequestBody());assertFalse(request.has("pin"));
    if(intent==null){intent=new HashMap<>(Map.of("id",id.toString(),"cardHandle",handle,"expectedCounter",0,"amount",100000,"balanceBefore",0,"createdBy","staff","terminalId","TEST-COUNTER","status","PENDING"));}body=intent;
   }else if(path.endsWith("/authorize")){assertFalse(json.readTree(x.getRequestBody()).has("pin"));body=Map.of("payloadHex","00".repeat(96));if(denyAuthorization){status=403;body=Map.of("message","staff session expired");}}
   else if(path.endsWith("/counter-confirm")){assertFalse(json.readTree(x.getRequestBody()).has("pin"));confirms++;intent.put("status","SUCCESS");intent.put("counter",1);intent.put("balanceAfter",100000);body=intent;if(loseAck){loseAck=false;status=503;body=Map.of("message","lost ACK");}}
   else if(path.endsWith("/uncertain"))body=intent==null?Map.of():intent;
   else {body=intent;if(body==null){status=404;body=Map.of("message","not found");}}
   byte[] bytes=json.writeValueAsBytes(body);x.sendResponseHeaders(status,bytes.length);x.getResponseBody().write(bytes);
  }finally{x.close();}});server.start();
  backend=new BackendClient("http://127.0.0.1:"+server.getAddress().getPort(),new BackendClient.TerminalCredential("TEST-COUNTER","a".repeat(64)));backend.login("staff","password".toCharArray());paths.clear();
 }
 @AfterEach void stop(){server.stop(0);}
 String identity(){return "02"+handle+"01".repeat(16)+"9000";}
 String context(){return HexFormat.of().formatHex(ByteBuffer.allocate(26).put(new byte[]{1,1}).putShort((short)0).putInt(0).put(new byte[16]).putShort((short)0x9000).array());}
 String receipt(){return HexFormat.of().formatHex(ByteBuffer.allocate(129).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)1).putInt(100000).putInt(0).putInt(100000).put((byte)1).put(new byte[96]).putShort((short)0x9000).array());}
 CardClientTest.Script beforeWrite(){return new CardClientTest.Script(identity(),"01019000",context(),"01019000",context());}
 void add(CardClientTest.Script script,String... replies){for(String r:replies)script.replies.add(new javax.smartcardio.ResponseAPDU(HexFormat.of().parseHex(r)));}
 void noPin(CardClientTest.Script script){assertEquals(0,script.commands.stream().filter(c->c.getINS()==0x20||c.getINS()==0x61).count());assertFalse(paths.stream().anyMatch(p->p.endsWith("/confirm")));}
 @Test void cashCreditUsesCounterAuthorizationAndNeverSendsCustomerPin()throws Exception{
  var script=beforeWrite();add(script,receipt(),"9000");try(var j=new IssuanceJournal(temp.resolve("cash.sqlite"))){assertEquals("SUCCESS",new CounterTopUpService(new CardClient(script),backend,j).submit(id,handle,100000).status());assertNull(j.pending());}
  assertEquals(1,script.commands.stream().filter(c->c.getINS()==0x81).count());noPin(script);
 }
 @Test void lostCardReplyAfterRestartReadsProofAndNeverResendsCredit()throws Exception{
  var script=beforeWrite();script.replies.add(new CardError(CardError.Kind.CONNECTION,"lost card response"));add(script,"9000");Path file=temp.resolve("lost-card.sqlite");
  try(var j=new IssuanceJournal(file)){assertThrows(CardError.class,()->new CounterTopUpService(new CardClient(script),backend,j).submit(id,handle,100000));assertEquals("WRITE_STARTED",j.pending().state());}
  add(script,identity(),receipt(),"9000");try(var j=new IssuanceJournal(file)){assertEquals("SUCCESS",new CounterTopUpService(new CardClient(script),backend,j).submit(id,handle,100000).status());assertNull(j.pending());}
  assertEquals(1,script.commands.stream().filter(c->c.getINS()==0x81).count());assertEquals(1,script.commands.stream().filter(c->c.getINS()==0x82).count());noPin(script);
 }
 @Test void lostBackendAckIsRetriedFromDurableProofWithoutCard()throws Exception{
  loseAck=true;var script=beforeWrite();add(script,receipt(),"9000");Path file=temp.resolve("lost-ack.sqlite");
  try(var j=new IssuanceJournal(file)){assertThrows(BackendClient.Failure.class,()->new CounterTopUpService(new CardClient(script),backend,j).submit(id,handle,100000));assertNotNull(j.topUp(id).receipt());}
  var disconnected=new CardClientTest.Script();try(var j=new IssuanceJournal(file)){assertEquals("SUCCESS",new CounterTopUpService(new CardClient(disconnected),backend,j).submit(id,handle,100000).status());assertNull(j.pending());}
  assertTrue(disconnected.commands.isEmpty());assertEquals(2,confirms);noPin(script);
 }
 @Test void refusedAuthorizationNeverDispatchesCredit()throws Exception{
  denyAuthorization=true;var script=beforeWrite();add(script,"9000");try(var j=new IssuanceJournal(temp.resolve("refused.sqlite"))){assertThrows(BackendClient.Failure.class,()->new CounterTopUpService(new CardClient(script),backend,j).submit(id,handle,100000));assertNull(j.pending());assertNull(intent);}
  assertEquals(0,script.commands.stream().filter(c->c.getINS()==0x81).count());noPin(script);
 }
 @Test void oldAppletFailsBeforeCreatingFinancialIntent()throws Exception{
  var script=new CardClientTest.Script(identity(),"6d00","9000");try(var j=new IssuanceJournal(temp.resolve("old.sqlite"))){assertThrows(CardError.class,()->new CounterTopUpService(new CardClient(script),backend,j).submit(id,handle,100000));assertNull(j.pending());}
  assertFalse(paths.stream().anyMatch(p->p.endsWith("/counter")));noPin(script);
 }
 @Test void legacyPendingTransactionIsNeverConvertedToCounterCredit()throws Exception{
  var script=new CardClientTest.Script();try(var j=new IssuanceJournal(temp.resolve("legacy.sqlite"))){j.startTopUp(id,handle,0,0,100000,backend.base(),backend.actor(),backend.terminalId());assertThrows(IllegalStateException.class,()->new CounterTopUpService(new CardClient(script),backend,j).submit(id,handle,100000));assertNotNull(j.pending());}
  assertTrue(script.commands.isEmpty());noPin(script);
 }
 @Test void loopbackBridgeExecutesCashCreditWithoutPinField()throws Exception{
  var script=new CardClientTest.Script("9000","020105079000");script.replies.addAll(beforeWrite().replies);add(script,receipt(),"9000");Path credentials=temp.resolve("terminal.properties");Files.writeString(credentials,"terminal.id=TEST-COUNTER\nterminal.key="+"a".repeat(64));
  String origin="http://127.0.0.1:4201";
  try(var bridge=new vn.transport.desktop.bridge.LocalCardBridge(0,backend.base(),credentials,temp.resolve("bridge.sqlite"),new CardClient(script),Set.of(origin))){
   var body=Map.of("requestId",id.toString(),"grant","b".repeat(64),"reader","test-only","cardHandle",handle,"amount",100000,"mode","SUBMIT");
   var request=java.net.http.HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+bridge.port()+"/bridge/top-up")).header("Origin",origin).header("Content-Type","application/json").POST(java.net.http.HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body))).build();
   var response=java.net.http.HttpClient.newHttpClient().send(request,java.net.http.HttpResponse.BodyHandlers.ofString());assertEquals(200,response.statusCode(),response.body());assertEquals("SUCCESS",json.readTree(response.body()).path("status").asText());
  }
  assertEquals(1,script.commands.stream().filter(c->c.getINS()==0x81).count());noPin(script);
 }
 @Test void counterWalletRoutesEnrolledCardToAuthenticatedCreditAndWipesUnusedPin()throws Exception{
  var script=new CardClientTest.Script("01019000");script.replies.addAll(beforeWrite().replies);add(script,receipt(),"9000");char[] pin="000000".toCharArray();
  try(var j=new IssuanceJournal(temp.resolve("wallet.sqlite"))){assertEquals("SUCCESS",new CounterWalletService(new CardClient(script),backend,j).submit(id,handle,100000,pin).status());assertNull(j.pending());}
  assertArrayEquals(new char[6],pin);assertEquals(1,script.commands.stream().filter(c->c.getINS()==0x81).count());noPin(script);
 }
 @Test void counterWalletNeverFallsBackToPinCreditAfterAuthorizationRefusal()throws Exception{
  denyAuthorization=true;var script=new CardClientTest.Script("01019000");script.replies.addAll(beforeWrite().replies);add(script,"9000");char[] pin="123456".toCharArray();
  try(var j=new IssuanceJournal(temp.resolve("wallet-refused.sqlite"))){assertThrows(BackendClient.Failure.class,()->new CounterWalletService(new CardClient(script),backend,j).submit(id,handle,100000,pin));assertNull(j.pending());}
  assertArrayEquals(new char[6],pin);assertEquals(0,script.commands.stream().filter(c->c.getINS()==0x81).count());noPin(script);
 }
 @Test void counterWalletRecoversDurableProofWithoutReadingCardOrPin()throws Exception{
  loseAck=true;var script=new CardClientTest.Script("01019000");script.replies.addAll(beforeWrite().replies);add(script,receipt(),"9000");Path file=temp.resolve("wallet-ack.sqlite");
  try(var j=new IssuanceJournal(file)){assertThrows(BackendClient.Failure.class,()->new CounterWalletService(new CardClient(script),backend,j).submit(id,handle,100000,new char[0]));}
  var offline=new CardClientTest.Script();try(var j=new IssuanceJournal(file)){assertEquals("SUCCESS",new CounterWalletService(new CardClient(offline),backend,j).recover(new char[0]).status());assertNull(j.pending());}assertTrue(offline.commands.isEmpty());noPin(script);
 }
 @Test void failedCreditDoesNotBlockANewRequest()throws Exception{
  Path file=temp.resolve("fresh-after-failure.sqlite");UUID failed=id;denyAuthorization=true;var refused=beforeWrite();add(refused,"9000");try(var j=new IssuanceJournal(file)){assertThrows(BackendClient.Failure.class,()->new CounterTopUpService(new CardClient(refused),backend,j).submit(failed,handle,100000));assertNull(j.pending());}
  id=UUID.randomUUID();denyAuthorization=false;var next=beforeWrite();add(next,receipt(),"9000");try(var j=new IssuanceJournal(file)){assertEquals(id,new CounterTopUpService(new CardClient(next),backend,j).submit(id,handle,100000).id());assertNull(j.pending());}assertNotEquals(failed,id);assertTrue(refused.commands.stream().noneMatch(c->c.getINS()==0x81));assertEquals(1,next.commands.stream().filter(c->c.getINS()==0x81).count());
 }
 @Test void lostWriteBoundaryAcknowledgementCanCompleteTheOriginalCreditExactlyOnce()throws Exception{
  Path path=temp.resolve("lost-begin.sqlite");loseBeginAck=true;var first=beforeWrite();add(first,"9000");try(var j=new IssuanceJournal(path)){assertThrows(BackendClient.Failure.class,()->new CounterTopUpService(new CardClient(first),backend,j).submit(id,handle,100000));assertEquals("WRITE_REQUESTED",j.pending().state());assertTrue(first.commands.stream().noneMatch(c->c.getINS()==0x81));}
  var next=new CardClientTest.Script(identity(),"01019000",context(),receipt(),"9000");try(var j=new IssuanceJournal(path)){assertEquals("SUCCESS",new CounterTopUpService(new CardClient(next),backend,j).submit(id,handle,100000).status());assertNull(j.pending());}assertEquals(1,next.commands.stream().filter(c->c.getINS()==0x81).count());assertEquals(1,confirms);
 }
}
