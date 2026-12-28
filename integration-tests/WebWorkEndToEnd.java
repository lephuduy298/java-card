import java.util.*;
import java.nio.file.*;
import java.time.LocalDate;
import java.net.*;
import java.net.http.*;
import javax.smartcardio.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import com.fasterxml.jackson.databind.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.CardTransport;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Actual web HTTP contracts + desktop services + source applet under API doubles. */
public class WebWorkEndToEnd {
 public static class Web {
  final ObjectMapper json=new ObjectMapper();final HttpClient http=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ORIGINAL_SERVER)).build();final String base;String csrf;
  public Web(String base)throws Exception{this.base=base;csrf=get("/api/v1/auth/csrf").path("token").asText();post("/api/v1/auth/login",Map.of("username","admin","password","Test-only-password-2026"));csrf=get("/api/v1/auth/csrf").path("token").asText();}
  public JsonNode get(String path)throws Exception{return request("GET",path,null);}
  public JsonNode post(String path,Object body)throws Exception{return request("POST",path,body);}
  JsonNode request(String method,String path,Object body)throws Exception{var b=HttpRequest.newBuilder(URI.create(base+path));if(!method.equals("GET"))b.header("X-CSRF-TOKEN",csrf);b.header("Content-Type","application/json");b.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));var r=http.send(b.build(),HttpResponse.BodyHandlers.ofString());if(r.statusCode()!=200)throw new IllegalStateException("HTTP "+r.statusCode()+" "+r.body());return json.readTree(r.body());}
  public JsonNode prepare(String name,String photo)throws Exception{Map<String,Object> r=new HashMap<>();r.put("clientRequestId",UUID.randomUUID().toString());r.put("fullName",name);r.put("birthDate","2000-01-01");r.put("priorityCode",0);if(photo!=null)r.put("photoBase64",photo);return post("/api/v1/issuance-requests",r);}
 }
 static String picture(int color)throws Exception{var image=new BufferedImage(96,120,BufferedImage.TYPE_INT_RGB);var g=image.createGraphics();g.setColor(new java.awt.Color(color));g.fillRect(0,0,96,120);g.dispose();var out=new ByteArrayOutputStream();ImageIO.write(image,"png",out);return Base64.getEncoder().encodeToString(out.toByteArray());}
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static class Lossy implements CardTransport {
  final IssuanceEndToEnd.SourceCard source=new IssuanceEndToEnd.SourceCard();int lose=-1,initializations,photoCommits;
  public List<String> readers(){return source.readers();}public void connect(String n){source.connect(n);}public void disconnect(){source.disconnect();}
  public ResponseAPDU transmit(CommandAPDU c)throws CardError{var r=source.transmit(c);if(c.getINS()==0x40)initializations++;if(c.getINS()==0x54)photoCommits++;if(c.getINS()==lose&&r.getSW()==0x9000){lose=-1;throw new CardError(CardError.Kind.CONNECTION,"Lost commit ACK");}return r;}
 }
 static void completeBrowser(BackendClient backend,Path output)throws Exception {
  Path browserFile=Path.of("integration-tests/target/web-browser-request.json");
  if(Files.exists(browserFile)) {
   var browser=new ObjectMapper().readTree(Files.readString(browserFile));UUID request=UUID.fromString(browser.path("id").asText());
   if(backend.previewIssuance(request).status().equals("ISSUING")) {
    var reader=new Lossy();var cc=new CardClient(reader);cc.connect("test");try(var j=new IssuanceJournal(output.resolve(UUID.randomUUID()+".sqlite"))){
     var ack=new vn.transport.desktop.application.IssuanceService(cc,backend,j).issueRequest(request,new char[0]);var observed=new MaintenanceService(cc,backend,j).read(ack.pinChangeRequired()?"111111".toCharArray():"123456".toCharArray());
     check(backend.operationRequests().stream().noneMatch(o->o.id().equals(ack.photoOperationId())),"Completed photo excluded from counter operation queue");
     check(ack.cardCode().equals(browser.path("cardCode").asText())&&observed.profile().name().equals("Nguyễn Web Trình Duyệt")&&observed.metadata().photoLength()>0&&j.pending()==null,"Actual browser-created request -> card and photo");
     Files.writeString(output.resolve("browser-completed.json"),"{\"id\":\""+request+"\",\"status\":\"PASS\"}");System.out.println("PASS: actual browser-created issuance received by counter, profile/photo readback and confirmation.");
    }
   }
  }
 }
 public static void main(String[] args)throws Exception {
  String base="http://127.0.0.1:8081";Web web=new Web(base);Path output=Path.of("integration-tests/target/web-work-e2e");Files.createDirectories(output);Path credential=Path.of("integration-tests/target/issuance-e2e/terminal.properties");var backend=IssuanceEndToEnd.login(base,credential);
  if(args.length>0&&args[0].equals("browser-only")){completeBrowser(backend,output);return;}
  var source=new Lossy();var card=new CardClient(source);card.connect("test");UUID cardId;
  try(var journal=new IssuanceJournal(output.resolve(UUID.randomUUID()+".sqlite"))){
   var issue=new vn.transport.desktop.application.IssuanceService(card,backend,journal);var maintain=new MaintenanceService(card,backend,journal);
   var draft=web.prepare("Chuẩn Bị Trên Website",picture(0x187d74));cardId=UUID.fromString(draft.path("id").asText());
   check(backend.issuanceRequests().stream().anyMatch(i->i.id().equals(cardId)),"Counter issuance queue");
   var issued=issue.issueRequest(cardId,"123456".toCharArray());check(journal.pending()==null&&source.initializations==1&&source.photoCommits==1,"Profile and initial photo complete");
   var read=maintain.read("111111".toCharArray());check(read.metadata().revision()==2&&read.photo().length>0,"Initial photo revision2");
   check(backend.operation(issued.photoOperationId()).status().equals("CONFIRMED"),"Initial photo acknowledged");
   try{backend.operationPhoto(issued.photoOperationId());throw new AssertionError("Photo payload retained");}catch(BackendClient.Failure expected){check(expected.status()==409,"Payload no longer available");}
   maintain.submit("PIN",null,null,0,"111111".toCharArray(),"123456".toCharArray(),null,null);
   check(!backend.requiresPinChange(issued.cardHandle()),"Initial PIN change activates the issued card");
   var photo=web.post("/api/v1/card-photo-requests",Map.of("id",UUID.randomUUID().toString(),"cardHandle",issued.cardHandle(),"expectedRevision",3,"photoBase64",picture(0xcc7744)));UUID photoId=UUID.fromString(photo.path("id").asText());
   maintain.submit("PROFILE",null,null,0,"123456".toCharArray(),new char[0],null,photoId);check(maintain.read("123456".toCharArray()).metadata().revision()==4,"Photo from web, no desktop file selection");
   var profile=web.post("/api/v1/card-operations",Map.of("id",UUID.randomUUID().toString(),"cardHandle",issued.cardHandle(),"kind","PROFILE","expectedRevision",4,"fullName","Hồ Sơ Từ Web Mới","birthDate","1998-02-03","priorityCode",2));
   maintain.submit("PROFILE",null,null,0,"123456".toCharArray(),new char[0],null,UUID.fromString(profile.path("id").asText()));
   maintain.submit("PIN",null,null,0,"123456".toCharArray(),"654321".toCharArray(),null,null);
   check(maintain.read("654321".toCharArray()).profile().name().equals("Hồ Sơ Từ Web Mới"),"Profile web and PIN local");
   issue.issueRequest(cardId,"654321".toCharArray());check(source.initializations==1&&source.photoCommits==2,"Completed issuance not repeated");
   Files.writeString(output.resolve("result.json"),"{\"cardId\":\""+cardId+"\",\"handle\":\""+issued.cardHandle()+"\",\"status\":\"PASS\"}");
  }
  // Profile initialize ACK loss: journal reopen, readback only, then continue initial photo.
  var lost=new Lossy();lost.lose=0x40;var c=new CardClient(lost);c.connect("test");var d=web.prepare("Mất ACK Phát Hành Web",picture(0x889922));UUID id=UUID.fromString(d.path("id").asText());Path file=output.resolve(UUID.randomUUID()+".sqlite");
  try(var j=new IssuanceJournal(file)){try{new vn.transport.desktop.application.IssuanceService(c,backend,j).issueRequest(id,"123456".toCharArray());throw new AssertionError("Expected ACK loss");}catch(CardError expected){check(j.pending()!=null,"Retain journal");}}
  c.connect("test");try(var j=new IssuanceJournal(file)){new vn.transport.desktop.application.IssuanceService(c,backend,j).recover("123456".toCharArray());check(lost.initializations==1&&lost.photoCommits==1&&j.pending()==null,"Recover initialize then photo exactly once");}
  // Photo commit ACK loss after profile has confirmed: no second initialize or photo commit.
  var lostPhoto=new Lossy();lostPhoto.lose=0x54;var cp=new CardClient(lostPhoto);cp.connect("test");var dp=web.prepare("Mất ACK Ảnh Đầu",picture(0x992288));UUID pid=UUID.fromString(dp.path("id").asText());
  try(var j=new IssuanceJournal(output.resolve(UUID.randomUUID()+".sqlite"))){var service=new vn.transport.desktop.application.IssuanceService(cp,backend,j);try{service.issueRequest(pid,"123456".toCharArray());throw new AssertionError("Expected photo ACK loss");}catch(CardError expected){check(j.pending().state().equals("WRITE_STARTED"),"Photo journal retained");}cp.connect("test");service.issueRequest(pid,"123456".toCharArray());check(lostPhoto.initializations==1&&lostPhoto.photoCommits==1&&j.pending()==null,"Recover photo without duplicate");}
  // Lost HTTP ACK after profile confirmation has also created the initial-photo request.
  var proxy=IssuanceEndToEnd.lossyProxy(URI.create(base));
  try {
   var proxied=IssuanceEndToEnd.login("http://127.0.0.1:"+proxy.getAddress().getPort(),credential);var physical=new Lossy();var cc=new CardClient(physical);cc.connect("test");var draft=web.prepare("Mất ACK HTTP Web",picture(0x1188aa));UUID request=UUID.fromString(draft.path("id").asText());
   try(var j=new IssuanceJournal(output.resolve(UUID.randomUUID()+".sqlite"))){var service=new vn.transport.desktop.application.IssuanceService(cc,proxied,j);
    try{service.issueRequest(request,"123456".toCharArray());throw new AssertionError("Expected HTTP ACK loss");}catch(BackendClient.Failure expected){check(expected.status()==503&&j.pending()!=null,"Profile committed but ACK lost");}
    service.recover("123456".toCharArray());check(physical.initializations==1&&physical.photoCommits==1&&j.pending()==null,"HTTP replay does not duplicate initial photo operation");
   }
  }finally{proxy.stop(0);}
  completeBrowser(backend,output);
  System.out.println("PASS: web prepared issuance/profile/photo -> counter -> source applet; local PIN, queues, temporary payload purge, journal reopen and lost initialize/photo ACK without duplicate writes.");
 }
}
