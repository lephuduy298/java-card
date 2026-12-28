import javafx.scene.control.Label;

/** Actual applet source, isolated HTTP issuer, device session, confirmation and authenticated proof. */
public final class CounterCashUiSmoke extends ServiceCounterUiSmoke {
 @Override public void init()throws Exception{fixture=new CustomerUiFixture("counter-cash-ui",true,true);fixture.swap("a".repeat(32),"Nguyễn Văn An",2);}
 @Override void walletReady(){try{
  revealMoneyFor("wallet-state",this::lookup);int before=fixture.writes.get();fixture.wireInstructions.clear();
  button("top-up-preset-100000").fire();button("top-up-submit").fire();check(fixture.writes.get()==before&&fixture.topUpCommands.get()==0,"Popup creates no intent and writes no card");
  confirmTopUp(false);check(fixture.writes.get()==before&&fixture.topUpCommands.get()==0,"Cancel creates no intent and writes no card");
  check(!button("top-up-submit").isDisabled(),"Cancel allows editing and retry");button("top-up-submit").fire();confirmTopUp(true);
  await(()->!button("read-wallet").isDisabled(),()->{
   check(((Label)lookup("top-up-result")).getText().contains("Đã nạp 100.000"),"Counter credits enrolled card");
   check(((Label)lookup("wallet-state")).getText().contains("100.000"),"Confirmed balance displayed");
   check(fixture.writes.get()==before+3&&fixture.topUpCommands.get()==1,"Reserve, authorize, proof confirmation, one card credit");
   check(fixture.wireInstructions.contains(0x81)&&!fixture.wireInstructions.contains(0x61)&&!fixture.wireInstructions.contains(0x20),"Cash credit has no legacy write and no customer PIN verification");
   check(fixture.logins.get()==0,"Counter uses provisioned device session");save("counter-cash-confirmed",this::finish);
  });
 }catch(Throwable error){fail(error);}}
 @Override void finish(){super.finish();System.out.println("PASS: counter cash confirmation/cancel, enrolled applet, device authority, authenticated card proof and no VERIFY_PIN during credit.");}
 public static void main(String[] args){launch(args);}
}
