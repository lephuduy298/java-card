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
 final AtomicInteger policies=new AtomicInteger(),topUpCommands=new AtomicInteger(),renewCommands=new AtomicInteger();
 volatile int walletAuthRefusals,passAuthRefusals;volatile boolean rejectNextTravel,wrongNextPin;
 volatile Integer encryptedReadError;final AtomicInteger encryptedErrorReads=new AtomicInteger();
 volatile boolean t0Only;final Set<Integer> wireInstructions=java.util.concurrent.ConcurrentHashMap.newKeySet();
 volatile Integer bookingFeaturesOverride;
 volatile vn.transport.desktop.model.FarePolicy pricing=new vn.transport.desktop.model.FarePolicy(1,List.of(200000,300000,450000),List.of(8000,15000),List.of(0,60,40,80),List.of(0,60,40,80));
 volatile boolean rejectWalletRead,rejectPassRead;
 volatile String role="QUAY_DICH_VU";volatile boolean enabled=true,present=true,rejectProfileRead,pinChangeRequired,losePinAck;
 final Map<String,Map<String,Object>> intents=new HashMap<>();
 volatile String accountState="NOT_ISSUED",accountPhone="0912345678";
 final AtomicInteger accountCreates=new AtomicInteger();final Map<String,byte[]> accountChallenges=new HashMap<>();final Set<String> accountConsumed=new HashSet<>();
 final boolean counterAuthorized;byte[] creditKey;
 static final String ID="CUSTOMER-FIXTURE",ACTOR="device-fixture";
 CustomerUiFixture(String name)throws Exception{this(name,true);}
 CustomerUiFixture(String name,boolean issued)throws Exception{this(name,issued,false);}
 CustomerUiFixture(String name,boolean issued,boolean counterAuthorized)throws Exception{
  this.counterAuthorized=counterAuthorized;
  dir=Path.of("integration-tests/target/"+name+"-"+UUID.randomUUID());Files.createDirectories(dir);credential=dir.resolve("terminal.properties");Files.writeString(credential,"terminal.id="+ID+"\nterminal.key="+"d".repeat(64));
  Files.writeString(dir.resolve("bus-terminal-credentials.properties"),"terminal.id=BUS-FIXTURE\nterminal.key="+"d".repeat(64));
  Files.writeString(dir.resolve("metro-terminal-credentials.properties"),"terminal.id=METRO-FIXTURE\nterminal.key="+"d".repeat(64));
  if(issued)swap("a".repeat(32),"Nguyễn Văn An");else source.set(new IssuanceEndToEnd.SourceCard());
  card=new CardClient(new CardTransport(){
   public List<String> readers(){return List.of("source-harness");}
   public void connect(String reader)throws CardError{if(!present)throw new CardError(CardError.Kind.NO_CARD,"Không có thẻ");source.get().connect(reader);}
   public void disconnect(){source.get().disconnect();}
   public ResponseAPDU transmit(CommandAPDU command)throws CardError{
    if(!present)throw new CardError(CardError.Kind.CONNECTION,"Đã rút thẻ");int ins=command.getINS();boolean readPass=ins==0x63||ins==0x7A;
    if(ins==0x60&&encryptedReadError!=null){encryptedErrorReads.incrementAndGet();return new ResponseAPDU(new byte[]{(byte)(encryptedReadError>>8),encryptedReadError.byteValue()});}
    if(ins==0x15&&bookingFeaturesOverride!=null)return new ResponseAPDU(bookingFeaturesOverride==0?new byte[]{0x6D,0}:new byte[]{bookingFeaturesOverride.byteValue(),(byte)0x90,0});
    if((ins==0x60&&rejectWalletRead)||(readPass&&rejectPassRead))return new ResponseAPDU(new byte[]{0x6D,0});
    if(ins==0x20&&wrongNextPin){wrongNextPin=false;return new ResponseAPDU(new byte[]{0x63,(byte)0xC4});}
    if((ins==0x60&&walletAuthRefusals>0)||(readPass&&passAuthRefusals>0)){if(ins==0x60)walletAuthRefusals--;else passAuthRefusals--;source.get().transmit(new CommandAPDU(0x80,0x11,0,0));return new ResponseAPDU(new byte[]{0x69,(byte)0x82});}
    if(ins==0x30){profileReads.incrementAndGet();if(rejectProfileRead)return new ResponseAPDU(new byte[]{0x6D,0});}
    if(ins==0x10)polls.incrementAndGet();if(ins==0x61||ins==0x81)topUpCommands.incrementAndGet();if(ins==0x65||ins==0x7B||ins==0x7F)renewCommands.incrementAndGet();
    if(ins==0x67||ins==0x7D)stationReads.incrementAndGet();if(ins==0x68||ins==0x7E)stationTrips.incrementAndGet();
    CommandAPDU wire=t0Only?vn.transport.desktop.card.transport.PcscCommands.adapt(command,"T=0"):command;wireInstructions.add(wire.getINS());
    if(t0Only&&((wire.getINS()&0xF0)==0x60||(wire.getINS()&0xF0)==0x90))return new ResponseAPDU(new byte[]{0x6F,0});return source.get().transmit(wire);
   }
  });card.connect("source-harness");
  server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/",exchange->{try{
   String path=exchange.getRequestURI().getPath(),method=exchange.getRequestMethod();Object response;int code=200;
   String terminal=exchange.getRequestHeaders().getFirst("X-Terminal-Id");
   String terminalRole="BUS-FIXTURE".equals(terminal)?"TRAM_XE_BUYT":"METRO-FIXTURE".equals(terminal)?"TRAM_TAU_DIEN":role;
   String actor=ID.equals(terminal)?ACTOR:"device-"+terminal;
   if(path.endsWith("/begin-write"))response=Map.of("id",path.split("/")[5],"status","WRITE_STARTED");
   else if(path.endsWith("/discard")){code=409;response=Map.of("message","Unresolved writes cannot be discarded");}
   else if(path.endsWith("/csrf"))response=Map.of("token","fixture");
   else if(path.contains("/terminal/account-enrollments")){
    if(!"fixture".equals(exchange.getRequestHeaders().getFirst("X-CSRF-TOKEN"))||!ID.equals(terminal))throw new AssertionError("Scoped counter CSRF required");
    var body=json.readTree(exchange.getRequestBody());
    if(!path.endsWith("/complete")){
     String id=body.path("id").asText(),handle=body.path("cardHandle").asText(),purpose=body.path("purpose").asText();UUID request=UUID.fromString(id);int kind=purpose.equals("ENROLL")?1:purpose.equals("CODE")?2:3;
     byte[] challenge=java.nio.ByteBuffer.allocate(80).put(new byte[]{'T','A','C','Q',1,(byte)kind}).put(HexFormat.of().parseHex(handle)).putLong(request.getMostSignificantBits()).putLong(request.getLeastSignificantBits()).put(new byte[16]).put(new byte[16]).put(accountPhone.getBytes(java.nio.charset.StandardCharsets.US_ASCII)).array();accountChallenges.put(id,challenge);response=Map.of("id",id,"payloadHex",HexFormat.of().formatHex(challenge),"expiresAt","2099-01-01T00:00:00Z");
    }else{
     String id=path.split("/")[5];byte[] expected=accountChallenges.get(id).clone();expected[3]='R';byte[] proof=HexFormat.of().parseHex(body.path("proofHex").asText());
     if(!Arrays.equals(expected,Arrays.copyOf(proof,80))||!java.security.MessageDigest.isEqual(vn.transport.backend.wallet.AesCmac.compute(creditKey,expected),Arrays.copyOfRange(proof,80,96)))throw new AssertionError("Account card proof required");
     int kind=expected[5];if(kind==1&&accountState.equals("NOT_ISSUED")){accountCreates.incrementAndGet();accountState="PENDING_ACTIVATION";}
     var account=new HashMap<String,Object>();account.put("cardHandle",HexFormat.of().formatHex(Arrays.copyOfRange(expected,6,22)));account.put("phoneNumber",accountPhone);account.put("state",accountState);account.put("username",accountState.equals("NOT_ISSUED")?null:accountPhone);account.put("userId",accountState.equals("NOT_ISSUED")?null:2);
     var result=new HashMap<String,Object>();result.put("account",account);result.put("issuedCode",null);if(kind==2){if(!accountConsumed.add(id))throw new AssertionError("Code must not replay");result.put("issuedCode",Map.of("code","c".repeat(24),"purpose","ACTIVATE","expiresAt","2099-01-01T00:00:00Z"));}response=result;
    }
   }
   else if(path.endsWith("/terminal/pricing"))response=pricing;
   else if(path.endsWith("/login")){logins.incrementAndGet();throw new AssertionError("Customer application must not log in as staff");}
   else if(path.endsWith("/terminal/context")){contexts.incrementAndGet();code=enabled?200:403;response=enabled?Map.of("terminalId",terminal,"actor",actor,"role",terminalRole,"name",terminal):Map.of("message","Thiết bị bị vô hiệu hóa");}
   else if(method.equals("GET")&&path.endsWith("/pin-policy")){policies.incrementAndGet();response=Map.of("cardHandle",path.split("/")[5],"changeRequired",pinChangeRequired);}
   else if(method.equals("GET")&&(path.contains("/top-ups/")||path.contains("/travel-intents/")||path.contains("/card-operations/"))){String id=path.substring(path.lastIndexOf('/' )+1);response=intents.get(id);if(response==null){code=404;response=Map.of("message","Not found");}}
   else if(method.equals("POST")&&(path.contains("/top-ups")||path.contains("/travel-intents")||path.contains("/card-operations"))){
    if(!"fixture".equals(exchange.getRequestHeaders().getFirst("X-CSRF-TOKEN")))throw new AssertionError("CSRF required");
    if(!Set.of(ID,"BUS-FIXTURE","METRO-FIXTURE").contains(terminal))throw new AssertionError("Terminal header required");
    writes.incrementAndGet();Map<String,Object> body=json.readValue(exchange.getRequestBody(),Map.class);
    boolean confirm=path.endsWith("/confirm"),authorize=path.endsWith("/authorize"),counterConfirm=path.endsWith("/counter-confirm");String id=authorize||counterConfirm?path.split("/")[5]:body.getOrDefault("id",body.get("operationId")).toString();
    if(authorize){
     if(body.containsKey("pin"))throw new AssertionError("No customer PIN in cash credit");var intent=intents.get(id);UUID request=UUID.fromString(id);var context=java.nio.ByteBuffer.wrap(HexFormat.of().parseHex((String)body.get("contextHex")));context.position(2);short count=context.getShort();int balance=context.getInt();byte[] nonce=new byte[16];context.get(nonce);
     byte[] authorization=java.nio.ByteBuffer.allocate(80).put(new byte[]{'T','P','U','P',1,1}).put(HexFormat.of().parseHex((String)intent.get("cardHandle"))).putLong(request.getMostSignificantBits()).putLong(request.getLeastSignificantBits()).putShort(count).putInt(balance).putInt(((Number)intent.get("amount")).intValue()).put(nonce).put(new byte[16]).array();
     response=Map.of("payloadHex",HexFormat.of().formatHex(java.nio.ByteBuffer.allocate(96).put(authorization).put(vn.transport.backend.wallet.AesCmac.compute(creditKey,authorization)).array()));
    }else if(counterConfirm){
     byte[] proof=HexFormat.of().parseHex((String)body.get("proofHex")),message=new byte[112];System.arraycopy(proof,31,message,0,80);message[3]='R';System.arraycopy(proof,0,message,80,31);if(!java.security.MessageDigest.isEqual(vn.transport.backend.wallet.AesCmac.compute(creditKey,message),Arrays.copyOfRange(proof,111,127)))throw new AssertionError("Authenticated card proof required");
     var receipt=java.nio.ByteBuffer.wrap(proof);UUID request=new UUID(receipt.getLong(),receipt.getLong());if(!request.toString().equals(id))throw new AssertionError("Wrong receipt ID");var intent=intents.get(id);intent.put("counter",receipt.getShort()&65535);receipt.getInt();receipt.getInt();intent.put("balanceAfter",receipt.getInt());intent.put("status",receipt.get()==1?"SUCCESS":"REJECTED");response=intent;
    }else if(confirm){var intent=intents.get(id);if(intent==null)throw new AssertionError("Reserve before confirm");intent.putAll(body);intent.put("status",path.contains("/card-operations/")?"CONFIRMED":body.get("result"));if("PIN".equals(intent.get("kind")))pinChangeRequired=false;response=intent;if("PIN".equals(intent.get("kind"))&&losePinAck){losePinAck=false;code=503;response=Map.of("message","Mất phản hồi đổi PIN. Nhập PIN mới để đối chiếu.");}}
    else if(path.contains("travel-intents")&&rejectNextTravel){rejectNextTravel=false;code=409;response=Map.of("message","Chưa thể mua vé, vui lòng thử lại.");}
    else{var intent=new HashMap<String,Object>(body);intent.put("createdBy",actor);intent.put("terminalId",terminal);intent.put("status","PENDING");intent.put("digest","fixture");if(path.contains("travel-intents")){int route=((Number)body.get("route")).intValue();var quote=(Map<String,Object>)body.get("pricing");intent.put("fee",body.get("kind").equals("RENEW")?(quote==null?new int[]{0,200000,300000,450000}[route]:quote.get("payable")):0);}intents.put(id,intent);response=intent;}
   }else throw new AssertionError("Unexpected customer request: "+method+" "+path);
   byte[] bytes=json.writeValueAsBytes(response);exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(code,bytes.length);exchange.getResponseBody().write(bytes);
  }catch(Throwable error){error.printStackTrace();exchange.sendResponseHeaders(500,-1);}finally{exchange.close();}});server.start();
  app=new TransportApp(card,0,"http://127.0.0.1:"+server.getAddress().getPort(),credential,dir.resolve("journal.sqlite"));
 }
 void swap(String handle,String name)throws Exception{swap(handle,name,0);}
 void swap(String handle,String name,int priority)throws Exception{
  var next=new IssuanceEndToEnd.SourceCard();var client=new CardClient(next);client.connect("source-harness");UUID issuance=UUID.randomUUID();
  if(counterAuthorized){var generator=java.security.KeyPairGenerator.getInstance("RSA");generator.initialize(2048);var issuer=generator.generateKeyPair();byte[] modulus=((java.security.interfaces.RSAPublicKey)issuer.getPublic()).getModulus().toByteArray();String envelope=client.enrollCounterCredit(HexFormat.of().formatHex(Arrays.copyOfRange(modulus,modulus.length-256,modulus.length)),handle,issuance);var rsa=javax.crypto.Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");rsa.init(javax.crypto.Cipher.DECRYPT_MODE,issuer.getPrivate());byte[] plain=rsa.doFinal(HexFormat.of().parseHex(envelope));creditKey=Arrays.copyOfRange(plain,37,53);Arrays.fill(plain,(byte)0);}
  client.initialize(handle,issuance,"DEMO2026",name,LocalDate.of(2000,6,15),priority,"123456".toCharArray());source.set(next);
 }
 public void close(){app.stop();server.stop(0);}
}
