package vn.transport.desktop;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.*;
import vn.transport.desktop.application.BackendClient;
import static org.junit.jupiter.api.Assertions.*;

class BackendDeviceSessionTest {
 HttpServer server;String token="",actor="device-test",device="DEVICE-TEST",received="";int logins;
 BackendClient backend;
 @BeforeEach void setup()throws Exception{
  server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/",exchange->{try{
   String path=exchange.getRequestURI().getPath(),body;
   if(path.endsWith("/csrf")){token=UUID.randomUUID().toString();body="{\"token\":\""+token+"\"}";}
   else if(path.endsWith("/context"))body="{\"terminalId\":\""+device+"\",\"actor\":\""+actor+"\",\"role\":\"QUAY_DICH_VU\"}";
   else if(path.endsWith("/card-operations")){received=exchange.getRequestHeaders().getFirst("X-CSRF-TOKEN");body="{}";}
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
}