package vn.transport.desktop;

import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import javax.smartcardio.*;
import com.sun.net.httpserver.HttpServer;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import vn.transport.desktop.application.*;
import vn.transport.desktop.bridge.LocalCardBridge;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.CardTransport;
import vn.transport.desktop.model.*;
import vn.transport.desktop.persistence.IssuanceJournal;
import static org.junit.jupiter.api.Assertions.*;

class WebCardActionBridgeTest {
 @TempDir Path temporary; String storageFeature="01010101079000",protectedError;
 final ObjectMapper json=new ObjectMapper().registerModule(new JavaTimeModule()).disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
 final UUID id=UUID.randomUUID();final String handle="a".repeat(32),origin="http://127.0.0.1:4201",grant="f".repeat(64),terminal="WEB-ACTION-TEST";
 final LocalDate today=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
 HttpServer backend;LocalCardBridge bridge;CardTaskQueue queue;String backendUrl,base;String kind="PASS",actualHandle=handle;boolean deny,readersAvailable=true,fullCard;ObjectNode intent;int writes,commands,verifications,confirms,revision=1;final List<String> requests=new ArrayList<>();
 byte[] preparedPhoto={1,2,3,4,5},actualPhoto=new byte[0],upload;
 UUID receiptId=new UUID(0,0);int receiptKind=3,startOffset;boolean loseAck;
 String actualName="Old name";LocalDate actualBirth=LocalDate.of(2000,1,1);int actualPriority;
 @BeforeEach void setup()throws Exception{
  backend=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  backend.createContext("/",x->{try{
   if(AttemptHttpFixture.begin(x))return;
   String path=x.getRequestURI().getPath();requests.add(path);int status=200;JsonNode body;
   assertEquals(grant,x.getRequestHeaders().getFirst("X-Bridge-Grant"));assertEquals(terminal,x.getRequestHeaders().getFirst("X-Terminal-Id"));
   if(deny){status=403;body=json.valueToTree(Map.of("message","Grant denied"));}
   else if(path.contains("/action-authorizations/")){var action=json.createObjectNode().put("kind",kind);if(kind.equals("PASS"))action.put("scope",1).put("start",today.plusDays(startOffset).toString()).put("feeConfirmed",false).put("expectedFee",200000);var auth=json.createObjectNode().put("requestId",id.toString()).put("actor","staff").put("terminalId",terminal).put("cardHandle",handle);auth.set("action",action);body=auth;}
   else if(path.endsWith("/pricing"))body=json.valueToTree(PricingClientTest.policy());
   else if(path.endsWith("/photo"))body=json.valueToTree(Map.of("photoBase64",Base64.getEncoder().encodeToString(preparedPhoto)));
   else if(path.endsWith("/confirm")){var receipt=json.readTree(x.getRequestBody());receipt.fields().forEachRemaining(f->intent.set(f.getKey(),f.getValue()));intent.put("status",kind.equals("PASS")?receipt.path("result").asText():"CONFIRMED");body=intent;confirms++;if(loseAck){loseAck=false;status=503;body=json.valueToTree(Map.of("message","Lost ACK"));}}
   else if(x.getRequestMethod().equals("POST")&&(path.endsWith("/travel-intents")||path.endsWith("/card-operations"))){intent=(ObjectNode)json.readTree(x.getRequestBody());intent.put("status","PENDING").put("createdBy","staff").put("terminalId",terminal);if(kind.equals("PASS"))intent.put("fee",200000);body=intent;}
   else if(intent!=null)body=intent;
   else{status=404;body=json.valueToTree(Map.of("message","not found"));}
   byte[] bytes=json.writeValueAsBytes(body);x.getResponseHeaders().set("Content-Type","application/json");x.sendResponseHeaders(status,bytes.length);x.getResponseBody().write(bytes);
  }finally{x.close();}});backend.start();backendUrl="http://127.0.0.1:"+backend.getAddress().getPort();
  var transport=new CardTransport(){
   public List<String> readers(){return readersAvailable?List.of("Reader"):List.of();}
   public void connect(String reader){}public void disconnect(){}
   public ResponseAPDU transmit(CommandAPDU c){commands++;return switch(c.getINS()){
    case 0xA4->reply("9000");case 0x21->reply(storageFeature);case 0x10->reply(fullCard?"020105FF9000":"0201050F9000");case 0x12->reply("02"+actualHandle+"01".repeat(16)+"9000");
    case 0x13->{var b=java.nio.ByteBuffer.allocate(8).putShort((short)revision).putShort((short)actualPhoto.length).putShort((short)2048).putShort((short)0x9000);yield new ResponseAPDU(b.array());}
    case 0x14->{var b=java.nio.ByteBuffer.allocate(21).putLong(receiptId.getMostSignificantBits()).putLong(receiptId.getLeastSignificantBits()).put((byte)receiptKind).putShort((short)revision).putShort((short)0x9000);yield new ResponseAPDU(b.array());}
    case 0x30->{if(protectedError!=null)yield reply(protectedError);byte[] name=actualName.getBytes(java.nio.charset.StandardCharsets.UTF_8);var b=java.nio.ByteBuffer.allocate(4+3+name.length+7+4+2).put((byte)1).putShort((short)1).put((byte)'T').put((byte)2).putShort((short)name.length).put(name).put((byte)3).putShort((short)4);TravelClientTest.date(b,actualBirth);b.put((byte)4).putShort((short)1).put((byte)actualPriority).putShort((short)0x9000);yield new ResponseAPDU(b.array());}
    case 0x50->{var b=java.nio.ByteBuffer.wrap(c.getData());assertEquals(id,new UUID(b.getLong(),b.getLong()));assertEquals(revision,b.getShort()&65535);byte[] name=new byte[b.get()&255];b.get(name);actualName=new String(name,java.nio.charset.StandardCharsets.UTF_8);actualBirth=LocalDate.of(b.getShort()&65535,b.get()&255,b.get()&255);actualPriority=b.get()&255;receiptId=id;receiptKind=1;writes++;revision++;yield reply("9000");}
    case 0x52->{var b=java.nio.ByteBuffer.wrap(c.getData());assertEquals(id,new UUID(b.getLong(),b.getLong()));assertEquals(revision,b.getShort()&65535);upload=new byte[b.getShort()&65535];yield reply("9000");}
    case 0x53->{var b=java.nio.ByteBuffer.wrap(c.getData());int offset=b.getShort()&65535;int count=b.remaining();b.get(upload,offset,count);yield reply("9000");}
    case 0x54->{var b=java.nio.ByteBuffer.wrap(c.getData());assertEquals(id,new UUID(b.getLong(),b.getLong()));actualPhoto=upload;receiptId=id;receiptKind=2;revision++;writes++;yield reply("9000");}
    case 0x55->{var b=java.nio.ByteBuffer.wrap(c.getData());int offset=b.getShort()&65535,count=b.get()&255;var response=java.nio.ByteBuffer.allocate(count+2).put(actualPhoto,offset,count).putShort((short)0x9000);yield new ResponseAPDU(response.array());}
    case 0x15->reply("039000");case 0x16->reply("009000");case 0x60->reply("00010007A1209000");case 0x7A->reply("009000");
    case 0x51->{assertTrue(fullCard);var b=java.nio.ByteBuffer.wrap(c.getData());assertEquals(id,new UUID(b.getLong(),b.getLong()));receiptId=id;receiptKind=3;writes++;revision++;yield reply("9000");}
    case 0x7B,0x7F->{assertTrue(fullCard);var b=java.nio.ByteBuffer.wrap(c.getData());assertEquals(id,new UUID(b.getLong(),b.getLong()));writes++;yield passReceipt();}
    case 0x20->{verifications++;yield reply("9000");}case 0x11->reply("9000");
    default->{writes++;throw new AssertionError("Unexpected write APDU");}
   };}
  };
  Path credential=temporary.resolve("terminal.properties");Files.writeString(credential,"terminal.id="+terminal+"\nterminal.key="+"b".repeat(64));
  queue=new CardTaskQueue();bridge=new LocalCardBridge(0,backendUrl,credential,temporary.resolve("journal.sqlite"),new CardClient(transport),Set.of(origin),queue);base="http://127.0.0.1:"+bridge.port();
 }
 ResponseAPDU reply(String hex){return new ResponseAPDU(HexFormat.of().parseHex(hex));}
 ResponseAPDU passReceipt(){
  var price=PricingClientTest.policy().quote("RENEW",1,0);byte[] raw=HexFormat.of().parseHex(ScheduledPassTest.receipt(id,2,3,1,true,200000,500000,300000,1,0,List.of(new PassPeriod(1,today,today.plusDays(29)))));
  var header=java.nio.ByteBuffer.wrap(raw);header.position(21);TravelClientTest.date(header,today);
  var b=java.nio.ByteBuffer.allocate(raw.length+17).put(raw,0,raw.length-2);TravelClientTest.date(b,today);b.putInt(price.version()).putInt(price.basePrice());for(int discount:price.discounts())b.put((byte)discount);b.put((byte)price.priorityCode()).putShort((short)0x9000);return new ResponseAPDU(b.array());
 }
 ObjectNode request(String mode){return json.createObjectNode().put("requestId",id.toString()).put("grant",grant).put("reader","Reader").put("cardHandle",handle).put("mode",mode).put("pin",mode.equals("RECOVER")?"":"234567").put("newPin",kind.equals("PIN")?"345678":"");}
 HttpResponse<String> send(ObjectNode body)throws Exception{return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(base+"/bridge/card-action")).header("Origin",origin).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body))).build(),HttpResponse.BodyHandlers.ofString());}
 @AfterEach void stop(){bridge.close();queue.close();backend.stop(0);}

 @Test void deniedGrantCannotReadOrWriteTheCard()throws Exception{deny=true;var result=send(request("SUBMIT"));assertEquals(409,result.statusCode());assertEquals(0,commands);assertEquals(0,writes);assertFalse(result.body().contains("234567"));}
 @Test void legacyStorageFeatureIsReportedToWebBeforeSendingPinOrWriting()throws Exception{
  kind="PIN";storageFeature="6D00";var result=send(request("SUBMIT"));assertEquals(409,result.statusCode(),result.body());assertTrue(json.readTree(result.body()).path("message").asText().contains("mã hóa"));assertEquals(0,verifications);assertEquals(0,writes);assertFalse(result.body().contains("234567"));
 }
 @Test void protectedDataErrorOnReadbackKeepsOneWriteAndIsReportedToWeb()throws Exception{
  prepareMaintenance("PROFILE");protectedError="6984";var result=send(request("SUBMIT"));assertEquals(409,result.statusCode(),result.body());assertTrue(json.readTree(result.body()).path("message").asText().contains("Dữ liệu mã hóa"));assertEquals(1,writes);assertFalse(result.body().contains("234567"));assertFalse(json.readTree(result.body()).path("safeToSubmit").asBoolean());
 }
 @Test void unknownFieldsAndMalformedPinNeverContactBackendOrCard()throws Exception{
  assertEquals(400,send(request("SUBMIT").put("pin","123x56")).statusCode());assertEquals(400,send(request("SUBMIT").put("unexpected",true)).statusCode());assertTrue(requests.isEmpty());assertEquals(0,commands);
 }
 @Test void missingPreviewCannotStartPassPurchase()throws Exception{var result=send(request("SUBMIT"));assertEquals(409,result.statusCode());assertTrue(result.body().contains("safeToSubmit"));assertEquals(0,commands);assertEquals(0,writes);}
 @Test void wrongPhysicalCardIsRejectedBeforePinVerification()throws Exception{
  kind="PIN";actualHandle="b".repeat(32);var result=send(request("SUBMIT"));assertEquals(409,result.statusCode());assertTrue(result.body().contains("Không đúng thẻ"));assertEquals(0,verifications);assertEquals(0,writes);
 }
 @Test void cardIdentityReadNeedsNoPinAndCannotWrite()throws Exception{
  kind="READ_CARD";var result=send(request("PREVIEW").put("pin","").put("newPin",""));assertEquals(200,result.statusCode(),result.body());
  var body=json.readTree(result.body());assertEquals("READ",body.path("status").asText());assertEquals(handle,body.path("cardHandle").asText());assertEquals(0,writes);assertEquals(0,verifications);assertEquals(1,requests.size());
  assertEquals(409,send(request("SUBMIT").put("pin","")).statusCode());assertEquals(0,writes);
 }
 @Test void wrongCardCannotBeAcceptedByTheReadButton()throws Exception{
  kind="READ_CARD";actualHandle="b".repeat(32);var result=send(request("PREVIEW").put("pin","").put("newPin",""));
  assertEquals(409,result.statusCode(),result.body());assertTrue(result.body().contains("Không đúng thẻ"));assertEquals(0,writes);assertEquals(0,verifications);
 }
 @Test void switchingCardsAfterSuccessfulReadCannotWriteTheOtherCardsProfile()throws Exception{
  kind="READ_CARD";assertEquals(200,send(request("PREVIEW").put("pin","").put("newPin","")).statusCode());
  prepareMaintenance("PROFILE");actualHandle="b".repeat(32);var result=send(request("SUBMIT"));
  assertEquals(409,result.statusCode(),result.body());assertTrue(result.body().contains("Không đúng thẻ"));assertEquals(0,writes);assertEquals(0,confirms);assertEquals(0,verifications);assertEquals("Old name",actualName);
 }
 @Test void completedPassCanBeRecoveredWithoutReaderOrPin()throws Exception{
  readersAvailable=false;intent=json.createObjectNode().put("id",id.toString()).put("cardHandle",handle).put("status","SUCCESS").put("balanceAfter",300000);
  var result=send(request("RECOVER").put("reader",""));assertEquals(200,result.statusCode());assertEquals("SUCCESS",json.readTree(result.body()).path("status").asText());assertEquals(0,commands);assertEquals(0,writes);
 }
 @Test void insufficientPassResultIsConciseAndIncludesNavigationReason()throws Exception{
  kind="PASS";readersAvailable=false;intent=json.createObjectNode().put("id",id.toString()).put("cardHandle",handle).put("status","REJECTED").put("balanceAfter",0).put("reason","INSUFFICIENT");
  var result=send(request("RECOVER").put("reader",""));assertEquals(200,result.statusCode(),result.body());var body=json.readTree(result.body());assertEquals("Số dư không đủ",body.path("message").asText());assertEquals("INSUFFICIENT",body.path("reason").asText());assertEquals(0,writes);
 }
 @Test void savedPassReceiptRecoversThroughHttpWithoutReplayingTheCard()throws Exception{
  readersAvailable=false;var price=PricingClientTest.policy().quote("RENEW",1,0);var pass=new PassPeriod(1,today,today.plusDays(29));
  var r=new TravelRequest(id,handle,1,500000,"RENEW",1,0,today,true,false,true,today,price);
  var receipt=new TravelReceipt(id,2,"RENEW",1,0,today,true,price.payable(),500000,300000,"SUCCESS","OK",1,today,today.plusDays(29),List.of(pass),today,price);
  intent=json.valueToTree(r);intent.put("status","PENDING").put("createdBy","staff").put("terminalId",terminal).put("fee",price.payable());
  try(var journal=new IssuanceJournal(temporary.resolve("journal.sqlite"))){journal.startTravel(id,json.writeValueAsString(r),backendUrl,"staff",terminal);journal.state(id,"RESERVED");journal.state(id,"WRITE_STARTED");journal.saveTravelReceipt(id,json.writeValueAsString(receipt));}
  var result=send(request("RECOVER").put("reader",""));assertEquals(200,result.statusCode(),result.body());assertEquals(1,confirms);assertEquals(0,commands);assertEquals(0,writes);
  try(var journal=new IssuanceJournal(temporary.resolve("journal.sqlite"))){assertNull(journal.pending());}
 }
 @Test void aBusyCounterCannotStartAnotherWebOperation()throws Exception{
  try(var lease=queue.reserve("DESKTOP")){var result=send(request("SUBMIT"));assertEquals(409,result.statusCode());assertTrue(requests.isEmpty());assertEquals(0,commands);}
 }
 @Test void previewAndPassPurchaseUseTheBrowserUuidAndRecoveryDoesNotBuyTwice()throws Exception{
  fullCard=true;kind="READ_PASS";var preview=send(request("PREVIEW"));assertEquals(200,preview.statusCode(),preview.body());String previewId=json.readTree(preview.body()).path("previewId").asText();assertFalse(previewId.isBlank());assertEquals(0,writes);
  kind="PASS";var result=send(request("SUBMIT").put("previewId",previewId));assertEquals(200,result.statusCode(),result.body());assertEquals("SUCCESS",json.readTree(result.body()).path("status").asText());assertEquals(id.toString(),intent.path("id").asText());assertEquals(1,writes);assertEquals(1,confirms);
  readersAvailable=false;assertEquals(200,send(request("RECOVER").put("reader","")).statusCode());assertEquals(1,writes);assertEquals(1,confirms);
 }
 @Test void manualStartIsRejectedBeforeCreatingOrWritingAPass()throws Exception{
  fullCard=true;kind="READ_PASS";var preview=send(request("PREVIEW"));assertEquals(200,preview.statusCode(),preview.body());var body=json.readTree(preview.body());assertEquals(today.toString(),body.path("bookingDate").asText());
  kind="PASS";startOffset=1;var result=send(request("SUBMIT").put("previewId",body.path("previewId").asText()));assertEquals(409,result.statusCode(),result.body());assertTrue(result.body().contains("Ngày bắt đầu được tính tự động"));assertEquals(0,writes);assertNull(intent);
 }
 @Test void authenticatedPinChangeUsesTheBrowserUuidAndRecoveryDoesNotChangeAgain()throws Exception{
  fullCard=true;kind="PIN";var result=send(request("SUBMIT"));assertEquals(200,result.statusCode(),result.body());assertEquals("CONFIRMED",json.readTree(result.body()).path("status").asText());assertEquals(id.toString(),intent.path("id").asText());assertEquals(1,writes);assertTrue(verifications>=2);assertEquals(1,confirms);
  readersAvailable=false;assertEquals(200,send(request("RECOVER").put("reader","")).statusCode());assertEquals(1,writes);assertEquals(1,confirms);
 }
 void prepareMaintenance(String operationKind)throws Exception{
  kind=operationKind;fullCard=true;intent=json.createObjectNode().put("id",id.toString()).put("cardHandle",handle).put("kind",kind).put("expectedRevision",1).put("createdBy","staff").put("terminalId",terminal).put("status","PENDING");
  if(kind.equals("PROFILE"))intent.put("fullName","Updated profile").put("birthDate","2001-02-03").put("priorityCode",1).put("photoLength",0);
  else intent.put("photoLength",preparedPhoto.length).put("photoDigest",HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(preparedPhoto)));
 }
 @Test void preparedWebProfileWritesImmediatelyAndConfirmsReadback()throws Exception{
  prepareMaintenance("PROFILE");var result=send(request("SUBMIT"));assertEquals(200,result.statusCode(),result.body());assertEquals("CONFIRMED",intent.path("status").asText());assertEquals("Updated profile",actualName);assertEquals(1,actualPriority);assertEquals(LocalDate.of(2001,2,3),actualBirth);assertEquals(1,writes);assertEquals(1,confirms);
  readersAvailable=false;assertEquals(200,send(request("RECOVER").put("reader","")).statusCode());assertEquals(1,writes);
 }
 @Test void preparedWebPhotoWritesExactBytesAndConfirmsReadback()throws Exception{
  prepareMaintenance("PHOTO");var result=send(request("SUBMIT"));assertEquals(200,result.statusCode(),result.body());assertArrayEquals(preparedPhoto,actualPhoto);assertEquals("CONFIRMED",intent.path("status").asText());assertEquals(1,writes);assertEquals(1,confirms);assertEquals(2,revision);
 }
 @Test void lostProfileConfirmationRecoversWithoutAnotherProfileWrite()throws Exception{
  prepareMaintenance("PROFILE");loseAck=true;assertEquals(409,send(request("SUBMIT")).statusCode());assertEquals(1,writes);
  var result=send(request("RECOVER"));assertEquals(200,result.statusCode(),result.body());assertEquals(1,writes);assertEquals(1,confirms);try(var journal=new IssuanceJournal(temporary.resolve("journal.sqlite"))){assertNull(journal.pending());}
 }
 @Test void recoveryOfAnUnwrittenPreparedProfileRequiresExplicitContinuation()throws Exception{
  prepareMaintenance("PROFILE");var result=send(request("RECOVER"));assertEquals(409,result.statusCode(),result.body());assertTrue(json.readTree(result.body()).path("safeToSubmit").asBoolean());assertEquals(0,writes);assertEquals(0,verifications);
  assertEquals(200,send(request("SUBMIT")).statusCode());assertEquals(1,writes);
 }
}
