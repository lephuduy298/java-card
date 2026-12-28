import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.util.*;
import javax.crypto.Cipher;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.card.transport.PcscTransport;

/** Explicitly authorized live enrollment test. Does not initialize a profile or credit a wallet. */
public final class CreditEnrollmentPcscSmoke {
 public static void main(String[] args)throws Exception{
  if(args.length!=2||!args[1].equals("--blank-card-enrollment-test"))throw new IllegalArgumentException("Reader index and --blank-card-enrollment-test required; restart the test simulator afterwards.");
  CardClient card=new CardClient(new PcscTransport());
  try{
   var readers=card.readers();int reader=Integer.parseInt(args[0]);var status=card.connect(readers.get(reader));
   if(status.version()!=2||status.lifecycle()!=0||card.counterCreditFeature()!=0)throw new IllegalStateException("Requires a blank, unenrolled protocol2 test card.");
   var support=card.counterCreditSupport();if(!support.supported())throw new IllegalStateException("Unavailable component: "+support.component());
   var generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);var pair=generator.generateKeyPair();
   byte[] modulus=((RSAPublicKey)pair.getPublic()).getModulus().toByteArray();modulus=Arrays.copyOfRange(modulus,modulus.length-256,modulus.length);
   String handle=UUID.randomUUID().toString().replace("-","");UUID issuance=UUID.randomUUID();
   byte[] envelope=HexFormat.of().parseHex(card.enrollCounterCredit(HexFormat.of().formatHex(modulus),handle,issuance));
   var decrypt=Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");decrypt.init(Cipher.DECRYPT_MODE,pair.getPrivate());byte[] plain=decrypt.doFinal(envelope);
   try{
    if(plain.length!=53)throw new AssertionError("Envelope length");var b=ByteBuffer.wrap(plain);byte[] magic=new byte[4];b.get(magic);
    if(!Arrays.equals(magic,"TKEY".getBytes(StandardCharsets.US_ASCII))||b.get()!=1)throw new AssertionError("Envelope version");
    byte[] actualHandle=new byte[16];b.get(actualHandle);if(!handle.equals(HexFormat.of().formatHex(actualHandle))||!issuance.equals(new UUID(b.getLong(),b.getLong())))throw new AssertionError("Enrollment binding");
    if(card.getStatus().lifecycle()!=0)throw new AssertionError("Test must not initialize the card");
    System.out.println("PASS: live PC/SC enrollment; backend JCA OAEP decryption and identity binding; portableOaep="+support.portableOaep()+"; no INITIALIZE, PIN, wallet or database write.");
   }finally{Arrays.fill(plain,(byte)0);}
  }finally{card.disconnect();}
 }
}
