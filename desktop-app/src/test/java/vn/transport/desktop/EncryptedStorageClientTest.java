package vn.transport.desktop;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import javax.smartcardio.*;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.CardTransport;
import vn.transport.desktop.model.ConnectionState;

class EncryptedStorageClientTest {
 static final class Wire implements CardTransport {
  final Queue<ResponseAPDU> replies=new ArrayDeque<>();final List<Integer> commands=new ArrayList<>();boolean closed;
  Wire(String... hex){for(String value:hex)replies.add(new ResponseAPDU(HexFormat.of().parseHex(value)));}
  public List<String> readers(){return List.of("demo");}public void connect(String reader){closed=false;}public void disconnect(){closed=true;}
  public ResponseAPDU transmit(CommandAPDU command){commands.add(command.getINS());return replies.remove();}
 }
 @Test void legacyCardIsRejectedBeforePinOrWrite()throws Exception{
  Wire wire=new Wire("9000","020105FF9000","6D00");CardClient client=new CardClient(wire);
  CardError error=assertThrows(CardError.class,()->client.connect("demo"));assertTrue(error.getMessage().contains("mã hóa"));assertEquals(ConnectionState.DISCONNECTED,client.state());assertTrue(wire.closed);assertEquals(List.of(0xA4,0x10,0x21),wire.commands);
 }
 @Test void protectedDataFailureDoesNotBecomeWrongPinOrRetry()throws Exception{
  Wire wire=new Wire("9000","020105FF9000","01010101079000","9000","6984");CardClient client=new CardClient(wire);client.connect("demo");char[] pin="123456".toCharArray();client.verifyPin(pin);
  CardError error=assertThrows(CardError.class,client::readProfile);assertEquals(0x6984,error.sw());assertEquals("STORAGE_INVALID",error.kind().name());assertTrue(error.getMessage().contains("mã hóa"));assertArrayEquals(new char[6],pin);assertEquals(ConnectionState.APPLET_SELECTED,client.state());assertEquals(1,wire.commands.stream().filter(ins->ins==0x20).count());
 }
 @Test void compatibleBlankIssuedAndBlockedCardsAreRecognized()throws Exception{
  for(String status:List.of("020005FF9000","020105FF9000","020200FF9000")){
   boolean blank=status.startsWith("0200");Wire wire=new Wire("9000",status,blank?"01010000079000":"01010101079000");CardClient client=new CardClient(wire);client.connect("demo");assertEquals(!blank,client.encryptedStorage().orElseThrow().ready());assertEquals(7,client.encryptedStorage().orElseThrow().groups());if(status.startsWith("0202"))assertEquals(ConnectionState.PIN_BLOCKED,client.state());client.disconnect();assertTrue(client.encryptedStorage().isEmpty());
  }
 }
 @Test void missingPartialUnknownAndMalformedFeaturesFailClosedBeforeSensitiveCommands()throws Exception{
  for(String feature:List.of("6D00","6A81","9000","010101019000","0101010107009000","02010101079000","01020101079000","01010102079000","01010101039000","01010000079000","01010201079000")){
   Wire wire=new Wire("9000","020105FF9000",feature);CardClient client=new CardClient(wire);CardError error=assertThrows(CardError.class,()->client.connect("demo"),feature);assertEquals("STORAGE_UNSUPPORTED",error.kind().name());assertEquals(ConnectionState.DISCONNECTED,client.state());assertTrue(client.encryptedStorage().isEmpty());assertEquals(List.of(0xA4,0x10,0x21),wire.commands);assertTrue(wire.closed);
  }
 }
 @Test void storageAlgorithmAndMemoryErrorsHaveDistinctMessagesWithoutPinRetry()throws Exception{
  for(String sw:List.of("6A81","6A84")){
   Wire wire=new Wire("9000","020105FF9000","01010101079000","9000",sw);CardClient client=new CardClient(wire);client.connect("demo");client.verifyPin("123456".toCharArray());CardError error=assertThrows(CardError.class,client::readProfile);assertEquals(sw.equals("6A81")?"STORAGE_UNSUPPORTED":"STORAGE_MEMORY",error.kind().name());assertTrue(error.getMessage().contains(sw.equals("6A81")?"thuật toán":"bộ nhớ"));assertEquals(ConnectionState.APPLET_SELECTED,client.state());assertTrue(wire.replies.isEmpty());assertEquals(1,wire.commands.stream().filter(ins->ins==0x20).count());
  }
 }
 @Test void failedReconnectClearsPreviousStorageIdentity()throws Exception{
  Wire wire=new Wire("9000","020105FF9000","01010101079000","9000","020105FF9000","6D00");CardClient client=new CardClient(wire);client.connect("demo");assertTrue(client.encryptedStorage().isPresent());assertThrows(CardError.class,()->client.connect("demo"));assertTrue(client.encryptedStorage().isEmpty());assertEquals(ConnectionState.DISCONNECTED,client.state());
 }
}
