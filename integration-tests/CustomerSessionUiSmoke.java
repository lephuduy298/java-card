import javafx.application.*;
import javafx.animation.PauseTransition;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javafx.util.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** One user PIN for wallet/pass operations, including recoverable card and backend failures. */
public class CustomerSessionUiSmoke extends Application {
 CustomerUiFixture fixture;Stage stage;boolean finished;
 public void init()throws Exception{fixture=new CustomerUiFixture("customer-session-errors");}
 public void start(Stage stage){this.stage=stage;fixture.app.start(stage);await(()->!field("card-pin").isDisabled(),()->{
  field("card-pin").setText("123456");button("start-customer-session").fire();await(()->find("counter-menu").isVisible(),this::wallet);
 });}
 Node find(String id){stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();TabPane tabs=(TabPane)stage.getScene().lookup("#counter-tabs");Node local=tabs.getSelectionModel().getSelectedItem().getContent().lookup("#"+id);return local==null?stage.getScene().lookup("#"+id):local;}
 TextInputControl field(String id){return (TextInputControl)find(id);}
 ButtonBase button(String id){return (ButtonBase)find(id);}
 String text(String id){ServiceCounterUiSmoke.revealMoneyFor(id,this::find);return ((Label)find(id)).getText();}
 void check(boolean condition,String text){if(!condition)throw new AssertionError(text);}
 void stillLoggedIn(){check(!find("customer-welcome").isVisible()&&find("counter-tabs").isVisible(),"Service remains open without returning to PIN login");check(fixture.policies.get()==1,"Customer authenticated only once at the start");}
 void wallet(){try{
  fixture.walletAuthRefusals=1;button("counter-top-up").fire();await(()->!button("read-wallet").isDisabled()&&text("wallet-state").contains("0 đ"),()->{
   stillLoggedIn();check(fixture.walletAuthRefusals==0,"Wallet read recovered using session PIN");
   fixture.walletAuthRefusals=2;button("read-wallet").fire();await(()->!button("read-wallet").isDisabled()&&text("top-up-result").contains("Làm mới"),()->{
    stillLoggedIn();check(fixture.walletAuthRefusals==0,"Authentication read retry is bounded");
    button("read-wallet").fire();await(()->!button("read-wallet").isDisabled()&&text("wallet-state").contains("0 đ"),this::topUp);
   });
  });
 }catch(Throwable error){fail(error);}}
 void topUp(){try{
  stillLoggedIn();button("top-up-preset-500000").fire();button("top-up-submit").fire();ServiceCounterUiSmoke.confirmTopUp(true);
  await(()->!button("read-wallet").isDisabled()&&text("wallet-state").contains("500.000"),this::pass);
 }catch(Throwable error){fail(error);}}
 void pass(){try{
  stillLoggedIn();button("counter-all-services").fire();fixture.passAuthRefusals=1;button("counter-buy-pass").fire();
  await(()->!button("read-travel-state").isDisabled()&&text("travel-state").contains("Chưa đăng ký"),()->{
   stillLoggedIn();check(fixture.passAuthRefusals==0,"Pass read recovered using session PIN");
   fixture.rejectNextTravel=true;button("pass-scope-choice-3").fire();button("renew-pass").fire();
   await(()->!button("read-travel-state").isDisabled()&&text("travel-result").contains("Chưa thể mua vé"),()->{
    stillLoggedIn();button("read-travel-state").fire();await(()->!button("read-travel-state").isDisabled()&&text("travel-state").contains("Chưa đăng ký"),this::renew);
   });
  });
 }catch(Throwable error){fail(error);}}
 void renew(){try{
  stillLoggedIn();button("renew-pass").fire();
  await(()->!button("read-travel-state").isDisabled()&&text("travel-state").contains("Liên tuyến"),this::finishSession);
 }catch(Throwable error){fail(error);}}
 void finishSession(){try{
  stillLoggedIn();check(fixture.topUpCommands.get()==1&&fixture.renewCommands.get()==1,"Financial writes occur exactly once");
  button("counter-all-services").fire();button("counter-change-pin").fire();check(!find("customer-welcome").isVisible()&&field("new-pin").isDisabled(),"Sensitive PIN change retains its old-PIN gate without ending session");
  button("counter-all-services").fire();fixture.wrongNextPin=true;button("counter-top-up").fire();
  await(()->find("customer-welcome").isVisible()&&!field("card-pin").isDisabled(),()->{
   check(text("pin-feedback").contains("PIN sai"),"A genuinely refused cached PIN ends the session");check(fixture.policies.get()==1,"No hidden customer re-login");
   finished=true;fixture.close();stage.close();Platform.exit();System.out.println("PASS: one customer PIN covers wallet and pass reads/writes; transient authentication and business errors keep the service session; retries are bounded, financial writes are not duplicated, wrong PIN ends session, sensitive PIN change stays gated.");
  });
 }catch(Throwable error){fail(error);}}
 void await(BooleanSupplier condition,Runnable next){await(condition,next,System.nanoTime()+TimeUnit.SECONDS.toNanos(15));}
 void await(BooleanSupplier condition,Runnable next,long deadline){try{if(condition.getAsBoolean()){next.run();return;}if(System.nanoTime()>deadline)throw new AssertionError("Customer session timeout");var pause=new PauseTransition(Duration.millis(70));pause.setOnFinished(e->await(condition,next,deadline));pause.play();}catch(Throwable error){fail(error);}}
 void fail(Throwable error){if(finished)return;finished=true;error.printStackTrace();fixture.close();Platform.exit();System.exit(1);}
 public static void main(String[] args){launch(args);}
}
