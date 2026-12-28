import java.util.Set;

/** Same service-counter workflow through a transport that rejects T=0-reserved INS values. */
public class PcscT0UiSmoke extends ServiceCounterUiSmoke {
 @Override public void init()throws Exception{super.init();fixture.t0Only=true;}
 @Override void finish(){
  check(fixture.wireInstructions.containsAll(Set.of(0x70,0x71,0x7A,0x7F)),"T=0-safe wallet, top-up, bookings and custom registration commands were used");
  check(fixture.wireInstructions.stream().noneMatch(ins->(ins&0xF0)==0x60||(ins&0xF0)==0x90),"No invalid T=0 INS values reached the transport");
  super.finish();
 }
 public static void main(String[] args){launch(args);}
}
