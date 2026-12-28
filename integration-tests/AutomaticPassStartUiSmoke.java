import javafx.scene.control.*;
import javafx.stage.Stage;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import vn.transport.desktop.model.PassPeriod;

/** Actual JavaFX/service/applet flow with automatic current and following periods. */
public final class AutomaticPassStartUiSmoke extends ServiceCounterUiSmoke {
 final LocalDate day=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));final DateTimeFormatter format=DateTimeFormatter.ofPattern("dd/MM/uuuu");
 @Override public void init()throws Exception{fixture=new CustomerUiFixture("automatic-pass-start");fixture.t0Only=true;fixture.card.verifyPin("123456".toCharArray());fixture.card.topUp(UUID.randomUUID(),0,1500000);fixture.card.endSession();}
 @Override public void start(Stage stage){this.stage=stage;fixture.app.start(stage);await(()->!field("card-pin").isDisabled(),()->{field("card-pin").setText("123456");button("start-customer-session").fire();await(this::counterOpen,()->{button("counter-buy-pass").fire();ready(this::register);});});}
 String text(String id){revealMoneyFor(id,this::lookup);return ((Label)lookup(id)).getText();}
 void ready(Runnable next){await(()->!button("read-travel-state").isDisabled(),next);}
 void choose(int product){button("pass-scope-choice-"+product).fire();}
 void period(int from,int to){String value=text("pass-booking-preview");check(value.contains(day.plusDays(from).format(format))&&value.contains(day.plusDays(to).format(format)),"Exact automatic period: "+value);var monthly=((TabPane)stage.getScene().lookup("#counter-tabs")).getSelectionModel().getSelectedItem().getContent();check(monthly.lookup("#pass-start-date")==null&&monthly.lookup("#travel-date")==null,"No date controls in monthly-pass screen");}
 void buy(Runnable next){button("renew-pass").fire();ready(next);}
 void register(){try{
  period(0,29);check(button("renew-pass").getText().equals("Đăng ký"),"New pass registers from today");buy(()->{check(text("travel-state").contains("1.300.000"),"First pass debit");period(30,59);check(button("renew-pass").getText().equals("Gia hạn"),"Existing pass renews");buy(this::independent);});
 }catch(Throwable error){fail(error);}}
 void independent(){try{
  check(text("travel-state").contains(day.plusDays(59).format(format)),"Renewal extends directly after previous end");choose(2);period(0,29);check(button("renew-pass").getText().equals("Đăng ký"),"Independent product begins today");buy(this::following);
 }catch(Throwable error){fail(error);}}
 void following(){try{
  choose(3);period(60,89);check(button("renew-pass").getText().equals("Đăng ký kỳ tiếp theo"),"Overlapping combined product follows the last paid period");buy(this::confirmed);
 }catch(Throwable error){fail(error);}}
 void confirmed(){try{
  check(text("travel-state").contains("350.000"),"Four purchases debit exact wallet fees");period(90,119);check(button("renew-pass").getText().equals("Gia hạn"),"Queued product renews after its queued end");
  fixture.card.verifyPin("123456".toCharArray());var passes=fixture.card.pass().periods();fixture.card.endSession();check(passes.containsAll(List.of(new PassPeriod(1,day,day.plusDays(59)),new PassPeriod(2,day,day.plusDays(29)),new PassPeriod(3,day.plusDays(60),day.plusDays(89)))),"Actual applet preserves current and future rights");
  check(fixture.intents.values().stream().allMatch(i->day.toString().equals(i.get("date"))&&i.get("requestedStart")==null),"New counter requests use today and automatic start");
  buy(()->{check(text("travel-result").equals("Số dư không đủ"),"Insufficient remains concise");check(!text("travel-state").contains(day.plusDays(119).format(format)),"Decline does not extend the automatic period");check(fixture.renewCommands.get()==5&&fixture.policies.get()==1,"One financial command per attempt, one PIN login");save("automatic-pass-period",this::finish);});
 }catch(Throwable error){fail(error);}}
 @Override void finish(){finished=true;fixture.close();stage.close();javafx.application.Platform.exit();System.out.println("PASS: no date pickers, new pass today, renewal and following period on previous end+1, independent routes today, read-only preview matches applet, wallet-only payment and no duplicate writes.");}
 public static void main(String[] args){launch(args);}
}
