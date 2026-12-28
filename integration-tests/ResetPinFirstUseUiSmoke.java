import java.nio.ByteBuffer;
import java.util.*;
import vn.transport.backend.wallet.AesCmac;

/** Reset an issued source card through signed admin commands, then exercise the full first-use UI. */
public final class ResetPinFirstUseUiSmoke extends FirstUsePinUiSmoke {
 @Override public void init()throws Exception{
  fixture=new CustomerUiFixture("reset-pin-first-use",true,true);var card=fixture.card;card.requireCounterMaintenance();var context=card.maintenanceContext();UUID id=UUID.randomUUID();
  byte[] digest=new byte[32];System.arraycopy(AesCmac.compute(fixture.creditKey,new byte[]{'T','M','A','D',1,4,0,0}),0,digest,0,16);
  byte[] raw=HexFormat.of().parseHex(context.contextHex());byte[] body=ByteBuffer.allocate(106).put(new byte[]{'T','M','A','P',1,4}).put(HexFormat.of().parseHex("a".repeat(32))).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)context.revision()).putShort((short)0).put(digest).put(raw,7,16).put(new byte[16]).array();
  card.authorizeMaintenance(HexFormat.of().formatHex(ByteBuffer.allocate(122).put(body).put(AesCmac.compute(fixture.creditKey,body)).array()));card.counterResetPin();card.endSession();fixture.pinChangeRequired=true;
 }
 public static void main(String[] args){launch(args);}
}
