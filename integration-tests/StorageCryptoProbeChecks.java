import java.util.Arrays;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javacard.framework.APDU;
import javacard.framework.Applet;
import javacard.framework.ISOException;
import vn.transport.probe.StorageCryptoProbeApplet;

/** Real JCA primitives behind API doubles. Explicitly not evidence of JCIDE support. */
public final class StorageCryptoProbeChecks {
    private static StorageCryptoProbeApplet card;
    private static int checks;
    private static void install(){StorageCryptoProbeApplet.install(new byte[0],(short)0,(byte)0);card=(StorageCryptoProbeApplet)Applet.installed;}
    private static byte[] send(int ins,int p1,byte[] body,int expected){
        byte[] wire=new byte[5+body.length];wire[0]=(byte)0x80;wire[1]=(byte)ins;wire[2]=(byte)p1;wire[4]=(byte)body.length;
        System.arraycopy(body,0,wire,5,body.length);APDU apdu=new APDU(wire,2);int sw=0x9000;
        try{card.process(apdu);}catch(ISOException e){sw=e.getReason()&65535;}
        if(sw!=expected)throw new AssertionError("Unexpected status "+Integer.toHexString(sw));checks++;return apdu.response;
    }
    private static void result(int id,int status,int reason){
        byte[] response=send(0x20,id,new byte[0],0x9000);
        if(response.length!=5||response[0]!=1||response[1]!=id||response[2]!=status||((response[3]&255)*256+(response[4]&255))!=reason)
            throw new AssertionError("Unexpected test result "+Arrays.toString(response));
    }
    public static void main(String[] args)throws Exception{
        install();byte[] info=send(0x10,0,new byte[0],0x9000);
        if(info.length!=11||info[1]!='P'||info[2]!='R'||info[3]!='B')throw new AssertionError("Probe identity");
        for(int i=5;i<info.length;i++)if(info[i]!=(byte)255)throw new AssertionError("Doubles must report unmeasured memory");
        for(int id=1;id<=5;id++)result(id,1,0);
        // OwnerPIN/JCSystem doubles do not roll back state. Do not falsely report a pass.
        result(6,4,0x6F02);
        byte[] salt=new byte[16];for(int i=0;i<16;i++)salt[i]=(byte)i;
        for(int rounds:new int[]{1,2,100,1000,10000}){
            byte[] response=send(0x21,0,new byte[]{(byte)(rounds>>8),(byte)rounds},0x9000);
            var spec=new PBEKeySpec("123456".toCharArray(),salt,rounds,256);
            byte[] expected=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();spec.clearPassword();
            if(response.length!=37||response[2]!=1||!Arrays.equals(expected,Arrays.copyOfRange(response,5,37)))throw new AssertionError("PBKDF2 independent reference, rounds="+rounds);
            Arrays.fill(expected,(byte)0);
        }
        javacard.security.MessageDigest.unavailableAlgorithm=4;
        install();result(1,2,3);result(2,1,0);result(4,2,3);
        javacard.security.MessageDigest.unavailableAlgorithm=0;
        javacardx.crypto.Cipher.unavailableAlgorithm=javacardx.crypto.Cipher.ALG_AES_BLOCK_128_CBC_NOPAD;
        install();result(2,2,3);result(1,1,0);
        javacardx.crypto.Cipher.unavailableAlgorithm=0;
        javacard.security.KeyBuilder.unavailableType=javacard.security.KeyBuilder.TYPE_AES_TRANSIENT_DESELECT;
        install();result(5,2,3);
        javacard.security.KeyBuilder.unavailableType=0;
        install();javacard.framework.JCSystem.unavailableLength=64;result(1,3,2);javacard.framework.JCSystem.unavailableLength=0;
        result(1,1,0);
        send(0x20,0,new byte[0],0x6A86);send(0x20,7,new byte[0],0x6A86);
        send(0x20,1,new byte[]{1},0x6700);send(0x21,0,new byte[0],0x6700);
        send(0x21,0,new byte[]{0,0},0x6A80);send(0x21,0,new byte[]{0x27,0x11},0x6A80);
        send(0x21,1,new byte[]{0,1},0x6A86);send(0x61,0,new byte[0],0x6D00);
        var field=card.getClass().getDeclaredField("scratch");field.setAccessible(true);
        for(byte value:(byte[])field.get(card))if(value!=0)throw new AssertionError("Diagnostic scratch not cleared");
        // Pin/heap/transient lifecycle deliberately remain native-runtime checks.
        System.out.println("PASS: "+checks+" M0 source checks: SHA-256, AES-CBC encrypt/decrypt, RFC CMAC/HMAC, PBKDF2 vs JCA, unsupported providers, memory error, invalid commands, clearing.");
        System.out.println("NOT VERIFIED: JCIDE providers, native KDF time, heap/commit capacity, transient lifecycle and OwnerPIN rollback.");
    }
}
