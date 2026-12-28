package vn.transport.desktop;
import java.util.*;
import java.nio.file.*;
import java.net.*;
import java.net.http.*;
import com.sun.net.httpserver.HttpServer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import vn.transport.desktop.bridge.LocalCardBridge;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.persistence.IssuanceJournal;
import static org.junit.jupiter.api.Assertions.*;

class IssuanceAttemptBridgeTest {
 @TempDir Path temp;HttpServer server;LocalCardBridge bridge;CardClientTest.Script script;
 final ObjectMapper json=new ObjectMapper();final List<UUID> discarded=new ArrayList<>();
 final String origin="http://127.0.0.1:4201";String remote;UUID active;volatile String phoneNumber;
 Map<String,Object> card(UUID id,String status){var c=new HashMap<String,Object>();c.put("id",id.toString());c.put("clientRequestId",client(id).toString());c.put("terminalId","TEST-QUAY");c.put("createdBy","staff");c.put("cardHandle",id.toString().replace("-",""));c.put("cardCode","TEST001");c.put("fullName","Test User");c.put("birthDate","2000-01-01");c.put("priorityCode",0);c.put("status",status);c.put("requestSource","WEB");c.put("pinChangeRequired",true);if(phoneNumber!=null)c.put("phoneNumber",phoneNumber);return c;}
 UUID client(UUID id){return UUID.nameUUIDFromBytes(id.toString().getBytes(java.nio.charset.StandardCharsets.US_ASCII));}
 @BeforeEach void setup()throws Exception{
  server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/",x->{try{String path=x.getRequestURI().getPath();Object body;
   if(path.endsWith("/discard")){assertTrue(json.readTree(x.getRequestBody()).path("beforeWrite").asBoolean());discarded.add(active);body=card(active,"FAILED");}
   else body=card(active,path.endsWith("/uncertain")?"UNKNOWN":"ISSUING");
   byte[] bytes=json.writeValueAsBytes(body);x.sendResponseHeaders(200,bytes.length);x.getResponseBody().write(bytes);
  }finally{x.close();}});server.start();remote="http://127.0.0.1:"+server.getAddress().getPort();
 }
 void start(CardClientTest.Script transport)throws Exception{script=transport;Path credential=temp.resolve("terminal.properties");Files.writeString(credential,"terminal.id=TEST-QUAY\nterminal.key="+"a".repeat(64));bridge=new LocalCardBridge(0,remote,credential,temp.resolve("shared.sqlite"),new CardClient(script),Set.of(origin));}
 HttpResponse<String> issue(UUID id)throws Exception{active=id;var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+bridge.port()+"/bridge/issue")).header("Origin",origin).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(Map.of("issuanceId",id.toString(),"grant","b".repeat(64),"reader","test-only","mode","ISSUE")))).build();return HttpClient.newHttpClient().send(request,HttpResponse.BodyHandlers.ofString());}
 @AfterEach void close(){if(bridge!=null)bridge.close();server.stop(0);}
 @Test void failedSelectDoesNotOccupySharedJournalOrBlockAnotherIssuanceAttempt()throws Exception{
  UUID money=UUID.randomUUID();try(var journal=new IssuanceJournal(temp.resolve("shared.sqlite"))){journal.startTopUp(money,"a".repeat(32),0,0,100000,remote,"staff","TEST-QUAY");}
  start(new CardClientTest.Script("6a82","6a82"));UUID first=UUID.randomUUID(),second=UUID.randomUUID();
  assertEquals(409,issue(first).statusCode());assertEquals(409,issue(second).statusCode());assertEquals(List.of(first,second),discarded);
  try(var journal=new IssuanceJournal(temp.resolve("shared.sqlite"))){assertEquals(money,journal.pending().requestId());}
  assertEquals(2,script.commands.stream().filter(c->c.getINS()==0xA4).count());assertEquals(0,script.commands.stream().filter(c->c.getINS()==0x40).count());
 }
 @Test void phoneIssuanceRejectsOldCapBeforeKeyProvisioningOrWriteBoundary()throws Exception{
  phoneNumber="0912345678";start(new CardClientTest.Script("9000","020005079000","020005079000","6d00","9000"));UUID id=UUID.randomUUID();
  assertEquals(409,issue(id).statusCode());assertEquals(List.of(id),discarded);
  assertTrue(script.commands.stream().anyMatch(c->c.getINS()==0x1C));
  assertFalse(script.commands.stream().anyMatch(c->Set.of(0x40,0x83,0x84).contains(c.getINS())));
  try(var attempt=new IssuanceJournal(temp.resolve("issuance-attempts").resolve(id+".sqlite"))){assertNull(attempt.pending());}
 }
 @Test void lostInitializationResponseRetainsDurableEvidenceAndIsNeverDiscardedAsUnwritten()throws Exception{
  start(new CardClientTest.Script("9000","020005079000","020005079000","020005079000","6d00"));
  script.replies.add(new CardError(CardError.Kind.CONNECTION,"lost INITIALIZE response"));script.replies.add(new javax.smartcardio.ResponseAPDU(new byte[]{(byte)0x90,0}));UUID id=UUID.randomUUID();
  assertEquals(409,issue(id).statusCode());assertTrue(discarded.isEmpty());
  try(var shared=new IssuanceJournal(temp.resolve("shared.sqlite"))){assertNull(shared.pending());}
  try(var attempt=new IssuanceJournal(temp.resolve("issuance-attempts").resolve(id+".sqlite"))){assertEquals("WRITE_STARTED",attempt.pending().state());assertEquals(client(id),attempt.pending().requestId());}
  assertEquals(1,script.commands.stream().filter(c->c.getINS()==0x40).count());
 }
}
