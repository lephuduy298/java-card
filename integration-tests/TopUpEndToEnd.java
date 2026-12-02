import java.nio.file.*;
import java.time.LocalDate;
import java.net.URI;
import java.util.*;
import javax.smartcardio.*;
import vn.transport.desktop.card.transport.CardTransport;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Real applet source + desktop + HTTP/MySQL; not a claim about JCIDE transaction rollback. */
public class TopUpEndToEnd {
 static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
 static class MoneyCard implements CardTransport {
  final IssuanceEndToEnd.SourceCard source=new IssuanceEndToEnd.SourceCard();int writes,verifications;boolean loseReply;
  public List<String> readers(){return source.readers();}public void connect(String n){source.connect(n);}public void disconnect(){source.disconnect();}
  public ResponseAPDU transmit(CommandAPDU command)throws CardError {
   if(command.getINS()==0x61)writes++;if(command.getINS()==0x20)verifications++;
   var response=source.transmit(command);
   if(command.getINS()==0x61&&response.getSW()==0x9000&&loseReply){loseReply=false;throw new CardError(CardError.Kind.CONNECTION,"Lost top-up response after commit");}
   return response;
  }
 }
 public static void main(String[] args)throws Exception {
  String base=args.length==0?"http://127.0.0.1:8081":args[0];Path output=Path.of("integration-tests/target/topup-e2e");Files.createDirectories(output);
  Path credential=Path.of("integration-tests/target/issuance-e2e/terminal.properties");BackendClient backend=IssuanceEndToEnd.login(base,credential);
  MoneyCard transport=new MoneyCard();CardClient card=new CardClient(transport);card.connect("source");String handle;UUID cardId;
  try(var j=new IssuanceJournal(output.resolve("issuance-"+UUID.randomUUID()+".sqlite"))){var issued=new vn.transport.desktop.application.IssuanceService(card,backend,j).issue("Ví Kiểm Thử",LocalDate.of(2000,1,1),0,"123456".toCharArray());handle=issued.cardHandle();cardId=issued.id();}
  Path normalFile=output.resolve("normal-"+UUID.randomUUID()+".sqlite");
  try(var j=new IssuanceJournal(normalFile)){
   var service=new TopUpService(card,backend,j);
   check(service.read("123456".toCharArray()).wallet().balance()==0,"Initial wallet zero");
   check(service.submit(handle,50000,"123456".toCharArray()).balanceAfter()==50000,"Normal credit");
   check(service.submit(handle,5_000_000,"123456".toCharArray()).balanceAfter()==5_050_000,"Second credit");
   var rejected=service.submit(handle,5_000_000,"123456".toCharArray());check(rejected.status().equals("REJECTED")&&rejected.balanceAfter()==5_050_000&&rejected.counter()==3,"Cap refusal preserves balance with receipt");
   transport.loseReply=true;
   try{service.submit(handle,1000,"123456".toCharArray());throw new AssertionError("Expected lost APDU response");}catch(CardError expected){check(j.pending()!=null&&j.topUp(j.pending().requestId()).receipt()==null,"Uncertain write retained");}
  }
  int writes=transport.writes;card.connect("source");
  try(var j=new IssuanceJournal(normalFile)){
   var ack=new TopUpService(card,backend,j).recover("123456".toCharArray());check(ack.balanceAfter()==5_051_000&&ack.counter()==4&&j.pending()==null,"APDU result recovered after restart");check(transport.writes==writes,"No duplicate TOP_UP after lost card reply");
  }
  var proxy=IssuanceEndToEnd.lossyProxy(URI.create(base));UUID request;
  try {
   BackendClient proxied=IssuanceEndToEnd.login("http://127.0.0.1:"+proxy.getAddress().getPort(),credential);Path outboxFile=output.resolve("http-"+UUID.randomUUID()+".sqlite");
   try(var j=new IssuanceJournal(outboxFile)){
    try{new TopUpService(card,proxied,j).submit(handle,2000,"123456".toCharArray());throw new AssertionError("Expected lost HTTP ACK");}catch(BackendClient.Failure expected){check(j.pending()!=null&&j.topUp(j.pending().requestId()).receipt()!=null,"Outbox persisted before HTTP");}
    request=j.pending().requestId();
   }
   int commandsBefore=transport.writes,verifiesBefore=transport.verifications;
   try(var j=new IssuanceJournal(outboxFile)){var ack=new TopUpService(card,proxied,j).recover(new char[0]);check(ack.balanceAfter()==5_053_000&&ack.counter()==5&&j.pending()==null,"Outbox replay ACK");}
   check(transport.writes==commandsBefore&&transport.verifications==verifiesBefore,"Outbox recovery requires no APDU or PIN");
  }finally{proxy.stop(0);}
  new com.fasterxml.jackson.databind.ObjectMapper().writeValue(output.resolve("result.json").toFile(),Map.of("handle",handle,"cardId",cardId.toString(),"lastTransaction",request.toString(),"writes",transport.writes,"balance",5_053_000,"status","PASS"));
  System.out.println("PASS: wallet APDU -> desktop -> HTTP/MySQL, cap rejection, durable APDU/HTTP loss recovery without duplicate credit.");
 }
}
