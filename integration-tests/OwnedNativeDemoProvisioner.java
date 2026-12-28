import java.nio.file.*;
import java.util.*;
import javax.smartcardio.CommandAPDU;
import apdu4j.core.*;
import pro.javacard.capfile.*;
import pro.javacard.gp.*;
import pro.javacard.gp.keys.PlaintextKeys;

/** Load only the production CAP into a newly started, blank, owned native VM19225. No database access. */
public final class OwnedNativeDemoProvisioner {
 public static void main(String[] args)throws Exception{
  boolean verifyOnly=args.length==2&&args[1].equals("--verify-only");
  if(args.length!=1&&!verifyOnly)throw new IllegalArgumentException("Explicit production CAP path required");
  var cap=CAPFile.fromFile(Path.of(args[0]));var pkg=new AID("F05452414E01");var aid=new AID("F05452414E0101");
  if(!cap.getPackageAID().equals(pkg)||!cap.getAppletAIDs().equals(List.of(aid)))throw new IllegalStateException("Unexpected CAP identity");
  try(var wire=new NativeJcvmT0(19225)){
   if(!verifyOnly){
   var channel=new APDUBIBO(new BIBO(){public byte[] transceive(byte[] command){try{return wire.transmit(new CommandAPDU(command)).getBytes();}catch(Exception failure){throw new BIBOException("Owned VM19225",failure);}}public void close(){}});
   var gp=GPSession.connect(channel,new AID("A000000003000000"));gp.openSecureChannel(PlaintextKeys.defaultKey(),null,null,EnumSet.of(GPSession.APDUMode.MAC));
   if(gp.getRegistry().allAIDs().contains(aid)||gp.getRegistry().allAIDs().contains(pkg))throw new IllegalStateException("Existing CAP found; never overwrite an existing card");
   gp.loadCapFile(cap,null,null);gp.installAndMakeSelectable(pkg,aid,aid,Set.of(),null);
   }
   if(wire.transmit(new CommandAPDU(0,0xA4,4,0,aid.getBytes())).getSW()!=0x9000)throw new IllegalStateException("Applet SELECT failed");
   var feature=wire.transmit(new CommandAPDU(0x80,0x21,0,0,256));
   if(feature.getSW()!=0x9000||!Arrays.equals(feature.getData(),new byte[]{1,1,0,0,7}))throw new IllegalStateException("Encrypted blank-card feature invalid");
  }
  System.out.println("PASS owned VM19225: production encrypted CAP "+(verifyOnly?"verified":"installed")+"; blank card ready for issuance. Database untouched.");
 }
}
