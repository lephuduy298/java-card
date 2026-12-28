import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.stage.Stage;
import java.util.*;
import vn.transport.desktop.model.FarePolicy;

public class PricingUiSmoke extends ServiceCounterUiSmoke {
 int verifiesBeforeStation;
 @Override public void init()throws Exception{fixture=new CustomerUiFixture("pricing-ui");fixture.swap("a".repeat(32),"Học sinh",1);fixture.t0Only=true;fixture.card.verifyPin("123456".toCharArray());fixture.card.topUp(UUID.randomUUID(),0,200000);fixture.card.endSession();}
 @Override public void start(Stage stage){this.stage=stage;fixture.app.start(stage);stage.setWidth(920);await(()->!field("card-pin").isDisabled(),()->{field("card-pin").setText("123456");button("start-customer-session").fire();await(this::counterOpen,()->{button("counter-buy-pass").fire();ready(this::discount);});});}
 @Override Node lookup(String id){layout();Node role=roles().getSelectionModel().getSelectedItem().getContent();if(roles().getSelectionModel().getSelectedIndex()==0){TabPane tabs=(TabPane)role.lookup("#counter-tabs");if(tabs!=null){Node local=tabs.getSelectionModel().getSelectedItem().getContent().lookup("#"+id);if(local!=null)return local;}}Node local=role.lookup("#"+id);return local==null?stage.getScene().lookup("#"+id):local;}
 String text(String id){revealMoneyFor(id,this::lookup);return ((Label)lookup(id)).getText();}
 void ready(Runnable next){await(()->!button("read-travel-state").isDisabled(),next);}
 void discount(){try{
  check(text("pass-discount").contains("Học sinh")&&text("pass-discount").contains("60%"),"Actual card category and 60 percent shown");check(text("pass-price-1").contains("80.000")&&text("pass-price-2").contains("120.000")&&text("pass-price-3").contains("180.000"),"Every product shows payable after discount");check(lookup("pass-fee-confirmed")==null&&text("pass-payment-hint").contains("80.000"),"Wallet is the only payment method and shows discounted amount");
  save("pricing-student",()->{button("renew-pass").fire();ready(this::stale);});
 }catch(Throwable error){fail(error);}}
 void stale(){try{
  check(text("travel-state").contains("120.000")&&text("travel-result").contains("80.000"),"Wallet debited discounted amount once");
  fixture.pricing=new FarePolicy(2,List.of(250000,300000,450000),List.of(10000,20000),List.of(0,50,40,80),List.of(0,50,40,80));button("renew-pass").fire();
  ready(()->{check(text("travel-result").contains("Bảng giá"),"Stale price requires refresh");check(fixture.renewCommands.get()==1,"Stale price did not write card");check(!lookup("customer-welcome").isVisible(),"Price refresh keeps customer PIN session");button("read-travel-state").fire();ready(this::newPrice);});
 }catch(Throwable error){fail(error);}}
 void newPrice(){try{
  check(text("pass-price-1").contains("125.000")&&text("pass-discount").contains("50%"),"Admin price and discount update loaded");button("renew-pass").fire();ready(()->{check(text("travel-result").equals("Số dư không đủ"),"Insufficient is concise");check(text("travel-state").contains("120.000"),"Decline kept balance");try{fundWallet(125000);}catch(Exception error){fail(error);return;}button("read-travel-state").fire();ready(()->{button("renew-pass").fire();ready(this::walletPaid);});});
 }catch(Throwable error){fail(error);}}
 void walletPaid(){try{
  check(text("travel-result").contains("Đã trừ ví: 125.000")&&text("travel-state").contains("120.000"),"Wallet pays the refreshed discounted price");check(fixture.renewCommands.get()==3&&fixture.policies.get()==1,"Single initial PIN, no duplicate financial writes");save("pricing-updated",()->{
   verifiesBeforeStation=fixture.source.get().verifications;roles().getSelectionModel().select(2);button("read-travel-state").fire();await(()->!button("validate-trip").isDisabled(),()->{button("validate-trip").fire();ready(this::walletTrip);});
  });
 }catch(Throwable error){fail(error);}}
 void walletTrip(){try{
  revealMoneyFor("confirm-wallet-fallback",this::lookup);
  check(button("confirm-wallet-fallback").isVisible()&&button("confirm-wallet-fallback").getText().contains("10.000"),"Station clearly requests consent for discounted configured fare");button("confirm-wallet-fallback").fire();ready(()->{check(text("travel-state").contains("110.000")&&text("travel-result").contains("10.000"),"Configured fare 20000 less 50 percent debited");check(fixture.source.get().verifications==verifiesBeforeStation,"Station prices/trips do not present PIN");finish();});
 }catch(Throwable error){fail(error);}}
 @Override void finish(){finished=true;fixture.close();stage.close();javafx.application.Platform.exit();System.out.println("PASS: card category discounts, net prices, stale pricing rejected before write, refresh, concise insufficient notice, wallet-only payment and discounted PIN-less station fare.");}
 public static void main(String[] args){launch(args);}
}
