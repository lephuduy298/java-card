import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.*;
import java.time.LocalDate;
import java.net.URI;
import java.util.*;
import javax.smartcardio.*;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Source applet and real HTTP/MySQL integration, without claiming physical EEPROM/reset behavior. */
public class TravelEndToEnd {
 static final Path OUTPUT=Path.of("integration-tests/target/travel-e2e");
 static final LocalDate DAY=LocalDate.of(2026,12,2);
 static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
 static class TravelCard extends TopUpEndToEnd.MoneyCard {
  int trips,renewals;boolean loseTravel;
  @Override public ResponseAPDU transmit(CommandAPDU command)throws CardError {
   if(command.getINS()==0x64)trips++;if(command.getINS()==0x65)renewals++;
   var response=super.transmit(command);
   if((command.getINS()==0x64||command.getINS()==0x65)&&response.getSW()==0x9000&&loseTravel){loseTravel=false;throw new CardError(CardError.Kind.CONNECTION,"Lost travel response after commit");}return response;
  }
 }
 static Path station(String id,String role)throws Exception {
  Files.createDirectories(OUTPUT);String key="f".repeat(64);String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
  try(var db=DriverManager.getConnection("jdbc:mysql://127.0.0.1:3307/transport_admin_test?connectionTimeZone=UTC","transport_app",System.getenv("DB_PASSWORD"))){
   try(var s=db.createStatement();var r=s.executeQuery("SELECT DATABASE()")){r.next();check(r.getString(1).equals("transport_admin_test"),"Isolated test DB only");}
   try(var s=db.prepareStatement("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Travel fixture',?,?) ON DUPLICATE KEY UPDATE role=VALUES(role),key_hash=VALUES(key_hash),enabled=1")){s.setString(1,id);s.setString(2,role);s.setString(3,hash);s.executeUpdate();}
  }
  Path path=OUTPUT.resolve(id+".properties");Files.writeString(path,"terminal.id="+id+"\nterminal.key="+key);return path;
 }
 public static void main(String[] args)throws Exception {
  String base=args.length==0?"http://127.0.0.1:8081":args[0];Files.createDirectories(OUTPUT);
  Path quayCredential=Path.of("integration-tests/target/issuance-e2e/terminal.properties"),busCredential=station("E2E-BUS-01","TRAM_XE_BUYT"),metroCredential=station("E2E-METRO-01","TRAM_TAU_DIEN");
  BackendClient quay=IssuanceEndToEnd.login(base,quayCredential),bus=IssuanceEndToEnd.login(base,busCredential),metro=IssuanceEndToEnd.login(base,metroCredential);
  check(bus.terminalContext().path("role").asText().equals("TRAM_XE_BUYT"),"Station role verified");
  TravelCard source=new TravelCard();CardClient card=new CardClient(source);card.connect("source");Path journalFile=OUTPUT.resolve("flow-"+UUID.randomUUID()+".sqlite");UUID cardId;String handle;
  try(var j=new IssuanceJournal(journalFile)){
   var issued=new vn.transport.desktop.application.IssuanceService(card,quay,j).issue("Hành Trình Vé",DAY.minusYears(26),0,"123456".toCharArray());cardId=issued.id();handle=issued.cardHandle();
   new TopUpService(card,quay,j).submit(handle,100000,"123456".toCharArray());
   var busService=new TravelService(card,bus,j);var renewService=new TravelService(card,quay,j);var metroService=new TravelService(card,metro,j);
   var declined=busService.submit(handle,"TRIP",1,1,DAY,false,false,"123456".toCharArray());check(declined.status().equals("REJECTED")&&declined.reason().equals("NO_PASS")&&declined.balanceAfter()==100000,"No silent wallet fallback");check(source.trips==1,"Exactly one attempted trip before consent");
   var paid=busService.submit(handle,"TRIP",1,1,DAY,true,false,"123456".toCharArray());check(paid.charge()==8000&&paid.balanceAfter()==92000,"Explicit wallet payment");
   var renewed=renewService.submit(handle,"RENEW",1,0,DAY,false,true,"123456".toCharArray());check(renewed.fee()==200000&&renewed.charge()==0&&renewed.balanceAfter()==92000&&renewed.passEnd().equals(LocalDate.of(2026,12,31)),"Renew cash-simulated, inclusive30days, no wallet debit");
   check(busService.submit(handle,"TRIP",1,2,LocalDate.of(2026,12,31),false,false,"123456".toCharArray()).charge()==0,"Last valid day covered");
   check(metroService.submit(handle,"TRIP",2,1,DAY,false,false,"123456".toCharArray()).reason().equals("WRONG_ROUTE"),"Wrong route refused");
   check(metroService.submit(handle,"TRIP",2,1,DAY,true,false,"123456".toCharArray()).balanceAfter()==77000,"Metro explicit wallet fallback");
   var extension=renewService.submit(handle,"RENEW",1,0,DAY,false,true,"123456".toCharArray());check(extension.passStart().equals(DAY)&&extension.passEnd().equals(LocalDate.of(2027,1,30))&&extension.balanceAfter()==77000,"Live pass extends30days without losing current validity");
   check(busService.submit(handle,"TRIP",1,1,LocalDate.of(2027,2,1),false,false,"123456".toCharArray()).reason().equals("EXPIRED"),"Expired pass refused");
   check(busService.submit(handle,"TRIP",1,1,LocalDate.of(2027,2,1),true,false,"123456".toCharArray()).balanceAfter()==69000,"Expired pass can use wallet only with consent");
   source.loseTravel=true;try{busService.submit(handle,"TRIP",1,1,LocalDate.of(2027,2,1),true,false,"123456".toCharArray());throw new AssertionError("Expected lost card response");}catch(CardError expected){check(j.pending()!=null,"Unknown travel retained");}
  }
  int beforeRecovery=source.trips;card.connect("source");
  try(var j=new IssuanceJournal(journalFile)){check(new TravelService(card,bus,j).recover("123456".toCharArray()).balanceAfter()==61000,"Recover exact travel receipt after restart");check(source.trips==beforeRecovery&&j.pending()==null,"No APDU replay after travel uncertainty");}
  var proxy=IssuanceEndToEnd.lossyProxy(URI.create(base));UUID lastTravel;
  try{
   var proxied=IssuanceEndToEnd.login("http://127.0.0.1:"+proxy.getAddress().getPort(),busCredential);Path file=OUTPUT.resolve("http-"+UUID.randomUUID()+".sqlite");
   try(var j=new IssuanceJournal(file)){try{new TravelService(card,proxied,j).submit(handle,"TRIP",1,1,LocalDate.of(2027,2,1),true,false,"123456".toCharArray());throw new AssertionError("Expected lost HTTP ACK");}catch(BackendClient.Failure expected){check(j.travel(j.pending().requestId()).receipt()!=null,"Outbox written before confirm");}lastTravel=j.pending().requestId();}
   int writes=source.trips,verifies=source.verifications;try(var j=new IssuanceJournal(file)){check(new TravelService(card,proxied,j).recover(new char[0]).balanceAfter()==53000&&j.pending()==null,"HTTP-only travel outbox recovery");}check(source.trips==writes&&source.verifications==verifies,"Outbox requires no PIN/APDU");
  }finally{proxy.stop(0);}
  try(var j=new IssuanceJournal(journalFile)){var topup=new TopUpService(card,quay,j).submit(handle,10000,"123456".toCharArray());check(topup.counter()==13&&topup.balanceAfter()==63000,"Top-up after travel keeps global counter/snapshot");}
  new com.fasterxml.jackson.databind.ObjectMapper().writeValue(OUTPUT.resolve("result.json").toFile(),Map.of("cardId",cardId.toString(),"handle",handle,"lastTravel",lastTravel.toString(),"counter",13,"balance",63000,"tripFare",47000,"passFees",400000,"topUps",110000,"status","PASS"));
  System.out.println("PASS: travel source→desktop→HTTP/MySQL, pass-first/manual wallet consent, inclusive/extended pass, fee separate, shared counter, lost APDU/HTTP recovery.");
 }
}
