import javafx.application.*;
import javafx.animation.PauseTransition;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javafx.util.Duration;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import vn.transport.desktop.card.client.CardClient;

/** Real first-use PIN flow with the source applet and an isolated backend fixture. */
public class FirstUsePinUiSmoke extends Application {
 CustomerUiFixture fixture;Stage stage;boolean finished;
 public void init()throws Exception{
  fixture=new CustomerUiFixture("first-use-pin");var source=new IssuanceEndToEnd.SourceCard();var card=new CardClient(source);card.connect("source-harness");
  card.initialize("a".repeat(32),UUID.randomUUID(),"TC2026000001","Nguyễn Văn An",LocalDate.of(2000,6,15),0,"111111".toCharArray());fixture.source.set(source);fixture.pinChangeRequired=true;
 }
 public void start(Stage stage){this.stage=stage;fixture.app.start(stage);await(()->!find("card-pin").isDisabled(),this::login);}
 Node find(String id){stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();return stage.getScene().lookup("#"+id);}
 TextInputControl field(String id){return (TextInputControl)find(id);}
 ButtonBase button(String id){return (ButtonBase)find(id);}
 void check(boolean condition,String text){if(!condition)throw new AssertionError(text);}
 void login(){field("card-pin").setText("111111");button("start-customer-session").fire();await(()->find("first-use-pin-change").isVisible()&&!field("first-new-pin").isDisabled(),this::required);}
 void required(){try{
  check(!find("counter-menu").isVisible()&&!find("counter-tabs").isVisible(),"No services before initial PIN is changed");
  field("first-new-pin").setText("111111");field("first-repeat-pin").setText("111111");button("first-change-pin").fire();
  check(((Label)find("first-pin-feedback")).getText().contains("khác"),"Default PIN cannot be retained");
  field("first-new-pin").setText("654321");field("first-repeat-pin").setText("654322");button("first-change-pin").fire();
  check(((Label)find("first-pin-feedback")).getText().contains("khớp"),"Both entries must match");check(fixture.writes.get()==0,"Invalid PINs never reserve or write");
  snapshot("first-use-pin-change");
  ((TabPane)find("role-tabs")).getSelectionModel().select(1);
  Node bus=find("bus-station-pane");((ButtonBase)bus.lookup("#read-travel-state")).fire();
  await(()->((Label)find("customer-message")).getText().contains("đổi PIN"),()->{
   check(fixture.stationReads.get()==0,"Station refuses unactivated card before its travel APDU");
   ((TabPane)find("role-tabs")).getSelectionModel().select(0);
   await(()->!field("card-pin").isDisabled(),()->{
    field("card-pin").setText("111111");button("start-customer-session").fire();
    await(()->find("first-use-pin-change").isVisible()&&!field("first-new-pin").isDisabled(),()->{
     field("first-new-pin").setText("654321");field("first-repeat-pin").setText("654321");fixture.present=false;
     await(()->!find("first-use-pin-change").isVisible(),this::removed);
    });
   });
  });
 }catch(Throwable error){fail(error);}}
 void removed(){try{
  check(field("first-new-pin").getText().isEmpty()&&field("first-repeat-pin").getText().isEmpty(),"Card removal clears new PIN inputs");
  check(fixture.pinChangeRequired,"Removal does not activate card");fixture.present=true;
  await(()->!field("card-pin").isDisabled(),()->{field("card-pin").setText("111111");button("start-customer-session").fire();await(()->find("first-use-pin-change").isVisible()&&!field("first-new-pin").isDisabled(),this::change);});
 }catch(Throwable error){fail(error);}}
 void change(){try{
  field("first-new-pin").setText("654321");field("first-repeat-pin").setText("654321");button("first-change-pin").fire();
  await(()->!fixture.pinChangeRequired&&!field("card-pin").isDisabled(),()->{
   check(!find("first-use-pin-change").isVisible()&&!find("counter-menu").isVisible(),"Successful change returns to PIN login");
   check(field("first-new-pin").getText().isEmpty()&&field("first-repeat-pin").getText().isEmpty(),"Successful change clears new PIN inputs");
   field("card-pin").setText("111111");button("start-customer-session").fire();await(()->!field("card-pin").isDisabled(),()->{
    check(!find("counter-menu").isVisible()&&((Label)find("pin-feedback")).getText().contains("PIN sai"),"Original default no longer works on the actual card");
    field("card-pin").setText("654321");button("start-customer-session").fire();await(()->find("counter-menu").isVisible(),this::activated);
   });
  });
 }catch(Throwable error){fail(error);}}
 void activated(){try{check(!find("first-use-pin-change").isVisible(),"PIN change not repeated after activation");try(var journal=new vn.transport.desktop.persistence.IssuanceJournal(fixture.dir.resolve("journal.sqlite"))){check(journal.pending()==null,"PIN confirmation is reconciled before services open");}snapshot("first-use-pin-services");finished=true;fixture.close();stage.close();Platform.exit();System.out.println("PASS: bootstrap 111111 opens only first-use change, default/mismatch refused before writes, station blocked, removal clears secrets, successful change rejects old PIN and opens services using new PIN with no pending PIN journal.");}catch(Throwable error){fail(error);}}
 void await(BooleanSupplier condition,Runnable next){await(condition,next,System.nanoTime()+TimeUnit.SECONDS.toNanos(15));}
 void await(BooleanSupplier condition,Runnable next,long deadline){try{if(condition.getAsBoolean()){next.run();return;}if(System.nanoTime()>deadline)throw new AssertionError("First-use PIN timeout");var pause=new PauseTransition(Duration.millis(70));pause.setOnFinished(e->await(condition,next,deadline));pause.play();}catch(Throwable error){fail(error);}}
 void snapshot(String name)throws Exception{var image=stage.getScene().snapshot(null);var out=new BufferedImage((int)image.getWidth(),(int)image.getHeight(),BufferedImage.TYPE_INT_ARGB);for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,image.getPixelReader().getArgb(x,y));ImageIO.write(out,"png",Path.of("integration-tests/target/"+name+".png").toFile());}
 void fail(Throwable error){if(finished)return;finished=true;error.printStackTrace();try{snapshot("first-use-pin-failure");}catch(Exception ignored){}fixture.close();Platform.exit();System.exit(1);}
 public static void main(String[] args){launch(args);}
}
