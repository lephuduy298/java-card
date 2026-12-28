import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.smartcardio.*;

/** Selects only the independent diagnostic AID. Never selects the transport applet. */
public final class StorageCryptoPcscProbe {
    private static final byte[] AID=HexFormat.of().parseHex("F05452414E7E0101");
    private static final String[] NAMES={"", "SHA-256", "AES-CBC encrypt/decrypt", "AES-CMAC", "HMAC/PBKDF2-SHA-256", "secure RNG / transient AES key clearing", "OwnerPIN.update rollback"};
    @FunctionalInterface public interface DiagnosticTransport {ResponseAPDU transmit(CommandAPDU request)throws Exception;}
    private static byte[] exchange(DiagnosticTransport card,CommandAPDU request)throws Exception{
        ResponseAPDU response=card.transmit(request);
        if(response.getSW()!=0x9000)throw new IllegalStateException("Diagnostic APDU SW="+Integer.toHexString(response.getSW())+". This tool requires the separate StorageCryptoProbe CAP.");
        return response.getData();
    }
    private static void select(DiagnosticTransport card)throws Exception{
        exchange(card,new CommandAPDU(0,0xA4,4,0,AID));
        byte[] info=exchange(card,new CommandAPDU(0x80,0x10,0,0,256));
        if(info.length!=11||info[0]!=1||!Arrays.equals(Arrays.copyOfRange(info,1,4),"PRB".getBytes(StandardCharsets.US_ASCII)))
            throw new IllegalStateException("Diagnostic applet identity mismatch.");
        System.out.println("Separate probe applet v1; free EEPROM="+number(info,5)+", transient="+number(info,7)+", unused commit="+number(info,9)+" bytes (runtime values; may be capped). ");
    }
    private static int number(byte[] b,int at){return ((b[at]&255)<<8)|(b[at+1]&255);}
    public static void main(String[] args)throws Exception{
        if(args.length!=3||!args[1].equals("--test-card"))throw new IllegalArgumentException("Usage: StorageCryptoPcscProbe READER_INDEX --test-card BENCHMARK_ROUNDS (1..10000). Use a separate empty JCIDE session.");
        int reader=Integer.parseInt(args[0]),rounds=Integer.parseInt(args[2]);
        if(rounds<1||rounds>10000)throw new IllegalArgumentException("Benchmark rounds must be 1..10000; this is a measurement, not a production parameter.");
        var readers=TerminalFactory.getDefault().terminals().list();
        for(int i=0;i<readers.size();i++)System.out.println(i+": "+readers.get(i).getName());
        if(reader<0||reader>=readers.size())throw new IllegalArgumentException("No matching reader.");
        Card card=readers.get(reader).connect("*");
        try{run(card.getBasicChannel()::transmit,rounds);}finally{card.disconnect(false);}
    }
    public static void run(DiagnosticTransport card,int rounds)throws Exception{
        boolean failed=false;
            select(card);
            for(int test=1;test<=6;test++){
                long started=System.nanoTime();byte[] result=exchange(card,new CommandAPDU(0x80,0x20,test,0,256));
                if(result.length!=5||result[0]!=1||result[1]!=test)throw new IllegalStateException("Malformed diagnostic result");
                boolean pass=result[2]==1&&number(result,3)==0;failed|=!pass;
                System.out.printf("%s: %s; category=%d reason=%04X; %.1f ms%n",pass?"PASS":"FAIL",NAMES[test],result[2],number(result,3),(System.nanoTime()-started)/1_000_000.0);
            }
            byte[] salt=new byte[16];for(int i=0;i<salt.length;i++)salt[i]=(byte)i;
            long started=System.nanoTime();byte[] result=exchange(card,new CommandAPDU(0x80,0x21,0,0,new byte[]{(byte)(rounds>>8),(byte)rounds},256));
            double elapsed=(System.nanoTime()-started)/1_000_000.0;
            if(result.length==37&&result[0]==1&&result[1]==0&&result[2]==1&&number(result,3)==0){
                var spec=new PBEKeySpec("123456".toCharArray(),salt,rounds,256);
                byte[] expected=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();spec.clearPassword();
                boolean pass=Arrays.equals(expected,Arrays.copyOfRange(result,5,37));Arrays.fill(expected,(byte)0);Arrays.fill(result,(byte)0);
                failed|=!pass;System.out.printf("%s: native PBKDF2 benchmark vs JCA, rounds=%d, %.1f ms; fixed public PIN/salt only.%n",pass?"PASS":"FAIL",rounds,elapsed);
            }else{failed=true;System.out.println("FAIL: native PBKDF2 benchmark unavailable.");}
            byte[] armed=exchange(card,new CommandAPDU(0x80,0x22,0,0,256));
            if(!Arrays.equals(armed,new byte[]{0x5A,1}))throw new IllegalStateException("Transient marker/key were not armed.");
            select(card);byte[] cleared=exchange(card,new CommandAPDU(0x80,0x23,0,0,256));
            boolean transientPass=Arrays.equals(cleared,new byte[]{0,0});failed|=!transientPass;
            System.out.println((transientPass?"PASS":"FAIL")+": automatic CLEAR_ON_DESELECT after reselect for RAM and AES key (no explicit clear call). ");
            System.out.println("Diagnostic checks send no transport INITIALIZE, VERIFY_PIN, TOP_UP or database operation. No key values were printed.");
            System.out.println("Native reset/power-loss and the final application memory budget still require acceptance; provider checks alone do not finish M0.");
        if(failed)throw new IllegalStateException("M0 runtime checks failed; keep data encryption integration pending.");
    }
}
