import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Single-product purchase, independent periods, advance bookings and station activation. */
public final class ScheduledPassUiSmoke extends ServiceCounterUiSmoke {
 final LocalDate day=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));int verifiedBeforeStations;
 @Override public void init()throws Exception{fixture=new CustomerUiFixture("scheduled-pass");fixture.t0Only=true;fixture.card.verifyPin("123456".toCharArray());fixture.card.topUp(UUID.randomUUID(),0,2000000);fixture.card.endSession();}
 @Override public void start(Stage stage){this.stage=stage;fixture.app.start(stage);await(()->!field("card-pin").isDisabled(),()->{field("card-pin").setText("123456");button("start-customer-session").fire();await(this::counterOpen,()->{button("counter-buy-pass").fire();ready(this::bus);});});}
 @Override Node lookup(String id){layout();Node role=roles().getSelectionModel().getSelectedItem().getContent();if(roles().getSelectionModel().getSelectedIndex()==0){TabPane tabs=(TabPane)role.lookup("#counter-tabs");if(tabs!=null){Node local=tabs.getSelectionModel().getSelectedItem().getContent().lookup("#"+id);if(local!=null)return local;}}Node local=role.lookup("#"+id);return local==null?stage.getScene().lookup("#"+id):local;}
 String text(String id){revealMoneyFor(id,this::lookup);return ((Label)lookup(id)).getText();}
 void ready(Runnable next){await(()->!button("read-travel-state").isDisabled()&&!button("renew-pass").isDisabled(),next);}
 void choose(int scope){button("pass-scope-choice-"+scope).fire();}
 void preview(int offset){String start=day.plusDays(offset).format(DateTimeFormatter.ofPattern("dd/MM/uuuu"));check(text("pass-booking-preview").contains(start),"Exact start date visible before payment: "+start);}
 void buy(Runnable next){check(lookup("pass-fee-confirmed")==null,"Wallet is the only payment method");button("renew-pass").fire();ready(next);}
 void bus(){try{choose(1);preview(0);buy(()->{check(text("travel-state").contains("1.800.000"),"BUS30 debit");choose(2);preview(0);buy(this::metroBought);});}catch(Throwable error){fail(error);}}
 void metroBought(){try{
  check(text("travel-state").contains("BUS30")&&text("travel-state").contains("MET30")&&text("travel-state").contains("Đang hiệu lực"),"Independent routes begin today");
  choose(3);preview(30);check(button("renew-pass").getText().equals("Đăng ký kỳ tiếp theo"),"Combined available for following period");check(!button("pass-scope-choice-3").isDisabled(),"Advance combined purchase selectable");
  save("scheduled-pass-preview",()->buy(this::combinedBought));
 }catch(Throwable error){fail(error);}}
 void combinedBought(){try{
  check(text("travel-state").contains("Liên tuyến")&&text("travel-state").contains(day.plusDays(59).format(DateTimeFormatter.ofPattern("dd/MM/uuuu"))),"Combined waits until both singles end");
  choose(1);preview(60);buy(()->{choose(2);preview(60);buy(()->{choose(3);preview(90);buy(this::insufficient);});});
 }catch(Throwable error){fail(error);}}
 void insufficient(){try{
  check(text("travel-state").contains("100.000"),"Exactly six purchases charged once");choose(1);preview(120);buy(()->{
   check(text("travel-result").contains("Số dư không đủ"),"Insufficient notice is clear");check(text("travel-state").contains("100.000"),"Insufficient leaves wallet unchanged");
   check(!text("travel-state").contains(day.plusDays(149).format(DateTimeFormatter.ofPattern("dd/MM/uuuu"))),"Insufficient does not add requested period");check(fixture.renewCommands.get()==7,"One financial APDU per purchase attempt");
   button("counter-all-services").fire();button("counter-information").fire();await(()->!button("read-full-profile").isDisabled()&&!button("profile-balance-toggle").isDisabled(),this::overview);
  });
 }catch(Throwable error){fail(error);}}
 void overview(){try{
  check(text("profile-balance").equals("***"),"Balance privacy preserved");VBox bookings=(VBox)lookup("profile-pass-bookings");check(bookings.getChildren().size()==6,"Overview contains all current and future periods");
  check(fixture.policies.get()==1,"Purchases need only initial PIN login");save("scheduled-pass-overview",()->{
   verifiedBeforeStations=fixture.source.get().verifications;roles().getSelectionModel().select(1);button("read-travel-state").fire();await(()->!button("validate-trip").isDisabled(),()->{button("validate-trip").fire();await(()->!button("read-travel-state").isDisabled(),this::metroStation);});
  });
 }catch(Throwable error){fail(error);}}
 void metroStation(){try{
  check(text("travel-result").contains("Thành công"),"Current bus pass used");roles().getSelectionModel().select(2);button("read-travel-state").fire();await(()->!button("validate-trip").isDisabled(),()->{
   button("validate-trip").fire();await(()->!button("read-travel-state").isDisabled(),()->{
    check(text("travel-result").contains("Thành công"),"Independent metro pass begins today");
    Node stationPane=roles().getSelectionModel().getSelectedItem().getContent();check(stationPane.lookup("#travel-date")==null&&stationPane.lookup("#recover-travel")==null,"Station has no transaction options or editable date");
    check(text("travel-state").contains("100.000"),"Current passes preserve the wallet balance");check(fixture.intents.values().stream().filter(i->i.get("kind").equals("TRIP")).allMatch(i->day.toString().equals(i.get("date"))),"Station trips always use today");
    check(fixture.source.get().verifications==verifiedBeforeStations,"Stations never request or present PIN");check(fixture.wireInstructions.containsAll(Set.of(0x7A,0x7B,0x7D,0x7E)),"T=0-safe calendar commands");finish();
   });
  });
 }catch(Throwable error){fail(error);}}
 @Override void finish(){finished=true;fixture.close();stage.close();javafx.application.Platform.exit();System.out.println("PASS: one package per purchase, independent B01/M01, combined and single advance bookings, dates before payment, full overview, insufficient, one user PIN and station time checks.");}
 public static void main(String[] args){launch(args);}
}
