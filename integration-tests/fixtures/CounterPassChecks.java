import java.util.*;
import java.nio.*;
import java.time.*;
import vn.transport.backend.wallet.AesCmac;

/** Card-side authorization and interoperability; uses actual applet source with JCA-backed primitives. */
public final class CounterPassChecks {
 static byte[] send(int ins,byte[] body,int sw){return CounterCreditChecks.request(ins,body,sw);}
 static byte[] auth(int kind,byte[] data)throws Exception{return CounterMaintenanceChecks.authorization(kind,data);}
 static byte[] read()throws Exception{send(0x88,auth(5,new byte[0]),0x9000);return send(0x8E,new byte[0],0x9000);}
 static byte[] purchase(int scope,int price)throws Exception{return purchase(scope,price,true);}
 static byte[] purchase(int scope,int price,boolean wallet)throws Exception{return purchase(scope,price,wallet,false);}
 static byte[] purchase(int scope,int price,boolean wallet,boolean tamperPayment)throws Exception{
  byte[] snapshot=read();var state=ByteBuffer.wrap(snapshot);int counter=state.getShort(3)&65535;LocalDate start=LocalDate.of(2026,12,23);for(int i=0;i<(snapshot[9]&255);i++){int at=10+i*9;LocalDate end=LocalDate.of(state.getShort(at+5)&65535,snapshot[at+7]&255,snapshot[at+8]&255);if((snapshot[at]&scope)!=0&&!end.isBefore(start))start=end.plusDays(1);}long serial=CounterMaintenanceChecks.serial;byte[] data=ByteBuffer.allocate(40).putLong(3).putLong(serial).putShort((short)counter).put((byte)scope).putShort((short)2026).put((byte)12).put((byte)23).put((byte)(wallet?1:0)).putShort((short)start.getYear()).put((byte)start.getMonthValue()).put((byte)start.getDayOfMonth()).putInt(1).putInt(price).put(new byte[]{0,60,40,80}).array();
  byte[] authorization=auth(6,data);send(0x88,authorization,0x9000);if(tamperPayment){data[23]=(byte)(wallet?0:1);send(0x8F,data,0x6982);return null;}byte[] proof=send(0x8F,data,0x9000);int size=proof[0]&255;
  if(size+33!=proof.length)throw new AssertionError("Proof length");byte[] body=Arrays.copyOf(authorization,106);if(!Arrays.equals(AesCmac.compute(CounterCreditChecks.key,body),Arrays.copyOfRange(proof,size+1,size+17)))throw new AssertionError("Authorization binding");
  byte[] message=ByteBuffer.allocate(112+size).put(new byte[]{'T','P','V','R',1}).put(body).put((byte)size).put(proof,1,size).array();if(!Arrays.equals(AesCmac.compute(CounterCreditChecks.key,message),Arrays.copyOfRange(proof,size+17,proof.length)))throw new AssertionError("Card proof MAC");
  AppletChecks.card.deselect();AppletChecks.card.select();if(!Arrays.equals(proof,send(0x1A,new byte[0],0x9000)))throw new AssertionError("Durable proof recovery");send(0x8F,data,0x6985);return proof;
 }
 public static void main(String[] args)throws Exception{
  CounterCreditChecks.main(new String[0]);send(0x8E,new byte[0],0x6985);byte[] snapshot=read();if(snapshot.length!=10||snapshot[1]!=0||ByteBuffer.wrap(snapshot).getInt(5)!=5100000)throw new AssertionError("Scoped snapshot");send(0x30,new byte[0],0x6982);send(0x7A,new byte[0],0x6982);
  byte[] bad=auth(5,new byte[0]);bad[121]^=1;send(0x88,bad,0x6982);AppletChecks.tries(5);
  byte[] proof=purchase(1,200000);if(ByteBuffer.wrap(proof).getInt(35)!=4900000||proof[39]!=1)throw new AssertionError("Wallet debit");
  proof=purchase(1,10000000);if(proof[39]!=2||proof[40]!=1||ByteBuffer.wrap(proof).getInt(35)!=4900000)throw new AssertionError("Insufficient preserves balance and signs rejection");
  byte[] feature=send(0x1B,new byte[0],0x9000);if(feature.length!=2||feature[0]!=1||feature[1]!=1)throw new AssertionError("Cash feature");byte[] before=read();purchase(2,10000000,false,true);byte[] after=read();if(ByteBuffer.wrap(before).getShort(3)!=ByteBuffer.wrap(after).getShort(3)||after[9]!=before[9])throw new AssertionError("Payment mode alteration must not change wallet or calendar");proof=purchase(2,10000000,false);if(proof[26]!=0||ByteBuffer.wrap(proof).getInt(27)!=0||ByteBuffer.wrap(proof).getInt(35)!=4900000||proof[39]!=1)throw new AssertionError("Signed cash pass preserves wallet despite insufficient wallet funds");
  for(int scope:new int[]{2,3,1,2,3,1,2})purchase(scope,1);proof=purchase(3,1);if((proof[0]&255)!=139||proof[39]!=2||proof[40]!=7)throw new AssertionError("Maximum calendar and signed full rejection");
  CounterMaintenanceChecks.apply(4,new byte[0]);send(0x88,auth(5,new byte[0]),0x9000);send(0x8E,new byte[0],0x6985);
  System.out.println("PASS: scoped travel read and signed wallet/cash passes without PIN, exact payment binding, durable proof, no replay, insufficient/full calendar, maximum proof length, PIN isolation and first-use guard.");
 }
}
