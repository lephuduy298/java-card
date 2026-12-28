import java.nio.ByteBuffer;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.util.*;
import javacard.framework.*;

/** Portable OAEP must work without a dedicated 256-byte transient array and wipe borrowed APDU RAM. */
public final class OaepApduWorkspaceChecks {
    private static void upload(byte[] modulus){
        for(int part=0;part<2;part++){byte[] chunk=new byte[129];chunk[0]=(byte)part;System.arraycopy(modulus,part*128,chunk,1,128);CounterCreditChecks.request(0x83,chunk,0x9000);}
    }
    private static APDU enroll(byte[] binding,int expected)throws Exception{return enroll(binding,expected,false);}
    private static APDU enroll(byte[] binding,int expected,boolean shortBuffer)throws Exception{
        byte[] wire=ByteBuffer.allocate(37).put(new byte[]{(byte)0x80,(byte)0x84,0,0,32}).put(binding).array();
        var apdu=new APDU(wire,2);int status=0x9000;
        if(shortBuffer){var field=APDU.class.getDeclaredField("buffer");field.setAccessible(true);field.set(apdu,Arrays.copyOf(apdu.getBuffer(),255));}
        try{AppletChecks.card.process(apdu);}catch(ISOException error){status=error.getReason()&65535;}
        if(status!=expected)throw new AssertionError("Enrollment expected "+Integer.toHexString(expected)+", got "+Integer.toHexString(status));
        if(!shortBuffer)for(int i=0;i<256;i++)if(apdu.getBuffer()[i]!=0)throw new AssertionError("Borrowed APDU workspace retained data");
        return apdu;
    }
    public static void main(String[] args)throws Exception{
        for(int scenario=0;scenario<3;scenario++){
            boolean fail=scenario==1,shortBuffer=scenario==2;
            try{
                InitializationChecks.clearFault();
                javacardx.crypto.Cipher.unavailableAlgorithm=javacardx.crypto.Cipher.ALG_RSA_PKCS1_OAEP;
                JCSystem.unavailableLength=256;
                AppletChecks.blank();
                var generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);var issuer=generator.generateKeyPair();
                byte[] modulus=((RSAPublicKey)issuer.getPublic()).getModulus().toByteArray();modulus=Arrays.copyOfRange(modulus,modulus.length-256,modulus.length);
                upload(modulus);
                byte[] binding=ByteBuffer.allocate(32).put(CounterCreditChecks.handle).putLong(1).putLong(2).array();
                javacardx.crypto.Cipher.failNextRsa=fail;enroll(binding,shortBuffer?0x6A84:fail?0x6F00:0x9000,shortBuffer);
                if(fail||shortBuffer){
                    if(!Arrays.equals(AppletChecks.send("8017000000",0x9000),new byte[]{1,0}))throw new AssertionError("Failed RSA enrolled the card");
                    if(AppletChecks.send("8010000000",0x9000)[1]!=0)throw new AssertionError("Failed RSA initialized the card");
                    upload(modulus);enroll(binding,0x9000);
                }
                {
                    byte[] envelope=ByteBuffer.allocate(256).put(CounterCreditChecks.request(0x85,new byte[]{0},0x9000)).put(CounterCreditChecks.request(0x85,new byte[]{1},0x9000)).array();
                    var rsa=javax.crypto.Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");rsa.init(javax.crypto.Cipher.DECRYPT_MODE,issuer.getPrivate());byte[] plain=rsa.doFinal(envelope);
                    if(plain.length!=53||!Arrays.equals(Arrays.copyOfRange(plain,0,5),new byte[]{'T','K','E','Y',1})||!Arrays.equals(binding,Arrays.copyOfRange(plain,5,37)))throw new AssertionError("OAEP/JCA envelope mismatch");
                    Arrays.fill(plain,(byte)0);
                }
            }finally{InitializationChecks.clearFault();javacardx.crypto.Cipher.failNextRsa=false;}
        }
        System.out.println("PASS: portable OAEP needs no 256-byte allocation, matches JCA, wipes APDU RAM on success/RSA failure, rejects short APDU buffers, and retries safely after failure.");
    }
}
