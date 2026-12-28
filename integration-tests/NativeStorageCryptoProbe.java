import java.nio.file.Path;
import java.util.*;
import apdu4j.core.*;
import pro.javacard.capfile.*;
import pro.javacard.gp.*;
import pro.javacard.gp.keys.PlaintextKeys;

/** Loads only the independent diagnostic CAP into an owned native test VM on port 19025. */
public final class NativeStorageCryptoProbe {
    public static void main(String[] arguments)throws Exception{
        if(arguments.length!=2||!arguments[0].equals("--owned-test-vm"))throw new IllegalArgumentException("Explicit owned test VM required");
        int rounds=Integer.parseInt(arguments[1]);if(rounds<1||rounds>10000)throw new IllegalArgumentException("Benchmark rounds must be 1..10000");
        Path path=Path.of("card-crypto-probe/bin/vn/transport/probe/javacard/probe.cap");var cap=CAPFile.fromFile(path);
        var pkg=new AID("F05452414E7E01");var applet=new AID("F05452414E7E0101");
        if(!cap.getPackageAID().equals(pkg)||!cap.getAppletAIDs().equals(List.of(applet)))throw new IllegalStateException("Only diagnostic CAP may be installed");
        try(var nativeCard=new NativeJcvmT0()){
            var channel=new APDUBIBO(new BIBO(){
                public byte[] transceive(byte[] command){try{return nativeCard.transmit(new javax.smartcardio.CommandAPDU(command)).getBytes();}catch(Exception error){throw new BIBOException("Owned native VM transport failed",error);}}
                public void close(){}
            });
            var gp=GPSession.connect(channel,new AID("A000000003000000"));
            gp.openSecureChannel(PlaintextKeys.defaultKey(),null,null,EnumSet.of(GPSession.APDUMode.MAC));
            var registry=gp.getRegistry();
            if(registry.allAIDs().contains(new AID("F05452414E0101")))throw new IllegalStateException("Transport applet found: refusing test changes");
            if(!registry.allAppletAIDs().contains(applet)){
                gp.loadCapFile(cap,null,null);gp.installAndMakeSelectable(pkg,applet,applet,Set.of(),null);
            }
            System.out.println("Owned native JCIDE VM port 19025; diagnostic CAP only; GlobalPlatformPro authenticated load.");
            StorageCryptoPcscProbe.run(nativeCard::transmit,rounds);
        }
    }
}
