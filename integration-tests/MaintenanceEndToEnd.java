import java.util.*;
import java.nio.file.*;
import java.time.LocalDate;
import javax.smartcardio.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.CardTransport;
import vn.transport.desktop.persistence.IssuanceJournal;

public class MaintenanceEndToEnd {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static class LossyCard implements CardTransport {
  final IssuanceEndToEnd.SourceCard source=new IssuanceEndToEnd.SourceCard();int lose=-1;int writes;
  public List<String> readers(){return source.readers();}public void connect(String n){source.connect(n);}public void disconnect(){source.disconnect();}
  public ResponseAPDU transmit(CommandAPDU c)throws CardError {var r=source.transmit(c);if(c.getINS()==0x50||c.getINS()==0x51||c.getINS()==0x54)writes++;if(c.getINS()==lose&&r.getSW()==0x9000){lose=-1;throw new CardError(CardError.Kind.CONNECTION,"Lost APDU after commit");}return r;}
 }
 static UUID webRequest(String handle,int revision)throws Exception {
  var http=java.net.http.HttpClient.newBuilder().cookieHandler(new java.net.CookieManager(null,java.net.CookiePolicy.ACCEPT_ORIGINAL_SERVER)).build();var json=new com.fasterxml.jackson.databind.ObjectMapper();String base="http://127.0.0.1:8081";
  var csrf=http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base+"/api/v1/auth/csrf")).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());
  String token=json.readTree(csrf.body()).path("token").asText();
  var login=http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base+"/api/v1/auth/login")).header("X-CSRF-TOKEN",token).header("Content-Type","application/json").POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"username\":\"admin\",\"password\":\"Test-only-password-2026\"}")).build(),java.net.http.HttpResponse.BodyHandlers.ofString());check(login.statusCode()==200,"Web login");
  csrf=http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base+"/api/v1/auth/csrf")).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());token=json.readTree(csrf.body()).path("token").asText();
  UUID id=UUID.randomUUID();String payload=json.writeValueAsString(Map.of("id",id.toString(),"cardHandle",handle,"kind","PROFILE","expectedRevision",revision,"fullName","Hồ Sơ Qua Web","birthDate","1998-01-02","priorityCode",0));
  var reply=http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base+"/api/v1/card-operations")).header("X-CSRF-TOKEN",token).header("Content-Type","application/json").POST(java.net.http.HttpRequest.BodyPublishers.ofString(payload)).build(),java.net.http.HttpResponse.BodyHandlers.ofString());check(reply.statusCode()==200,"Web profile request");return id;
 }
 public static void main(String[] args)throws Exception {
  Path out=Path.of("integration-tests/target/maintenance-e2e");Files.createDirectories(out);
  Path credential=Path.of("integration-tests/target/issuance-e2e/terminal.properties");
  var backend=IssuanceEndToEnd.login("http://127.0.0.1:8081",credential);var physical=new LossyCard();var c=new CardClient(physical);c.connect("source");
  try(var j=new IssuanceJournal(out.resolve(UUID.randomUUID()+".sqlite"))) {
   var issued=new vn.transport.desktop.application.IssuanceService(c,backend,j).issue("Hồ Sơ Gốc",LocalDate.of(2000,1,1),0,"123456".toCharArray());
   var svc=new MaintenanceService(c,backend,j);
   var changed=svc.submit("PROFILE","Nguyễn Đã Sửa",LocalDate.of(1999,2,3),2,"123456".toCharArray(),new char[0],null,null);
   check(changed.status().equals("CONFIRMED")&&j.pending()==null,"Profile confirm");
   check(svc.read("123456".toCharArray()).profile().name().equals("Nguyễn Đã Sửa"),"Read profile");
   java.awt.image.BufferedImage image=new java.awt.image.BufferedImage(120,160,java.awt.image.BufferedImage.TYPE_INT_RGB);Path file=out.resolve("photo.png");javax.imageio.ImageIO.write(image,"png",file.toFile());byte[] photo=PhotoPreparation.prepare(file);
   svc.submit("PHOTO",null,null,0,"123456".toCharArray(),new char[0],photo,null);
   check(Arrays.equals(photo,svc.read("123456".toCharArray()).photo()),"Photo readback exact");
   physical.lose=0x50;int before=physical.writes;
   try{svc.submit("PROFILE","Mất ACK Thẻ",LocalDate.of(1999,2,3),1,"123456".toCharArray(),new char[0],null,null);throw new AssertionError("Expected lost APDU");}catch(CardError expected){check(j.pending().state().equals("WRITE_STARTED"),"Retain journal");}
   var wrong=new CardClient(new IssuanceEndToEnd.SourceCard());wrong.connect("test");int tries=physical.source.verifications;
   try{new MaintenanceService(wrong,backend,j).recover("123456".toCharArray());throw new AssertionError("Wrong card accepted");}catch(CardError|IllegalStateException expected){check(physical.source.verifications==tries,"Wrong card no PIN");}
   c.connect("source");svc.recover("123456".toCharArray());check(physical.writes==before+1&&j.pending()==null,"No duplicate profile write");
   var proxy=IssuanceEndToEnd.lossyProxy(java.net.URI.create("http://127.0.0.1:8081"));
   try {
    var proxyBackend=IssuanceEndToEnd.login("http://127.0.0.1:"+proxy.getAddress().getPort(),credential);var viaProxy=new MaintenanceService(c,proxyBackend,j);
    try{viaProxy.submit("PIN",null,null,0,"123456".toCharArray(),"654321".toCharArray(),null,null);throw new AssertionError("Expected lost HTTP ACK");}catch(IllegalStateException expected){check(j.pending()!=null,"PIN journal survives ACK loss");}
    int verifications=physical.source.verifications;viaProxy.recover(new char[0]);check(physical.source.verifications==verifications&&j.pending()==null,"PIN receipt recovery without probing PINs");
    check(viaProxy.read("654321".toCharArray()).profile().name().equals("Mất ACK Thẻ"),"New PIN works");
   } finally{proxy.stop(0);}
   check(backend.maintenance(issued.cardHandle()).path("snapshot").path("revision").asInt()==5,"Backend revision 5");
   UUID web=webRequest(issued.cardHandle(),5);
   try{svc.submit("PROFILE","Local While Web Pending",LocalDate.of(2000,1,1),0,"654321".toCharArray(),new char[0],null,null);throw new AssertionError("Pending web request must block new operation");}catch(BackendClient.Failure expected){check(expected.status()==409&&j.pending()==null,"Definite reservation rejection clears only PREPARING");}
   svc.submit("PROFILE","",null,-1,"654321".toCharArray(),new char[0],null,web);
   check(svc.read("654321".toCharArray()).profile().name().equals("Hồ Sơ Qua Web"),"Web -> claim -> actual applet -> confirm");
   Files.writeString(out.resolve("result.json"),"{\"status\":\"PASS\",\"cardId\":\""+issued.id()+"\",\"handle\":\""+issued.cardHandle()+"\"}");
  }
  System.out.println("PASS: maintenance profile/photo/PIN, APDU ACK loss, HTTP ACK loss, wrong-card guard, no duplicate write or automatic PIN probe (source doubles, not JCIDE).");
 }
}
