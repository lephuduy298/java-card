import java.net.*;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.smartcardio.*;
import com.sun.net.httpserver.HttpServer;
import com.fasterxml.jackson.databind.*;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.CardTransport;
import vn.transport.desktop.ui.TransportApp;

/** Isolated HTTP/device/card fixture. Never touches JCIDE, live backend or user database. */
final class CustomerUiFixture implements AutoCloseable {
 final ObjectMapper json=new ObjectMapper();final Path dir,credential;
 final HttpServer server;final CardClient card;final TransportApp app;
 final AtomicReference<IssuanceEndToEnd.SourceCard> source=new AtomicReference<>();
 final AtomicInteger writes=new AtomicInteger(),polls=new AtomicInteger(),contexts=new AtomicInteger(),logins=new AtomicInteger(),stationReads=new AtomicInteger(),stationTrips=new AtomicInteger(),profileReads=new AtomicInteger();
 volatile String role="QUAY_DICH_VU";volatile boolean enabled=true,present=true,rejectProfileRead;
 final Map<String,Map<String,Object>> intents=new HashMap<>();
 static final String ID="CUSTOMER-FIXTURE",ACTOR="device-fixture";
 CustomerUiFixture(String name)throws Exception{this(name,true);}
 CustomerUiFixture(String name,boolean issued)throws Exception{
  dir=Path.of("integration-tests/target/"+name+"-"+UUID.randomUUID());Files.createDirectories(dir);credential=dir.resolve("terminal.properties");Files.writeString(credential,"terminal.id="+ID+"\nterminal.key="+"d".repeat(64));
  Files.writeString(dir.resolve("bus-terminal-credentials.properties"),"terminal.id=BUS-FIXTURE\nterminal.key="+"d".repeat(64));
  Files.writeString(dir.resolve("metro-terminal-credentials.properties"),"terminal.id=METRO-FIXTURE\nterminal.key="+"d".repeat(64));
  if(issued)swap("a".repeat(32),"Nguyễn Văn An");else source.set(new IssuanceEndToEnd.SourceCard());
  card=new CardClient(new CardTransport(){
   public List<String> readers(){return List.of("source-harness");}
   public void connect(String reader)throws CardError{if(!present)throw new CardError(CardError.Kind.NO_CARD,"Không có thẻ");source.get().connect(reader);}
   public void disconnect(){source.get().disconnect();}
   public ResponseAPDU transmit(CommandAPDU command)throws CardError{if(!present)throw new CardError(CardError.Kind.CONNECTION,"Đã rút thẻ");if(command.getINS()==0x30){profileReads.incrementAndGet();if(rejectProfileRead)return new ResponseAPDU(new byte[]{0x6D,0});}if(command.getINS()==0x10)polls.incrementAndGet();if(command.getINS()==0x67)stationReads.incrementAndGet();if(command.getINS()==0x68)stationTrips.incrementAndGet();return source.get().transmit(command);}
  });card.connect("source-harness");
  server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/",exchange->{try{
   String path=exchange.getRequestURI().getPath(),method=exchange.getRequestMethod();Object response;int code=200;
   String terminal=exchange.getRequestHeaders().getFirst("X-Terminal-Id");
   String terminalRole="BUS-FIXTURE".equals(terminal)?"TRAM_XE_BUYT":"METRO-FIXTURE".equals(terminal)?"TRAM_TAU_DIEN":role;
   String actor=ID.equals(terminal)?ACTOR:"device-"+terminal;
   if(path.endsWith("/csrf"))response=Map.of("token","fixture");
   else if(path.endsWith("/login")){logins.incrementAndGet();throw new AssertionError("Customer application must not log in as staff");}
   else if(path.endsWith("/terminal/context")){contexts.incrementAndGet();code=enabled?200:403;response=enabled?Map.of("terminalId",terminal,"actor",actor,"role",terminalRole,"name",terminal):Map.of("message","Thiết bị bị vô hiệu hóa");}
   else if(method.equals("GET")&&(path.contains("/top-ups/")||path.contains("/travel-intents/")||path.contains("/card-operations/"))){String id=path.substring(path.lastIndexOf('/' )+1);response=intents.get(id);if(response==null){code=404;response=Map.of("message","Not found");}}
   else if(method.equals("POST")&&(path.contains("/top-ups")||path.contains("/travel-intents")||path.contains("/card-operations"))){
    if(!"fixture".equals(exchange.getRequestHeaders().getFirst("X-CSRF-TOKEN")))throw new AssertionError("CSRF required");
    if(!Set.of(ID,"BUS-FIXTURE","METRO-FIXTURE").contains(terminal))throw new AssertionError("Terminal header required");
    writes.incrementAndGet();Map<String,Object> body=json.readValue(exchange.getRequestBody(),Map.class);
    boolean confirm=path.endsWith("/confirm");String id=body.getOrDefault("id",body.get("operationId")).toString();
    if(confirm){var intent=intents.get(id);if(intent==null)throw new AssertionError("Reserve before confirm");intent.putAll(body);intent.put("status",path.contains("/card-operations/")?"CONFIRMED":body.get("result"));response=intent;}
    else{var intent=new HashMap<String,Object>(body);intent.put("createdBy",actor);intent.put("terminalId",terminal);intent.put("status","PENDING");intent.put("digest","fixture");if(path.contains("travel-intents")){int route=((Number)body.get("route")).intValue();intent.put("fee",body.get("kind").equals("RENEW")?new int[]{0,200000,300000,450000}[route]:0);}intents.put(id,intent);response=intent;}
   }else throw new AssertionError("Unexpected customer request: "+method+" "+path);
   byte[] bytes=json.writeValueAsBytes(response);exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(code,bytes.length);exchange.getResponseBody().write(bytes);
  }catch(Throwable error){error.printStackTrace();exchange.sendResponseHeaders(500,-1);}finally{exchange.close();}});server.start();
  app=new TransportApp(card,0,"http://127.0.0.1:"+server.getAddress().getPort(),credential,dir.resolve("journal.sqlite"));
 }
 void swap(String handle,String name)throws Exception{swap(handle,name,0);}
 void swap(String handle,String name,int priority)throws Exception{var next=new IssuanceEndToEnd.SourceCard();var client=new CardClient(next);client.connect("source-harness");client.initialize(handle,UUID.randomUUID(),"DEMO2026",name,LocalDate.of(2000,6,15),priority,"123456".toCharArray());source.set(next);}
 public void close(){app.stop();server.stop(0);}
}
