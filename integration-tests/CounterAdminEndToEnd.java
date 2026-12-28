import java.net.*;
import java.net.http.*;
import java.nio.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import javax.smartcardio.*;
import com.fasterxml.jackson.databind.*;
import com.sun.net.httpserver.HttpServer;
import vn.transport.desktop.application.*;
import vn.transport.desktop.bridge.LocalCardBridge;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.CardTransport;
import vn.transport.desktop.persistence.IssuanceJournal;
import vn.transport.backend.wallet.AesCmac;

/** Entire loopback -> service -> actual applet source -> JCA proof verification, isolated from live devices/data. */
public class CounterAdminEndToEnd {
 static final String HANDLE="a".repeat(32),TERMINAL="ADMIN-FIXTURE",ORIGIN="http://127.0.0.1:4201",GRANT="f".repeat(64);
 final ObjectMapper json=new ObjectMapper().findAndRegisterModules();final Map<UUID,Map<String,Object>> operations=new HashMap<>();final Map<UUID,byte[]> authorizations=new HashMap<>();
 final Map<UUID,String> kinds=new HashMap<>();final byte[] photo=new byte[511];byte[] key;int cardWrites,pinVerifications,commits;boolean loseCardReply,loseAck,readers=true,oldApplet,denyGrant,cashUnsupported;
 final Set<UUID> writesAllowed=new HashSet<>();UUID authorized;boolean denyAuthorization,unlockUnsupported;
 final IssuanceEndToEnd.SourceCard source=new IssuanceEndToEnd.SourceCard();CardClient card;HttpServer server;LocalCardBridge bridge;Path dir;
 void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 byte[] sha(byte[] data)throws Exception{return MessageDigest.getInstance("SHA-256").digest(data);}
 Map<String,Object> action(UUID id){return Map.of("kind",kinds.get(id));}
 boolean isTravelEndpoint(String path){return false;}
 Object travelEndpoint(String path,String method,JsonNode body)throws Exception{throw new AssertionError(path);}
 void discardFixture(UUID id){var operation=operations.get(id);if(operation!=null)operation.put("status","FAILED");}
 byte[] content(Map<String,Object> operation){
  if(Set.of("RESET_PIN","UNLOCK_PIN").contains(operation.get("kind")))return new byte[0];if(operation.get("kind").equals("PHOTO"))return photo;
  byte[] name=((String)operation.get("fullName")).getBytes(StandardCharsets.UTF_8);return ByteBuffer.allocate(name.length+6).put((byte)name.length).put(name).putShort((short)2001).put((byte)2).put((byte)3).put((byte)2).array();
 }
 void start()throws Exception{
  dir=Path.of("integration-tests/target/counter-admin-"+UUID.randomUUID());Files.createDirectories(dir);Path credential=dir.resolve("terminal.properties");Files.writeString(credential,"terminal.id="+TERMINAL+"\nterminal.key="+"d".repeat(64));new SecureRandom().nextBytes(photo);
  card=new CardClient(new CardTransport(){public List<String> readers(){return CounterAdminEndToEnd.this.readers?List.of("isolated-source"):List.of();}public void connect(String r)throws CardError{source.connect(r);}public void disconnect(){source.disconnect();}public ResponseAPDU transmit(CommandAPDU c)throws CardError{
   if(c.getINS()==0x22&&unlockUnsupported)return new ResponseAPDU(new byte[]{0x6D,0});if(c.getINS()==0x1B&&cashUnsupported)return new ResponseAPDU(new byte[]{0x6D,0});if(Set.of(0x86,0x19).contains(c.getINS())&&oldApplet)return new ResponseAPDU(new byte[]{0x6D,0});if(c.getINS()==0x20)pinVerifications++;
   if(c.getINS()==0x88){var b=ByteBuffer.wrap(c.getData());b.position(22);authorized=new UUID(b.getLong(),b.getLong());}if(Set.of(0x89,0x8A,0x8C,0x8F).contains(c.getINS()))check(writesAllowed.contains(authorized),"Durable backend write boundary must precede every card mutation");
   ResponseAPDU reply=source.transmit(c);if(Set.of(0x89,0x8A,0x8C,0x8F).contains(c.getINS())&&reply.getSW()==0x9000){cardWrites++;if(loseCardReply){loseCardReply=false;throw new CardError(CardError.Kind.CONNECTION,"Lost card reply after commit");}}return reply;
  }});card.connect("isolated-source");
  var generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);var issuer=generator.generateKeyPair();byte[] modulus=((java.security.interfaces.RSAPublicKey)issuer.getPublic()).getModulus().toByteArray();UUID issuance=UUID.randomUUID();String envelope=card.enrollCounterCredit(HexFormat.of().formatHex(Arrays.copyOfRange(modulus,modulus.length-256,modulus.length)),HANDLE,issuance);
  var rsa=javax.crypto.Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");rsa.init(javax.crypto.Cipher.DECRYPT_MODE,issuer.getPrivate());byte[] plain=rsa.doFinal(HexFormat.of().parseHex(envelope));key=Arrays.copyOfRange(plain,37,53);Arrays.fill(plain,(byte)0);
  card.initialize(HANDLE,issuance,"TESTADMIN","Tên ban đầu",LocalDate.of(2000,1,1),0,"123456".toCharArray());card.disconnect();
  server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);server.createContext("/",x->{try{
   String path=x.getRequestURI().getPath(),method=x.getRequestMethod();int status=200;Object response;
   if(!TERMINAL.equals(x.getRequestHeaders().getFirst("X-Terminal-Id"))||!GRANT.equals(x.getRequestHeaders().getFirst("X-Bridge-Grant")))throw new AssertionError("Scoped counter credentials required");
   if(path.contains("/action-authorizations/")){UUID id=UUID.fromString(path.substring(path.lastIndexOf('/')+1));response=Map.of("requestId",id,"actor","staff","terminalId",TERMINAL,"cardHandle",HANDLE,"action",action(id));if(denyGrant){status=403;response=Map.of("message","Grant denied");}}
   else if(denyAuthorization&&(path.endsWith("/authorize")||path.endsWith("/counter-authorize"))){status=403;response=Map.of("message","Authorization denied before write");}
   else if(path.endsWith("/begin-write")){UUID id=UUID.fromString(path.split("/")[5]);writesAllowed.add(id);response=Map.of("id",id,"status","WRITE_STARTED");}
   else if(path.endsWith("/discard")){UUID id=UUID.fromString(path.split("/")[5]);if(writesAllowed.contains(id)){status=409;response=Map.of("message","Fixture retains unknown outcomes");}else{discardFixture(id);response=Map.of("id",id,"status","DISCARDED");}}
   else if(isTravelEndpoint(path)){response=travelEndpoint(path,method,method.equals("GET")?null:json.readTree(x.getRequestBody()));if(response==null){status=404;response=Map.of("message","Not found");}else if(loseAck&&path.endsWith("/counter-confirm")){loseAck=false;status=503;response=Map.of("message","Lost backend acknowledgement");}}
   else if(path.endsWith("/counter")){var request=json.readTree(x.getRequestBody());UUID id=UUID.fromString(request.path("id").asText());check(Set.of("RESET_PIN","UNLOCK_PIN").contains(kinds.get(id)),"Exact unlock/reset grant");operations.computeIfAbsent(id,k->new HashMap<>(Map.of("id",id.toString(),"cardHandle",HANDLE,"kind",kinds.get(id),"expectedRevision",request.path("expectedRevision").asInt(),"status","PENDING","terminalId",TERMINAL,"authorizationMode","COUNTER","photoLength",photo.length)));response=operations.get(id);}
   else{
    String[] parts=path.split("/");UUID id=UUID.fromString(parts[5]);var operation=operations.get(id);
    if(operation==null){status=404;response=Map.of("message","Not found");}
    else if(path.endsWith("/photo"))response=Map.of("photoBase64",Base64.getEncoder().encodeToString(photo));
    else if(path.endsWith("/counter-authorize")){
     var request=json.readTree(x.getRequestBody());check(!request.has("pin"),"No customer PIN at backend");byte[] context=HexFormat.of().parseHex(request.path("contextHex").asText()),data=content(operation);int kind=operation.get("kind").equals("PROFILE")?1:operation.get("kind").equals("PHOTO")?2:operation.get("kind").equals("UNLOCK_PIN")?7:4;
     byte[] digest=new byte[32];System.arraycopy(AesCmac.compute(key,ByteBuffer.allocate(data.length+8).put(new byte[]{'T','M','A','D',1,(byte)kind}).putShort((short)data.length).put(data).array()),0,digest,0,16);
     byte[] body=ByteBuffer.allocate(106).put(new byte[]{'T','M','A','P',1,(byte)kind}).put(HexFormat.of().parseHex(HANDLE)).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort(((Number)operation.get("expectedRevision")).shortValue()).putShort((short)data.length).put(digest).put(context,7,16).put(Arrays.copyOf(sha(TERMINAL.getBytes(StandardCharsets.US_ASCII)),16)).array();authorizations.put(id,body);response=Map.of("payloadHex",HexFormat.of().formatHex(ByteBuffer.allocate(122).put(body).put(AesCmac.compute(key,body)).array()));
    }else if(path.endsWith("/counter-confirm")){
     var request=json.readTree(x.getRequestBody());check(!request.has("pin"),"No customer PIN in confirmation");byte[] proof=HexFormat.of().parseHex(request.path("proofHex").asText()),message=Arrays.copyOf(proof,111);message[3]='R';check(MessageDigest.isEqual(AesCmac.compute(key,message),Arrays.copyOfRange(proof,111,127)),"Authenticated card proof");check(Arrays.equals(authorizations.get(id),Arrays.copyOf(proof,106)),"Exact authorized body");check(!operation.get("kind").equals("RESET_PIN")||proof[110]==1,"First-use flag in card proof");if(!operation.get("status").equals("CONFIRMED"))commits++;operation.put("status","CONFIRMED");response=operation;if(loseAck){loseAck=false;status=503;response=Map.of("message","Lost backend acknowledgement");}
    }else if(method.equals("GET")||path.endsWith("/claim"))response=operation;else throw new AssertionError("Unexpected endpoint "+path);
   }
   byte[] bytes=json.writeValueAsBytes(response);x.sendResponseHeaders(status,bytes.length);x.getResponseBody().write(bytes);
  }catch(Throwable e){e.printStackTrace();x.sendResponseHeaders(500,-1);}finally{x.close();}});server.start();
  bridge=new LocalCardBridge(0,"http://127.0.0.1:"+server.getAddress().getPort(),credential,dir.resolve("journal.sqlite"),card,Set.of(ORIGIN));
 }
 UUID prepare(String kind,int revision)throws Exception{
  UUID id=UUID.randomUUID();kinds.put(id,kind);if(!Set.of("RESET_PIN","UNLOCK_PIN").contains(kind)){var operation=new HashMap<String,Object>(Map.of("id",id.toString(),"cardHandle",HANDLE,"kind",kind,"expectedRevision",revision,"status","PENDING","terminalId",TERMINAL,"authorizationMode","COUNTER"));if(kind.equals("PROFILE")){operation.put("fullName","Thông tin mới");operation.put("birthDate","2001-02-03");operation.put("priorityCode",2);operation.put("photoLength",0);}else{operation.put("photoLength",photo.length);operation.put("photoDigest",HexFormat.of().formatHex(sha(photo)));}operations.put(id,operation);}return id;
 }
 HttpResponse<String> send(UUID id,String mode)throws Exception{
  return send(id,mode,null);
 }
 HttpResponse<String> send(UUID id,String mode,String preview)throws Exception{var body=new HashMap<String,Object>(Map.of("requestId",id,"grant",GRANT,"cardHandle",HANDLE,"reader",readers?"isolated-source":"","mode",mode));if(preview!=null)body.put("previewId",preview);return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+bridge.port()+"/bridge/card-action")).header("Origin",ORIGIN).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body))).build(),HttpResponse.BodyHandlers.ofString());}
 void run()throws Exception{
  start();try{
   UUID profile=prepare("PROFILE",1);var r=send(profile,"SUBMIT");check(r.statusCode()==200,r.body());check(cardWrites==1&&pinVerifications==0,"Profile uses no PIN and writes once");
   UUID image=prepare("PHOTO",2);r=send(image,"SUBMIT");check(r.statusCode()==200,r.body());check(cardWrites==2&&pinVerifications==0,"Photo uses no PIN");
   card.connect("isolated-source");for(int i=0;i<5;i++)try{card.verifyPin("000000".toCharArray());}catch(CardError expected){}card.disconnect();int verified=pinVerifications;
   UUID reset=prepare("RESET_PIN",3);r=send(reset,"SUBMIT");check(r.statusCode()==200,r.body());check(cardWrites==3&&pinVerifications==verified,"Blocked PIN reset without customer PIN");
   card.connect("isolated-source");check(card.maintenanceContext().pinChangeRequired(),"First-use flag on actual applet");card.verifyPin("111111".toCharArray());try{card.readProfile();throw new AssertionError("First-use requirement missing");}catch(CardError expected){}card.disconnect();
   UUID lost=prepare("RESET_PIN",4);loseCardReply=true;r=send(lost,"SUBMIT");check(r.statusCode()==409,r.body());int writes=cardWrites;try(var journal=new IssuanceJournal(dir.resolve("journal.sqlite"))){check(journal.pending().state().equals("WRITE_STARTED"),"Unknown card result retained");}r=send(lost,"RECOVER");check(r.statusCode()==200,r.body());check(cardWrites==writes,"Recovery reads proof, no duplicate reset");
   UUID ack=prepare("RESET_PIN",5);loseAck=true;r=send(ack,"SUBMIT");check(r.statusCode()==409,r.body());writes=cardWrites;readers=false;r=send(ack,"RECOVER");check(r.statusCode()==200,r.body());check(cardWrites==writes,"Lost ACK recovers without card");readers=true;
   UUID old=prepare("RESET_PIN",6);oldApplet=true;r=send(old,"SUBMIT");check(r.statusCode()==409,r.body());check(!operations.containsKey(old),"Old CAP rejected before creating reset operation");oldApplet=false;
   denyGrant=true;UUID denied=prepare("RESET_PIN",6);r=send(denied,"SUBMIT");check(r.statusCode()==409&&cardWrites==writes,"Denied grant cannot write");
   try(var journal=new IssuanceJournal(dir.resolve("journal.sqlite"))){check(journal.pending()==null,"Completed journal cleared");}
   denyGrant=false;card.connect("isolated-source");for(int i=0;i<5;i++)try{card.verifyPin("000000".toCharArray());}catch(CardError expected){}card.disconnect();
   UUID unsupported=prepare("UNLOCK_PIN",6);unlockUnsupported=true;r=send(unsupported,"SUBMIT");check(r.statusCode()==409&&r.body().contains("chưa hỗ trợ mở khóa giữ nguyên PIN"),r.body());check(!operations.containsKey(unsupported),"Unsupported unlock rejected before reservation");unlockUnsupported=false;
   UUID unlock=prepare("UNLOCK_PIN",6);int before=cardWrites;r=send(unlock,"SUBMIT");check(r.statusCode()==200,r.body());check(cardWrites==before+1,"Unlock writes exactly once");
   card.connect("isolated-source");check(card.getStatus().tries()==5,"Unlock restores retries");check(card.maintenanceContext().pinChangeRequired(),"Unlock preserves mandatory PIN change");card.verifyPin("111111".toCharArray());card.disconnect();
   UUID unlockAck=prepare("UNLOCK_PIN",7);loseAck=true;r=send(unlockAck,"SUBMIT");check(r.statusCode()==409,r.body());writes=cardWrites;readers=false;r=send(unlockAck,"RECOVER");check(r.statusCode()==200&&cardWrites==writes,"Unlock ACK recovery never repeats mutation");readers=true;
   System.out.println("PASS: loopback admin profile/photo/reset on actual applet source, no customer PIN, blocked PIN recovery, first-use enforcement, lost card reply/ACK without replay, old CAP/denied grant fail closed.");
  }finally{if(bridge!=null)bridge.close();if(server!=null)server.stop(0);card.disconnect();}
 }
 public static void main(String[] args)throws Exception{new CounterAdminEndToEnd().run();}
}
