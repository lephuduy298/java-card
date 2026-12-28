package vn.transport.desktop;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import vn.transport.desktop.card.codec.ApduCodec;
import vn.transport.desktop.card.client.CardError;
import vn.transport.desktop.card.client.CardClient;
import java.nio.ByteBuffer;
import java.util.UUID;

class WalletClientTest {
 @Test void walletCapabilityIsAcceptedWithoutBreakingOlderCards() throws Exception {
  assertEquals(7,ApduCodec.status(new byte[]{2,1,5,7}).capabilities());
  assertEquals(3,ApduCodec.status(new byte[]{2,1,5,3}).capabilities());
  assertEquals(31,ApduCodec.status(new byte[]{2,1,5,31}).capabilities());
  assertEquals(63,ApduCodec.status(new byte[]{2,1,5,63}).capabilities());
  assertThrows(CardError.class,()->ApduCodec.status(new byte[]{2,1,5,64}));
 }
 @Test void wireAmountAndReceiptAreValidated() throws Exception {
  UUID id=UUID.fromString("00112233-4455-6677-8899-aabbccddeeff");
  var b=ByteBuffer.allocate(33).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)1).putInt(50000).putInt(10000).putInt(60000).put((byte)1).putShort((short)0x9000);
  var script=new CardClientTest.Script("0000000027109000",java.util.HexFormat.of().formatHex(b.array()));
  var client=new CardClient(script);assertEquals(10000,client.wallet().balance());
  var receipt=client.topUp(id,0,50000);assertEquals(60000,receipt.balanceAfter());assertEquals("SUCCESS",receipt.result());
  assertEquals(22,script.commands.getLast().getData().length);
  assertEquals(50000,ByteBuffer.wrap(script.commands.getLast().getData()).getInt(18));
  assertThrows(IllegalArgumentException.class,()->client.topUp(id,0,0));
 }
 @Test void malformedOrInconsistentReceiptIsNeverAccepted() throws Exception {
  UUID id=UUID.randomUUID();var b=ByteBuffer.allocate(33).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)1).putInt(10000).putInt(0).putInt(10001).put((byte)1).putShort((short)0x9000);
  var client=new CardClient(new CardClientTest.Script(java.util.HexFormat.of().formatHex(b.array())));
  assertThrows(CardError.class,()->client.topUp(id,0,10000));
 }
}


