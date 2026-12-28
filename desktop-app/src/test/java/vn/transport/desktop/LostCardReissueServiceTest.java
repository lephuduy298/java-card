package vn.transport.desktop;

import java.util.*;
import java.nio.*;
import java.nio.file.*;
import java.net.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.persistence.IssuanceJournal;
import static org.junit.jupiter.api.Assertions.*;

class LostCardReissueServiceTest {
 @TempDir Path temp;HttpServer server;BackendClient api;final ObjectMapper json=new ObjectMapper();
 final UUID id=UUID.randomUUID(),issuanceId=UUID.randomUUID();final String handle="b".repeat(32);Issuance issuance;boolean confirmed,loseAck;int authorizations,confirmations;
 byte[] proof(){return ByteBuffer.allocate(127).put(new byte[]{'T','M','A','P',1,8}).put(HexFormat.of().parseHex(handle)).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)1).put(new byte[66]).putShort((short)2).putShort((short)0).put((byte)1).put(new byte[16]).array();}
 String wire(byte[] data){return HexFormat.of().formatHex(data)+"9000";}
 String identity(){return "02"+handle+issuanceId.toString().replace("-","")+"9000";}
 @BeforeEach void setup()throws Exception{
  issuance=new Issuance(issuanceId,id,"TEST-COUNTER","admin",handle,"TC2026000002","Passenger",java.time.LocalDate.of(2000,1,1),0,"digest","CONFIRMED","WEB",null,null,true,"0912345678",id);
  server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);server.createContext("/",x->{try{
   String path=x.getRequestURI().getPath();int status=200;Object body;
   if(path.endsWith("/csrf"))body=Map.of("token","csrf");
   else if(path.endsWith("/login"))body=Map.of("username","admin","roles",List.of("ADMIN"));
   else if(path.endsWith("/reissue-authorize")){authorizations++;var request=json.readTree(x.getRequestBody());assertFalse(request.has("pin"));body=Map.of("authorizationHex","00".repeat(122),"commandHex","0001e84800");}
   else if(path.endsWith("/reissue-confirm")){confirmations++;assertEquals(HexFormat.of().formatHex(proof()),json.readTree(x.getRequestBody()).path("proofHex").asText());if(loseAck){loseAck=false;status=503;body=Map.of("message","lost ack");}else{confirmed=true;body=Map.of("id",id,"status","CONFIRMED");}}
   else body=Map.of("id",id,"status",confirmed?"CONFIRMED":"PENDING","newCard",Map.of("id",issuanceId,"cardHandle",handle));
   byte[] bytes=json.writeValueAsBytes(body);x.sendResponseHeaders(status,bytes.length);x.getResponseBody().write(bytes);
  }finally{x.close();}});server.start();api=new BackendClient("http://127.0.0.1:"+server.getAddress().getPort(),new BackendClient.TerminalCredential("TEST-COUNTER","a".repeat(64)));api.login("admin","password".toCharArray());
 }
 @AfterEach void stop(){server.stop(0);}
 CardClientTest.Script beforeWrite(){return new CardClientTest.Script(identity(),"01019000","0001000000009000",wire(ByteBuffer.allocate(23).put(new byte[]{1,1}).putShort((short)1).putShort((short)0).put((byte)0).put(new byte[16]).array()),"9000");}
 @Test void exactRestoreIsOnceAndConfirmedRequestsNeverWriteAgain()throws Exception{
  var script=beforeWrite();script.replies.add(new javax.smartcardio.ResponseAPDU(HexFormat.of().parseHex(wire(proof()))));
  try(var journal=new IssuanceJournal(temp.resolve("restore.sqlite"))){var service=new LostCardReissueService(new CardClient(script),api,journal);assertEquals("CONFIRMED",service.execute(issuance).path("status").asText());assertNull(journal.pending());service.execute(issuance);}
  assertEquals(1,script.commands.stream().filter(c->c.getINS()==0x90).count());assertTrue(script.commands.stream().noneMatch(c->c.getINS()==0x20));assertEquals(1,authorizations);
 }
 @Test void lostCardReplyOnlyRecoversTheDurableReceiptAfterRestart()throws Exception{
  var first=beforeWrite();first.replies.add(new CardError(CardError.Kind.CONNECTION,"lost card response"));Path path=temp.resolve("lost-card.sqlite");
  try(var journal=new IssuanceJournal(path)){assertThrows(CardError.class,()->new LostCardReissueService(new CardClient(first),api,journal).execute(issuance));assertEquals("WRITE_STARTED",journal.pending().state());}
  var second=new CardClientTest.Script(identity(),"01019000",wire(proof()));try(var journal=new IssuanceJournal(path)){assertEquals("CONFIRMED",new LostCardReissueService(new CardClient(second),api,journal).execute(issuance).path("status").asText());assertNull(journal.pending());}
  assertEquals(1,authorizations);assertTrue(second.commands.stream().noneMatch(c->c.getINS()==0x90||c.getINS()==0x88));assertEquals(1,second.commands.stream().filter(c->c.getINS()==0x8D).count());
 }
 @Test void lostServerAckUsesSavedProofWithoutTouchingTheChip()throws Exception{
  loseAck=true;var script=beforeWrite();script.replies.add(new javax.smartcardio.ResponseAPDU(HexFormat.of().parseHex(wire(proof()))));Path path=temp.resolve("lost-ack.sqlite");
  try(var journal=new IssuanceJournal(path)){assertThrows(BackendClient.Failure.class,()->new LostCardReissueService(new CardClient(script),api,journal).execute(issuance));assertNotNull(journal.maintenanceProof(id));}
  var disconnected=new CardClientTest.Script();try(var journal=new IssuanceJournal(path)){assertEquals("CONFIRMED",new LostCardReissueService(new CardClient(disconnected),api,journal).execute(issuance).path("status").asText());assertNull(journal.pending());}
  assertTrue(disconnected.commands.isEmpty());assertEquals(2,confirmations);assertEquals(1,authorizations);
 }
 @Test void oldAppletIsRejectedBeforeRestoreAuthorizationOrJournalWrite()throws Exception{
  var script=new CardClientTest.Script(identity(),"6d00");try(var journal=new IssuanceJournal(temp.resolve("old.sqlite"))){assertThrows(CardError.class,()->new LostCardReissueService(new CardClient(script),api,journal).execute(issuance));assertNull(journal.pending());}assertEquals(0,authorizations);
 }
}
