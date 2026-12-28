import javafx.scene.*;
import javafx.scene.control.*;
import vn.transport.desktop.ui.TouchKeyboard;

/** Balance-only privacy; fares, input amounts and transaction charges remain visible. */
public final class MoneyPrivacyUiSmoke extends PricingUiSmoke {
 Label previousBalance;TextInputControl enteredAmount;
 @Override String text(String id){return ((Label)lookup(id)).getText();}
 void masked(String id,String amount){Label value=(Label)lookup(id);check(value.getText().contains("***")&&!value.getText().contains(amount),id+" hidden by default");check(!value.getAccessibleText().contains(amount),id+" hidden from accessibility");}
 @Override void discount(){try{
  masked("travel-state","200.000");check(text("pass-price-1").equals("80.000 đ")&&text("pass-price-2").equals("120.000 đ")&&text("pass-price-3").equals("180.000 đ"),"Discounted prices remain visible");
  check(lookup("pass-fee-confirmed")==null&&text("pass-payment-hint").contains("80.000"),"Wallet payment amount remains visible");
  var period=text("pass-booking-preview");button("travel-balance-toggle").fire();check(text("travel-state").contains("200.000"),"Eye reveals actual balance");check(text("pass-booking-preview").equals(period),"Reveal does not change automatic period");button("travel-balance-toggle").fire();masked("travel-state","200.000");
  button("renew-pass").fire();ready(this::purchased);
 }catch(Throwable error){fail(error);}}
 void purchased(){try{
  masked("travel-state","120.000");check(text("travel-result").contains("80.000"),"Actual charge remains visible in receipt");button("travel-balance-toggle").fire();check(text("travel-state").contains("120.000"),"Eye reveals balance after discounted purchase");previousBalance=(Label)lookup("travel-state");
  save("wallet-privacy-pass",()->{button("counter-all-services").fire();check(previousBalance.getText().contains("***")&&!previousBalance.getText().contains("120.000"),"Leaving service immediately masks balance");button("counter-top-up").fire();await(()->!button("read-wallet").isDisabled(),this::walletPrivacy);});
 }catch(Throwable error){fail(error);}}
 void walletPrivacy(){try{
  masked("wallet-state","120.000");check(button("top-up-preset-100000").getText().equals("100.000 đ"),"Top-up presets are not masked");
  enteredAmount=field("top-up-amount");check(!(enteredAmount instanceof PasswordField),"Amount remains a normal text input");enteredAmount.setText("100000");enteredAmount.positionCaret(enteredAmount.getLength());((TouchKeyboard)stage.getScene().lookup("#touch-keyboard")).select(enteredAmount);check(text("keyboard-preview").equals("100000"),"Touch keyboard shows entered top-up amount normally");
  button("top-up-submit").fire();ServiceCounterUiSmoke.confirmTopUp(true);await(()->!button("read-wallet").isDisabled(),this::toppedUp);
 }catch(Throwable error){fail(error);}}
 void toppedUp(){try{
  masked("wallet-state","220.000");check(text("top-up-result").contains("100.000"),"Top-up receipt amount remains visible");button("wallet-balance-toggle").fire();check(text("wallet-state").contains("220.000"),"Eye reveals updated wallet balance");button("wallet-balance-toggle").fire();masked("wallet-state","220.000");button("wallet-balance-toggle").fire();
  button("read-wallet").fire();masked("wallet-state","220.000");await(()->!button("read-wallet").isDisabled(),()->{masked("wallet-state","220.000");save("wallet-privacy-top-up",this::busPrivacy);});
 }catch(Throwable error){fail(error);}}
 void busPrivacy(){try{
  roles().getSelectionModel().select(1);button("read-travel-state").fire();await(()->!button("validate-trip").isDisabled(),()->{masked("travel-state","220.000");button("travel-balance-toggle").fire();check(text("travel-state").contains("220.000"),"Bus station has its own balance eye");previousBalance=(Label)lookup("travel-state");stationPrivacy();});
 }catch(Throwable error){fail(error);}}
 void stationPrivacy(){try{
  roles().getSelectionModel().select(2);check(!previousBalance.getText().contains("220.000"),"Changing station clears previously revealed balance");button("read-travel-state").fire();await(()->!button("validate-trip").isDisabled(),()->{masked("travel-state","220.000");button("validate-trip").fire();ready(()->{
   check(button("confirm-wallet-fallback").getText().contains("6.000"),"Station consent fare remains visible before payment");button("confirm-wallet-fallback").fire();ready(this::stationPaid);
  });});
 }catch(Throwable error){fail(error);}}
 void stationPaid(){try{
  masked("travel-state","214.000");check(text("travel-result").contains("6.000"),"Station receipt keeps its actual fare");button("travel-balance-toggle").fire();check(text("travel-state").contains("214.000"),"Station charged exact discounted fare");
  roles().getSelectionModel().select(0);button("counter-top-up").fire();await(()->!button("read-wallet").isDisabled(),()->{masked("wallet-state","214.000");button("wallet-balance-toggle").fire();check(text("wallet-state").contains("214.000"),"Refresh reads balance changed by station");button("counter-all-services").fire();button("counter-buy-pass").fire();ready(this::checkInsufficient);});
 }catch(Throwable error){fail(error);}}
 void checkInsufficient(){try{
  button("pass-scope-choice-3").fire();button("renew-pass").fire();ready(()->{masked("travel-state","34.000");button("renew-pass").fire();ready(()->{
   check(text("travel-result").equals("Số dư không đủ")&&button("travel-top-up").isVisible(),"Concise insufficient notice links to top-up");check(!((Label)lookup("travel-result")).getAccessibleText().contains("34.000"),"Error accessibility does not reveal balance");button("travel-balance-toggle").fire();check(text("travel-result").equals("Số dư không đủ"),"Revealing wallet balance does not expand the error");button("travel-balance-toggle").fire();check(text("travel-result").equals("Số dư không đủ"),"Hiding wallet balance keeps the error concise");button("end-customer-session").fire();check(enteredAmount.getText().isEmpty(),"Ending session clears previous amount input");finish();
  });});
 }catch(Throwable error){fail(error);}}
 @Override void finish(){finished=true;fixture.close();stage.close();javafx.application.Platform.exit();System.out.println("PASS: only wallet balances are masked across counter and both stations; eyes, accessibility and lifecycle resets work, while fares, presets, input, keyboard and receipts stay visible with correct payments.");}
 public static void main(String[] args){launch(args);}
}
