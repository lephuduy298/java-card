package vn.transport.desktop.card.transport;

import java.util.Arrays;
import javax.smartcardio.CommandAPDU;

/** T=0 reserves INS 6x/9x for procedure/status bytes; use the applet's 7x aliases. */
public final class PcscCommands {
 private PcscCommands() { }
 public static CommandAPDU adapt(CommandAPDU command,String protocol) {
  if(!"T=0".equals(protocol)||command.getCLA()!=0x80||command.getINS()<0x60||command.getINS()>0x69)return command;
  byte[] bytes=command.getBytes();
  try{bytes[1]=(byte)(command.getINS()+0x10);return new CommandAPDU(bytes);}
  finally{Arrays.fill(bytes,(byte)0);}
 }
}
