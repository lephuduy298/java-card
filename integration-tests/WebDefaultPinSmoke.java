import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import com.sun.net.httpserver.HttpServer;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.transport.desktop.bridge.LocalCardBridge;
import vn.transport.desktop.card.client.*;

/** Browser bridge -> issuance service -> actual source applet, without a live user database. */
public class WebDefaultPinSmoke {
 static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
 public static void main(String[] args)throws Exception{issue(false);issue(true);System.out.println("PASS: website bridge issues actual source cards with default 111111 when PIN is omitted or caller supplies another PIN; backend receives no PIN; original nondefault PIN is rejected.");}
 static void issue(boolean suppliedPin)throws Exception{
  var json=new ObjectMapper();UUID id=UUID.randomUUID();String handle=suppliedPin?"b".repeat(32):"a".repeat(32);
  Map<String,Object> issuance=new ConcurrentHashMap<>();
  issuance.putAll(Map.of("id",id.toString(),"clientRequestId",UUID.randomUUID().toString(),"terminalId","WEB-PIN-TEST","createdBy","staff","cardHandle",handle,"cardCode","TC2026000001","fullName","Nguyễn Văn An","birthDate","2000-01-01","priorityCode",0));
  issuance.putAll(Map.of("status","ISSUING","requestSource","WEB","requestDigest","fixture","pinChangeRequired",true));
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/",exchange->{try{
   String path=exchange.getRequestURI().getPath();Object response;
   if(exchange.getRequestMethod().equals("POST")){
    var body=json.readTree(exchange.getRequestBody());check(body==null||!body.has("pin"),"PIN must not reach backend");
    if(path.endsWith("/confirm")){check(body.path("cardHandle").asText().equals(handle),"Card readback identity matches");issuance.put("status","CONFIRMED");}
   }
   if(path.endsWith("/csrf"))response=Map.of("token","fixture");
   else if(path.endsWith("/terminal/context"))response=Map.of("terminalId","WEB-PIN-TEST","actor","staff","role","QUAY_DICH_VU");
   else if(path.contains("/terminal/issuances/"))response=issuance;
   else throw new AssertionError("Unexpected backend request: "+path);
   byte[] bytes=json.writeValueAsBytes(response);exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);
  }catch(Throwable error){error.printStackTrace();exchange.sendResponseHeaders(500,-1);}finally{exchange.close();}});server.start();
  Path dir=Path.of("integration-tests/target/web-default-pin-"+UUID.randomUUID());Files.createDirectories(dir);Path credential=dir.resolve("terminal.properties");Files.writeString(credential,"terminal.id=WEB-PIN-TEST\nterminal.key="+"a".repeat(64));
  var source=new IssuanceEndToEnd.SourceCard();
  try(var bridge=new LocalCardBridge(0,"http://127.0.0.1:"+server.getAddress().getPort(),credential,dir.resolve("journal.sqlite"),new CardClient(source),Set.of("http://127.0.0.1:4200"))){
   var request=new HashMap<String,Object>();request.put("issuanceId",id.toString());request.put("grant","f".repeat(64));request.put("reader",source.readers().getFirst());request.put("mode","ISSUE");if(suppliedPin)request.put("pin","987654");
   var response=HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+bridge.port()+"/bridge/issue")).header("Origin","http://127.0.0.1:4200").header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(request))).build(),HttpResponse.BodyHandlers.ofString());
   check(response.statusCode()==200,response.body());check(json.readTree(response.body()).path("status").asText().equals("CONFIRMED"),"Issuance is confirmed");
   var reader=new CardClient(source);reader.connect(source.readers().getFirst());reader.verifyPin("111111".toCharArray());check(reader.readProfile().name().equals("Nguyễn Văn An"),"Default PIN reads the initialized card");
   try{reader.verifyPin("987654".toCharArray());throw new AssertionError("Caller-selected PIN was accepted");}catch(CardError expected){check(expected.kind()==CardError.Kind.WRONG_PIN,"Nondefault PIN is refused");}reader.disconnect();
  }finally{server.stop(0);}
 }
}
