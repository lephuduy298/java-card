import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import vn.transport.backend.wallet.AesCmac;

/** Bridge, desktop codec and real applet source agree on phone writes and account proofs. */
public final class PhoneAccountEndToEnd extends CounterAdminEndToEnd {
 @Override byte[] content(Map<String,Object> operation){byte[] original=super.content(operation);String phone=(String)operation.get("phoneNumber");return phone==null?original:ByteBuffer.allocate(original.length+11).put(original).put((byte)10).put(phone.getBytes(StandardCharsets.US_ASCII)).array();}
 UUID phoneUpdate(int revision,String phone)throws Exception{UUID id=prepare("PROFILE",revision);operations.get(id).put("phoneNumber",phone);return id;}
 @Override void run()throws Exception{
  start();try{
   String phone="0912345678";UUID first=phoneUpdate(1,phone);var reply=send(first,"SUBMIT");check(reply.statusCode()==200,reply.body());check(cardWrites==1&&pinVerifications==0,"Phone admin update must use scoped authority, no PIN");
   card.connect("isolated-source");card.verifyPin("123456".toCharArray());check(phone.equals(card.readProfile().phoneNumber()),"Readback must contain phone written by signed bridge request");
   byte[] challenge=ByteBuffer.allocate(80).put(new byte[]{'T','A','C','Q',1,3}).put(HexFormat.of().parseHex(HANDLE)).putLong(21).putLong(22).put(new byte[16]).put(new byte[16]).put(phone.getBytes(StandardCharsets.US_ASCII)).array();
   byte[] proof=HexFormat.of().parseHex(card.accountProof(HexFormat.of().formatHex(challenge)));challenge[3]='R';check(Arrays.equals(challenge,Arrays.copyOf(proof,80)),"Purpose-bound proof body");check(Arrays.equals(AesCmac.compute(key,challenge),Arrays.copyOfRange(proof,80,96)),"Issuer can verify card account proof");card.disconnect();
   UUID next=phoneUpdate(2,"0987654321");loseAck=true;reply=send(next,"SUBMIT");check(reply.statusCode()==409,"Lost acknowledgement must remain recoverable");int writes=cardWrites;readers=false;reply=send(next,"RECOVER");check(reply.statusCode()==200,reply.body());check(cardWrites==writes,"Recovery must not write phone twice");
   readers=true;card.connect("isolated-source");card.verifyPin("123456".toCharArray());check("0987654321".equals(card.readProfile().phoneNumber()),"Updated phone persists after recovered acknowledgement");
   System.out.println("PASS: web bridge -> signed phone update -> actual applet -> TLV readback -> issuer-verifiable account proof; lost ACK recovery performs no duplicate phone write.");
  }finally{if(bridge!=null)bridge.close();if(server!=null)server.stop(0);card.disconnect();}
 }
 public static void main(String[] args)throws Exception{new PhoneAccountEndToEnd().run();}
}
