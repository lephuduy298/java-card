package vn.transport.desktop;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import com.sun.net.httpserver.HttpServer;
import com.fasterxml.jackson.databind.*;
import java.net.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.persistence.IssuanceJournal;

class TopUpServiceTest {
 @Test void repeatedWebRequestReturnsSettledIntentWithoutTouchingCard()throws Exception{
  UUID id=UUID.randomUUID();intent=new HashMap<>(Map.of("id",id.toString(),"cardHandle",handle,"expectedCounter",0,"balanceBefore",0,"amount",50000,"status","SUCCESS","createdBy","staff","terminalId","TEST-COUNTER","counter",1,"balanceAfter",50000));
  var script=new CardClientTest.Script();try(var j=new IssuanceJournal(temporary.resolve("web.sqlite"))){
   var s=new TopUpService(new CardClient(script),backend,j);assertEquals("SUCCESS",s.submit(id,handle,50000,new char[0]).status());
   assertThrows(IllegalStateException.class,()->s.submit(id,handle,50001,new char[0]));assertTrue(script.commands.isEmpty());assertNull(j.pending());
  }
 }
 @Test void pendingRemoteWithoutJournalNeverWritesAgain()throws Exception{
  UUID id=UUID.randomUUID();intent=new HashMap<>(Map.of("id",id.toString(),"cardHandle",handle,"expectedCounter",0,"balanceBefore",0,"amount",50000,"status","UNKNOWN","createdBy","staff","terminalId","TEST-COUNTER"));
  var script=new CardClientTest.Script();try(var j=new IssuanceJournal(temporary.resolve("missing.sqlite"))){assertThrows(IllegalStateException.class,()->new TopUpService(new CardClient(script),backend,j).submit(id,handle,50000,"123456".toCharArray()));assertTrue(script.commands.isEmpty());assertNull(j.pending());}
 }
 @Test void preparingRestartCannotReserveAtAnotherTerminal()throws Exception{
  Path file=temporary.resolve("other-terminal.sqlite");UUID id=UUID.randomUUID();try(var j=new IssuanceJournal(file)){j.startTopUp(id,handle,0,0,50000,backend.base(),backend.actor(),"QUAY-ORIGINAL");}
  var script=new CardClientTest.Script();try(var j=new IssuanceJournal(file)){assertThrows(IllegalStateException.class,()->new TopUpService(new CardClient(script),backend,j).recover("123456".toCharArray()));assertEquals("PREPARING",j.pending().state());assertNull(intent);assertTrue(script.commands.isEmpty());}
 }
 @TempDir Path temporary;HttpServer server;BackendClient backend;final ObjectMapper json=new ObjectMapper();
 String handle="a".repeat(32);Map<String,Object> intent;boolean loseAck,loseReserve,rejectReserve;int confirms;
 @BeforeEach void setup() throws Exception {
  server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/",e->{try{
   if(AttemptHttpFixture.begin(e))return;
   String path=e.getRequestURI().getPath();Object body=Map.of();int status=200;
   if(path.endsWith("/csrf"))body=Map.of("token","test");
   else if(path.endsWith("/login"))body=Map.of("username","staff","roles",List.of("ADMIN"));
   else if(path.endsWith("/confirm")){
    var receipt=json.readTree(e.getRequestBody());confirms++;
    intent.put("status",receipt.path("result").asText());intent.put("counter",receipt.path("counter").asInt());intent.put("balanceAfter",receipt.path("balanceAfter").asInt());body=intent;
    if(loseAck){loseAck=false;status=503;body=Map.of("message","lost ACK");}
   }else if(path.endsWith("/uncertain")){body=intent==null?Map.of():intent;}
   else if(path.endsWith("/top-ups")&&e.getRequestMethod().equals("POST")){
    var request=json.readTree(e.getRequestBody());
    if(intent==null){intent=new HashMap<>();request.fields().forEachRemaining(f->intent.put(f.getKey(),f.getValue().isNumber()?f.getValue().intValue():f.getValue().asText()));intent.put("status","PENDING");intent.put("createdBy","staff");intent.put("terminalId","TEST-COUNTER");}
    body=intent;if(loseReserve){loseReserve=false;status=503;body=Map.of("message","lost reserve ACK");}
    if(rejectReserve){status=403;body=Map.of("message","outside staff scope");intent=null;}
   }else {body=intent;if(intent==null){status=404;body=Map.of("message","not found");}}
   byte[] bytes=json.writeValueAsBytes(body);e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(status,bytes.length);e.getResponseBody().write(bytes);
  }catch(Exception ex){e.sendResponseHeaders(500,-1);}finally{e.close();}});server.start();
  Path credential=temporary.resolve("credential.properties");Files.writeString(credential,"terminal.id=TEST-COUNTER\nterminal.key="+"a".repeat(64));
  backend=new BackendClient("http://127.0.0.1:"+server.getAddress().getPort(),credential);backend.login("staff","password".toCharArray());
 }
 @AfterEach void stop(){server.stop(0);}
 String identity(String h){return "02"+h+"01".repeat(16)+"9000";}
 String receipt(UUID id){return HexFormat.of().formatHex(ByteBuffer.allocate(33).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)1).putInt(50000).putInt(0).putInt(50000).put((byte)1).putShort((short)0x9000).array());}
 @Test void lostCardReplyIsRecoveredAfterRestartWithoutAnotherTopUp() throws Exception {
  var script=new CardClientTest.Script(identity(handle),"020105079000","9000","0000000000009000");
  script.replies.add(new CardError(CardError.Kind.CONNECTION,"lost card response"));script.replies.add(new javax.smartcardio.ResponseAPDU(HexFormat.of().parseHex("9000")));
  var card=new CardClient(script);var file=temporary.resolve("journal.sqlite");UUID id;
  char[] secret="123456".toCharArray();
  try(var j=new IssuanceJournal(file)){assertThrows(CardError.class,()->new TopUpService(card,backend,j).submit(handle,50000,secret));id=j.pending().requestId();assertEquals("WRITE_STARTED",j.pending().state());assertNull(j.topUp(id).receipt());}
  assertArrayEquals(new char[6],secret);
  script.replies.clear();for(String reply:List.of(identity(handle),"020105079000","9000",receipt(id),"9000"))script.replies.add(new javax.smartcardio.ResponseAPDU(HexFormat.of().parseHex(reply)));
  try(var j=new IssuanceJournal(file)){assertEquals("SUCCESS",new TopUpService(card,backend,j).recover("123456".toCharArray()).status());assertNull(j.pending());}
  assertEquals(1,script.commands.stream().filter(c->c.getINS()==0x61).count());
 }
 @Test void storedOutboxRetriesOnlyHttpEvenWithNoCardOrPin() throws Exception {
  loseAck=true;var file=temporary.resolve("journal.sqlite");var script=new CardClientTest.Script();var card=new CardClient(script);
  UUID id=UUID.randomUUID();
  try(var j=new IssuanceJournal(file)){
   j.startTopUp(id,handle,0,0,50000,backend.base(),backend.actor(),backend.terminalId());j.state(id,"RESERVED");j.state(id,"WRITE_STARTED");
   intent=new HashMap<>(Map.of("id",id.toString(),"cardHandle",handle,"expectedCounter",0,"balanceBefore",0,"amount",50000,"status","PENDING","createdBy","staff","terminalId","TEST-COUNTER"));
   j.saveTopUpReceipt(id,json.writeValueAsString(new vn.transport.desktop.model.TopUpReceipt(id,1,50000,0,50000,"SUCCESS")));
   assertThrows(BackendClient.Failure.class,()->new TopUpService(card,backend,j).recover(new char[0]));assertNotNull(j.pending());
  }
  try(var j=new IssuanceJournal(file)){assertEquals("SUCCESS",new TopUpService(card,backend,j).recover(new char[0]).status());assertNull(j.pending());}
  assertTrue(script.commands.isEmpty());assertEquals(2,confirms);
 }
 @Test void wrongCardIsRejectedBeforePinOrWriteAndPreservesJournal() throws Exception {
  UUID id=UUID.randomUUID();var script=new CardClientTest.Script(identity("b".repeat(32)));
  try(var j=new IssuanceJournal(temporary.resolve("journal.sqlite"))){j.startTopUp(id,handle,0,0,50000,backend.base(),backend.actor(),backend.terminalId());j.state(id,"RESERVED");j.state(id,"WRITE_STARTED");
   intent=new HashMap<>(Map.of("id",id.toString(),"cardHandle",handle,"expectedCounter",0,"balanceBefore",0,"amount",50000,"status","PENDING","createdBy","staff","terminalId","TEST-COUNTER"));
   assertThrows(IllegalStateException.class,()->new TopUpService(new CardClient(script),backend,j).recover("123456".toCharArray()));assertNotNull(j.pending());
  }
  assertEquals(0,script.commands.stream().filter(c->c.getINS()==0x20||c.getINS()==0x61).count());
 }
 @Test void preparingIntentCanBeResumedWithSameIdBeforeAnyWrite() throws Exception {
  UUID id=UUID.randomUUID();var script=new CardClientTest.Script(identity(handle),"020105079000","9000","0000000000009000",receipt(id),"9000");
  try(var j=new IssuanceJournal(temporary.resolve("journal.sqlite"))){
   j.startTopUp(id,handle,0,0,50000,backend.base(),backend.actor(),backend.terminalId());
   assertEquals("SUCCESS",new TopUpService(new CardClient(script),backend,j).recover("123456".toCharArray()).status());
   assertEquals(id.toString(),intent.get("id"));assertNull(j.pending());
  }
  assertEquals(1,script.commands.stream().filter(c->c.getINS()==0x61).count());
 }
 @Test void absentReceiptAfterWriteNeverCausesAnotherTopUp() throws Exception {
  UUID id=UUID.randomUUID();var script=new CardClientTest.Script(identity(handle),"020105079000","9000","6A88","9000");
  try(var j=new IssuanceJournal(temporary.resolve("journal.sqlite"))){
   j.startTopUp(id,handle,0,0,50000,backend.base(),backend.actor(),backend.terminalId());j.state(id,"RESERVED");j.state(id,"WRITE_STARTED");
   intent=new HashMap<>(Map.of("id",id.toString(),"cardHandle",handle,"expectedCounter",0,"balanceBefore",0,"amount",50000,"status","UNKNOWN","createdBy","staff","terminalId","TEST-COUNTER"));
   assertThrows(CardError.class,()->new TopUpService(new CardClient(script),backend,j).recover("123456".toCharArray()));assertNotNull(j.pending());
  }
  assertEquals(0,script.commands.stream().filter(c->c.getINS()==0x61).count());
 }
 @Test void foreignJournalCannotReachCardOrBackendConfirm() throws Exception {
  var script=new CardClientTest.Script();
  try(var j=new IssuanceJournal(temporary.resolve("journal.sqlite"))){
   j.startTopUp(UUID.randomUUID(),handle,0,0,50000,backend.base(),"another-staff");
   char[] secret="123456".toCharArray();assertThrows(IllegalStateException.class,()->new TopUpService(new CardClient(script),backend,j).recover(secret));assertArrayEquals(new char[6],secret);assertNotNull(j.pending());
  }
  assertTrue(script.commands.isEmpty());assertEquals(0,confirms);
 }
 @Test void definiteReserveRefusalReleasesPreparingJournalBeforeAnyWrite() throws Exception {
  rejectReserve=true;var script=new CardClientTest.Script(identity(handle),"020105079000","9000","0000000000009000","9000");
  try(var j=new IssuanceJournal(temporary.resolve("journal.sqlite"))){
   assertThrows(BackendClient.Failure.class,()->new TopUpService(new CardClient(script),backend,j).submit(handle,50000,"123456".toCharArray()));
   assertNull(j.pending());j.start("another-operation",backend.base(),backend.actor(),backend.terminalId());
  }
  assertEquals(0,script.commands.stream().filter(c->c.getINS()==0x61).count());
 }
}
