import javafx.scene.control.*;
import javafx.stage.Stage;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/** Real JavaFX navigation and source applet: new balances/periods without pressing Refresh. */
public final class AutoRefreshCounterUiSmoke extends ServiceCounterUiSmoke {
 final LocalDate day=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
 @Override public void init()throws Exception{
  fixture=new CustomerUiFixture("counter-auto-refresh");fixture.t0Only=true;
  fixture.card.verifyPin("123456".toCharArray());fixture.card.topUp(UUID.randomUUID(),0,600000);fixture.card.endSession();
 }
 @Override public void start(Stage stage){this.stage=stage;fixture.app.start(stage);await(()->!field("card-pin").isDisabled(),()->{
  field("card-pin").setText("123456");button("start-customer-session").fire();await(this::counterOpen,()->{
   button("counter-buy-pass").fire();await(()->!button("read-travel-state").isDisabled()&&text("travel-state").contains("600.000"),this::openWallet);
  });
 });}
 String text(String id){revealMoneyFor(id,this::lookup);return ((Label)lookup(id)).getText();}
 void openWallet(){try{
  tab(1);await(()->!button("read-wallet").isDisabled()&&text("wallet-state").contains("600.000"),()->{
   button("top-up-preset-100000").fire();button("top-up-submit").fire();confirmTopUp(true);
   await(()->!button("read-wallet").isDisabled()&&text("wallet-state").contains("700.000"),this::buyPass);
  });
 }catch(Throwable error){fail(error);}}
 void buyPass(){try{
  tab(2);await(()->!button("read-travel-state").isDisabled()&&text("travel-state").contains("700.000"),()->{
   button("pass-scope-choice-1").fire();button("renew-pass").fire();await(()->!button("read-travel-state").isDisabled()&&text("travel-state").contains("500.000"),this::walletAfterPurchase);
  });
 }catch(Throwable error){fail(error);}}
 void walletAfterPurchase(){try{
  tab(1);await(()->!button("read-wallet").isDisabled()&&text("wallet-state").contains("500.000"),this::cardInformation);
 }catch(Throwable error){fail(error);}}
 void cardInformation(){try{
  tab(0);await(()->!button("read-full-profile").isDisabled()&&text("profile-pass-name").contains("BUS30"),()->{
   button("profile-balance-toggle").fire();check(text("profile-balance").contains("500.000"),"Information screen reloads the debited balance");
   check(text("profile-pass-dates").contains(day.plusDays(29).format(DateTimeFormatter.ofPattern("dd/MM/uuuu"))),"Information screen reloads the purchased pass");
   tab(2);await(()->!button("read-travel-state").isDisabled()&&text("travel-state").contains("500.000"),this::reentry);
  });
 }catch(Throwable error){fail(error);}}
 void reentry(){try{
  check(button("renew-pass").getText().equals("Gia hạn"),"Revisited pass screen knows the existing pass");
  check(text("pass-booking-preview").contains(day.plusDays(30).format(DateTimeFormatter.ofPattern("dd/MM/uuuu"))),"Revisited pass screen calculates the next period");
  button("counter-all-services").fire();button("counter-top-up").fire();await(()->!button("read-wallet").isDisabled()&&text("wallet-state").contains("500.000"),()->{
   check(fixture.topUpCommands.get()==2&&fixture.renewCommands.get()==1,"Navigation never repeats a financial write");check(fixture.policies.get()==1,"Navigation keeps the existing customer login");
   fixture.rejectWalletRead=true;tab(2);await(()->!button("read-travel-state").isDisabled(),()->{tab(1);await(()->!button("read-wallet").isDisabled()&&button("top-up-submit").isDisabled(),()->{
    check(!text("wallet-state").contains("500.000"),"A failed refresh does not leave an actionable old wallet");fixture.rejectWalletRead=false;tab(2);await(()->!button("read-travel-state").isDisabled(),()->{tab(1);await(()->!button("read-wallet").isDisabled()&&text("wallet-state").contains("500.000"),this::finish);});
   });});
  });
 }catch(Throwable error){fail(error);}}
 @Override void finish(){finished=true;fixture.close();stage.close();javafx.application.Platform.exit();System.out.println("PASS: direct counter tabs and menu reentry reload wallet/pass state after top-up and purchase; next period is current, no extra financial writes or customer login, failed reads invalidate the old wallet.");}
 public static void main(String[] args){launch(args);}
}
