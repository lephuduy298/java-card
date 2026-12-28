package vn.transport.desktop;
import java.util.*;
import java.nio.file.*;
import java.net.*;
import java.net.http.*;
import javax.smartcardio.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import vn.transport.desktop.bridge.LocalCardBridge;
import vn.transport.desktop.application.CardTaskQueue;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.CardTransport;
import static org.junit.jupiter.api.Assertions.*;
class LocalBridgeTest {
 boolean readerUnavailable;
 @Test void serviceStillReportsStatusWithoutPcscSoOutboxCanBeReconciled()throws Exception{readerUnavailable=true;var r=send("GET","/bridge/status",origin,null,null);assertEquals(200,r.statusCode());assertTrue(r.body().contains("\"readers\":[]"));assertTrue(r.body().contains("readerError"));}
 @Test void topUpDoesNotAcceptCustomerPinOrEchoIt()throws Exception{
  String request="{\"requestId\":\""+UUID.randomUUID()+"\",\"grant\":\""+"c".repeat(64)+"\",\"reader\":\"Fixture reader\",\"cardHandle\":\""+"a".repeat(32)+"\",\"amount\":100,\"pin\":\"123456\",\"mode\":\"SUBMIT\"}";
  var response=send("POST","/bridge/top-up",origin,null,request);assertEquals(400,response.statusCode());assertFalse(response.body().contains("123456"));assertEquals(0,commands);
 }
 @Test void bridgeKeepsStartupCredentialAndRecoveryWithoutJournalNeverWrites()throws Exception{
  var seen=new java.util.concurrent.atomic.AtomicReference<String>();UUID id=UUID.randomUUID();var backend=com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  backend.createContext("/",x->{try{seen.set(x.getRequestHeaders().getFirst("X-Terminal-Id")+":"+x.getRequestHeaders().getFirst("X-Terminal-Key"));boolean auth=x.getRequestURI().getPath().contains("top-up-authorizations");String body=auth?"{\"requestId\":\""+id+"\",\"actor\":\"staff\",\"terminalId\":\"TEST-BRIDGE\",\"cardHandle\":\""+"a".repeat(32)+"\",\"amount\":100}":"{\"message\":\"not found\"}";byte[] bytes=body.getBytes(java.nio.charset.StandardCharsets.UTF_8);x.sendResponseHeaders(auth?200:404,bytes.length);x.getResponseBody().write(bytes);}finally{x.close();}});backend.start();
  try{bridge.close();bridge=new LocalCardBridge(0,"http://127.0.0.1:"+backend.getAddress().getPort(),temp.resolve("terminal.properties"),temp.resolve("journal.sqlite"),client,Set.of(origin),queue);base="http://127.0.0.1:"+bridge.port();Files.writeString(temp.resolve("terminal.properties"),"terminal.id=OTHER-DEVICE\nterminal.key="+"d".repeat(64));
   String request="{\"requestId\":\""+id+"\",\"grant\":\""+"c".repeat(64)+"\",\"reader\":\"\",\"cardHandle\":\""+"a".repeat(32)+"\",\"amount\":100,\"mode\":\"RECOVER\"}";
   var r=send("POST","/bridge/top-up",origin,null,request);assertEquals(409,r.statusCode());assertTrue(r.body().contains("\"safeToSubmit\":false"));assertEquals("TEST-BRIDGE:"+"b".repeat(64),seen.get());assertEquals(0,commands);
  }finally{backend.stop(0);}
 }
 @TempDir Path temp;LocalCardBridge bridge;CardTaskQueue queue;CardClient client;volatile int commands,disconnects;volatile Thread cardThread;String base;final String origin="http://127.0.0.1:4201",token="a".repeat(64);final HttpClient http=HttpClient.newHttpClient();
 @BeforeEach void start()throws Exception{Path credential=temp.resolve("terminal.properties");Files.writeString(credential,"terminal.id=TEST-BRIDGE\nterminal.key="+"b".repeat(64));CardTransport transport=new CardTransport(){public List<String> readers()throws CardError{if(readerUnavailable)throw new CardError(CardError.Kind.CONNECTION,"PC/SC unavailable");cardThread=Thread.currentThread();return List.of("Fixture reader");}public void connect(String r){}public void disconnect(){disconnects++;}public ResponseAPDU transmit(CommandAPDU c){commands++;cardThread=Thread.currentThread();if(c.getINS()==0xA4)return new ResponseAPDU(new byte[]{(byte)0x90,0});if(c.getINS()==0x21)return new ResponseAPDU(new byte[]{1,1,1,1,7,(byte)0x90,0});if(c.getINS()==0x10)return new ResponseAPDU(new byte[]{2,1,5,3,(byte)0x90,0});throw new AssertionError("Unexpected APDU");}};queue=new CardTaskQueue();client=new CardClient(transport);bridge=new LocalCardBridge(0,"http://127.0.0.1:8081",credential,temp.resolve("journal.sqlite"),client,Set.of(origin),queue);base="http://127.0.0.1:"+bridge.port();}
 @AfterEach void stop(){bridge.close();queue.close();}
 HttpResponse<String> send(String method,String path,String from,String auth,String body)throws Exception{var b=HttpRequest.newBuilder(URI.create(base+path));if(from!=null)b.header("Origin",from);if(auth!=null)b.header("Authorization","Bearer "+auth);if(body!=null)b.header("Content-Type","application/json");return http.send(b.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());}
 @Test void allowedOriginConnectsWithoutManualPairing()throws Exception{assertEquals(403,send("GET","/bridge/status",null,null,null).statusCode());assertEquals(403,send("GET","/bridge/status","https://evil.example",null,null).statusCode());var ok=send("GET","/bridge/status",origin,null,null);assertEquals(200,ok.statusCode());assertTrue(ok.body().contains("Fixture reader"));assertFalse(ok.body().contains(token));assertEquals(0,commands);}
 @Test void preflightIsNarrowAndDoesNotExposeSecrets()throws Exception{var response=http.send(HttpRequest.newBuilder(URI.create(base+"/bridge/issue")).header("Origin",origin).header("Access-Control-Request-Method","POST").header("Access-Control-Request-Headers","authorization,content-type").method("OPTIONS",HttpRequest.BodyPublishers.noBody()).build(),HttpResponse.BodyHandlers.ofString());assertEquals(204,response.statusCode());assertEquals(origin,response.headers().firstValue("Access-Control-Allow-Origin").orElseThrow());assertEquals("no-store",response.headers().firstValue("Cache-Control").orElseThrow());assertEquals(0,commands);}
 @Test void invalidPinUnknownFieldsAndOversizedBodyNeverReachCard()throws Exception{String prefix="{\"issuanceId\":\""+UUID.randomUUID()+"\",\"grant\":\""+"d".repeat(64)+"\",\"reader\":\"Fixture reader\",\"mode\":\"ISSUE\",\"pin\":\"";var invalid=send("POST","/bridge/issue",origin,token,prefix+"12ab56\"}");assertEquals(400,invalid.statusCode());assertFalse(invalid.body().contains("12ab56"));assertEquals(400,send("POST","/bridge/issue",origin,token,prefix+"123456\",\"unexpected\":true}").statusCode());assertEquals(413,send("POST","/bridge/issue",origin,token,"x".repeat(4097)).statusCode());assertEquals(404,send("POST","/bridge/issue?pin=123456",origin,token,"{}").statusCode());assertEquals(0,commands);}
 @Test void statusUsesSharedQueueAndPreservesDesktopCardSession()throws Exception{
  var lease=queue.reserve("DESKTOP");queue.submit(lease,()->client.connect("Fixture reader")).get();Thread shared=cardThread;int before=commands,oldDisconnects=disconnects;
  assertEquals(200,send("GET","/bridge/status",origin,token,null).statusCode());assertSame(shared,cardThread);assertEquals(before,commands);assertEquals(oldDisconnects,disconnects);assertEquals(vn.transport.desktop.model.ConnectionState.APPLET_SELECTED,client.state());
 }
 @Test void wholeDesktopWorkflowBlocksWebAndBridgeCloseDoesNotCloseSharedQueue()throws Exception{
  var lease=queue.reserve("DESKTOP");try{assertTrue(send("GET","/bridge/status",origin,token,null).body().contains("\"busy\":true"));String request="{\"issuanceId\":\""+UUID.randomUUID()+"\",\"grant\":\""+"d".repeat(64)+"\",\"reader\":\"Fixture reader\",\"mode\":\"ISSUE\",\"pin\":\"123456\"}";assertEquals(409,send("POST","/bridge/issue",origin,token,request).statusCode());assertEquals(0,commands);}finally{lease.close();}
  bridge.close();var next=queue.reserve("DESKTOP");assertEquals("still running",queue.submit(next,()->"still running").get());
 }

}
