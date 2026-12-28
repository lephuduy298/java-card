import java.util.*;
import java.nio.*;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import javax.crypto.Cipher;
import vn.transport.backend.wallet.AesCmac;

/** Functional interoperability for restoring a frozen snapshot onto a virgin chip. */
public final class LostCardRestoreChecks {
 static byte[] send(int ins,byte[] body,int sw){return CounterCreditChecks.request(ins,body,sw);}
 static void blankIssued()throws Exception{
  AppletChecks.blank();var generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);var issuer=generator.generateKeyPair();byte[] modulus=((RSAPublicKey)issuer.getPublic()).getModulus().toByteArray();modulus=Arrays.copyOfRange(modulus,modulus.length-256,modulus.length);
  for(int part=0;part<2;part++){byte[] chunk=new byte[129];chunk[0]=(byte)part;System.arraycopy(modulus,part*128,chunk,1,128);send(0x83,chunk,0x9000);}
  byte[] binding=ByteBuffer.allocate(32).put(CounterCreditChecks.handle).putLong(1).putLong(2).array();send(0x84,binding,0x9000);
  byte[] envelope=ByteBuffer.allocate(256).put(send(0x85,new byte[]{0},0x9000)).put(send(0x85,new byte[]{1},0x9000)).array();
  Cipher rsa=Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");rsa.init(Cipher.DECRYPT_MODE,issuer.getPrivate());byte[] clear=rsa.doFinal(envelope);CounterCreditChecks.key=Arrays.copyOfRange(clear,37,53);
  AppletChecks.send(AppletChecks.initialize("Restore passenger").replace("313233343536","313131313131"),0x9000);
 }
 public static void main(String[] args)throws Exception{
  blankIssued();if(!Arrays.equals(new byte[]{1,1},send(0x23,new byte[0],0x9000)))throw new AssertionError("Feature probe");
  byte[] data=ByteBuffer.allocate(23).putInt(125000).put((byte)2).put((byte)1).putShort((short)2026).put((byte)12).put((byte)20).putShort((short)2027).put((byte)1).put((byte)18).put((byte)3).putShort((short)2027).put((byte)1).put((byte)19).putShort((short)2027).put((byte)2).put((byte)17).array();
  send(0x90,data,0x6985);
  byte[] auth=CounterMaintenanceChecks.authorization(8,data);send(0x88,auth,0x9000);byte[] wrong=data.clone();wrong[3]^=1;send(0x90,wrong,0x6982);
  auth=CounterMaintenanceChecks.authorization(8,data);send(0x88,auth,0x9000);byte[] proof=send(0x90,data,0x9000);
  byte[] message=Arrays.copyOf(proof,111);message[3]='R';if(!MessageDigest.isEqual(AesCmac.compute(CounterCreditChecks.key,message),Arrays.copyOfRange(proof,111,127)))throw new AssertionError("Restore proof authentication");
  if(proof[5]!=8||ByteBuffer.wrap(proof).getShort(106)!=2||proof[110]!=1)throw new AssertionError("Restore revision and mandatory PIN change");
  AppletChecks.card.deselect();AppletChecks.card.select();if(!Arrays.equals(proof,send(0x8D,new byte[0],0x9000)))throw new AssertionError("Proof survives reconnect");
  send(0x88,auth,0x6985);send(0x88,CounterMaintenanceChecks.authorization(8,data),0x9000);send(0x90,data,0x6985);
  send(0x20,"111111".getBytes(java.nio.charset.StandardCharsets.US_ASCII),0x9000);send(0x60,new byte[0],0x6985);
  send(0x20,"111111".getBytes(java.nio.charset.StandardCharsets.US_ASCII),0x9000);send(0x51,ByteBuffer.allocate(24).putLong(7).putLong(8).putShort((short)2).put("654321".getBytes(java.nio.charset.StandardCharsets.US_ASCII)).array(),0x9000);
  send(0x20,"654321".getBytes(java.nio.charset.StandardCharsets.US_ASCII),0x9000);byte[] state=send(0x7D,new byte[0],0x9000);
  if(ByteBuffer.wrap(state).getShort(0)!=1||ByteBuffer.wrap(state).getInt(2)!=125000||state[6]!=2||!Arrays.equals(Arrays.copyOfRange(data,5,23),Arrays.copyOfRange(state,7,25)))throw new AssertionError("Restored balance and both pass periods");
  blankIssued();byte[] empty=ByteBuffer.allocate(5).putInt(0).put((byte)0).array();send(0x88,CounterMaintenanceChecks.authorization(8,empty),0x9000);send(0x90,empty,0x9000);
  System.out.println("PASS: exact balance and multiple bookings restored once, authenticated durable proof, reconnect recovery, replay rejection, empty snapshot and mandatory PIN change.");
 }
}
