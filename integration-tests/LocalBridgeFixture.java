import java.util.*;
import java.nio.file.*;
import java.util.concurrent.ConcurrentHashMap;
import javax.smartcardio.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.transport.desktop.bridge.LocalCardBridge;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.CardTransport;
/** Test only: three independent source-applet cards, not JCIDE. No reset endpoint. */
public class LocalBridgeFixture {
 static class Cards implements CardTransport {
  final Map<String,IssuanceEndToEnd.SourceCard> cards=new LinkedHashMap<>();final Map<String,Integer> photos=new HashMap<>(),topUps=new HashMap<>();String selected;
  Cards(){for(String n:List.of("Source reader A","Source reader B","Source reader C")){cards.put(n,new IssuanceEndToEnd.SourceCard());photos.put(n,0);topUps.put(n,0);}}
  public List<String> readers(){return new ArrayList<>(cards.keySet());}
  public void connect(String n){selected=n;cards.get(n).connect(n);}
  public void disconnect(){if(selected!=null)cards.get(selected).disconnect();selected=null;}
  public ResponseAPDU transmit(CommandAPDU c)throws CardError{var r=cards.get(selected).transmit(c);if(c.getINS()==0x54&&r.getSW()==0x9000)photos.put(selected,photos.get(selected)+1);if(c.getINS()==0x61)topUps.put(selected,topUps.get(selected)+1);try{Map<String,Object> counts=new LinkedHashMap<>();for(var e:cards.entrySet())counts.put(e.getKey(),Map.of("initializations",e.getValue().initializations,"verifications",e.getValue().verifications,"photoCommits",photos.get(e.getKey()),"topUps",topUps.get(e.getKey())));new ObjectMapper().writeValue(Path.of("integration-tests/target/bridge-counters.json").toFile(),counts);}catch(Exception ex){throw new RuntimeException(ex);}return r;}
 }
 public static void main(String[] args)throws Exception {
  var bridge=new LocalCardBridge(8765,"http://127.0.0.1:8081",Path.of("integration-tests/target/issuance-e2e/terminal.properties"),Path.of("integration-tests/target/bridge-"+UUID.randomUUID()+".sqlite"),new CardClient(new Cards()),Set.of("http://127.0.0.1:4201"));
  Runtime.getRuntime().addShutdownHook(new Thread(bridge::close));System.out.println("Test-only local bridge READY on loopback port "+bridge.port());
 }
}
