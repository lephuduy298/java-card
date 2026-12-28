import javafx.scene.control.*;
import javafx.stage.Stage;
import java.time.*;
import java.util.*;

/** Actual JavaFX -> services -> source applet, including T=0 wire commands. */
public final class MonthlyPassPaymentUiSmoke extends ServiceCounterUiSmoke {
 final LocalDate day=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
 String date(int offset){return day.plusDays(offset).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/uuuu"));}
 @Override public void init()throws Exception{
  fixture=new CustomerUiFixture("monthly-pass-payment");fixture.t0Only=true;
  fixture.card.verifyPin("123456".toCharArray());fixture.card.topUp(UUID.randomUUID(),0,500000);fixture.card.endSession();
 }
 @Override public void start(Stage stage){this.stage=stage;fixture.app.start(stage);await(()->!field("card-pin").isDisabled(),()->{
  field("card-pin").setText("123456");button("start-customer-session").fire();await(this::counterOpen,()->{
   button("counter-buy-pass").fire();await(()->!button("read-travel-state").isDisabled()&&text("travel-state").contains("500.000"),this::buyWithWallet);
  });
 });}
 String text(String id){revealMoneyFor(id,this::lookup);return ((Label)lookup(id)).getText();}
 void ready(Runnable next){await(()->!button("read-travel-state").isDisabled(),next);}
 void sessionOpen(){check(counterOpen(),"Counter session remains open");check(fixture.policies.get()==1,"Only initial user PIN login");}
 void buyWithWallet(){try{
  check(lookup("pass-fee-confirmed")==null,"No cash choice; wallet is mandatory");check(text("pass-payment-hint").contains("trừ 200.000"),"Payment mode and exact fee clear before purchase");
  button("renew-pass").fire();ready(()->{
   sessionOpen();check(text("travel-result").contains("Đã trừ ví: 200.000"),"Shows actual debit");check(text("travel-state").contains("300.000")&&text("travel-state").contains(date(29)),"Wallet and pass update together");
   check(fixture.intents.values().stream().anyMatch(i->Boolean.TRUE.equals(i.get("allowWallet"))&&Boolean.FALSE.equals(i.get("feeConfirmed"))&&Integer.valueOf(200000).equals(i.get("charge"))),"Unchecked sends wallet payment");
   button("renew-pass").fire();ready(()->{
    check(text("travel-state").contains("100.000")&&text("travel-state").contains(date(59)),"Wallet renewal charges once and extends 30 days");
    button("renew-pass").fire();ready(this::insufficient);
   });
  });
 }catch(Throwable error){fail(error);}}
 void insufficient(){try{
  sessionOpen();check(text("travel-result").equals("Số dư không đủ"),"Insufficient message contains only the requested text");check(button("travel-top-up").isVisible(),"Insufficient result links to top-up");
  check(lookup("travel-result").isVisible()&&lookup("travel-result").getPseudoClassStates().contains(javafx.css.PseudoClass.getPseudoClass("notice-error")),"Insufficient notice prominent in form");
  check(text("travel-state").contains("100.000")&&text("travel-state").contains(date(59)),"Insufficient preserves balance and pass");
  save("monthly-wallet-insufficient",()->{
   button("travel-top-up").fire();await(()->!button("read-wallet").isDisabled(),()->{
    button("top-up-preset-100000").fire();int before=fixture.writes.get();button("top-up-submit").fire();check(fixture.writes.get()==before,"Opening simulated transfer confirmation creates no intent");
    for(var window:java.util.List.copyOf(javafx.stage.Window.getWindows()))if(window.getScene()!=null&&window.getScene().lookup("#top-up-confirm") instanceof ButtonBase confirm)check(confirm.getText().equals("Đã chuyển tiền"),"Self-service confirmation has no staff or cash wording");
    confirmTopUp(true);await(()->!button("read-wallet").isDisabled(),()->{check(text("wallet-state").contains("200.000"),"Top-up credited the same customer wallet");button("counter-all-services").fire();button("counter-buy-pass").fire();ready(()->{button("renew-pass").fire();ready(this::walletPaidAfterTopUp);});});
   });
  });
 }catch(Throwable error){fail(error);}}
 void walletPaidAfterTopUp(){try{
  sessionOpen();check(text("travel-result").contains("Đã trừ ví: 200.000"),"Pass is paid by wallet after simulated transfer");
  check(text("travel-state").contains("0 đ")&&text("travel-state").contains(date(89)),"Renewal debits wallet and extends pass");
  check(fixture.renewCommands.get()==4&&fixture.writes.get()==10,"Four pass operations and one explicit top-up reserve/confirm once each");check(fixture.topUpCommands.get()==2,"Top-up occurs only after explicit transfer confirmation");
  check(fixture.wireInstructions.contains(0x7B)&&!fixture.wireInstructions.contains(0x65),"Monthly wallet and cash work over T=0 booking command");
  fixture.card.verifyPin("123456".toCharArray());var wallet=fixture.card.wallet();var pass=fixture.card.pass();fixture.card.endSession();
  check(wallet.balance()==0&&wallet.counter()==6,"Actual source card final balance and counter");check(pass.passEnd().equals(day.plusDays(89)),"Actual source card final pass");
  save("monthly-wallet-after-top-up",this::finish);
 }catch(Throwable error){fail(error);}}
 @Override void finish(){finished=true;fixture.close();stage.close();javafx.application.Platform.exit();System.out.println("PASS: wallet-only passes, exact insufficient notice, direct link to self-service top-up, transfer confirmation before credit, wallet renewal after top-up, one PIN login, T=0 and single writes.");}
 public static void main(String[] args){launch(args);}
}
