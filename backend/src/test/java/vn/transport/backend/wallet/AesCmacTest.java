package vn.transport.backend.wallet;
import org.junit.jupiter.api.Test;
import java.util.HexFormat;
import static org.junit.jupiter.api.Assertions.*;
class AesCmacTest {
 @Test void nistSp80038bAes128KnownAnswers(){
  var hex=HexFormat.of();byte[] key=hex.parseHex("2b7e151628aed2a6abf7158809cf4f3c");
  assertEquals("bb1d6929e95937287fa37d129b756746",hex.formatHex(AesCmac.compute(key,new byte[0])));
  String message="6bc1bee22e409f96e93d7e117393172aae2d8a571e03ac9c9eb76fac45af8e5130c81c46a35ce411e5fbc1191a0a52eff69f2445df4f9b17ad2b417be66c3710";
  assertEquals("070a16b46b4d4144f79bdd9dd04a287c",hex.formatHex(AesCmac.compute(key,hex.parseHex(message.substring(0,32)))));
  assertEquals("dfa66747de9ae63030ca32611497c827",hex.formatHex(AesCmac.compute(key,hex.parseHex(message.substring(0,80)))));
  assertEquals("51f0bebf7e3b9d92fc49741779363cfe",hex.formatHex(AesCmac.compute(key,hex.parseHex(message))));
 }
}
