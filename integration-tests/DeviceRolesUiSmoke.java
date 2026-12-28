import javafx.application.*;
import javafx.animation.PauseTransition;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javafx.util.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.nio.file.Path;

/** Three independent device sessions, real source applet, no live backend or PC/SC. */
public class DeviceRolesUiSmoke extends Application {
 CustomerUiFixture fixture;Stage stage;boolean finished;
 public void init()throws Exception{fixture=new CustomerUiFixture("customer-roles");}
 public void start(Stage stage){this.stage=stage;fixture.app.start(stage);await(()->fixture.contexts.get()>=3&&!field("card-pin").isDisabled(),this::bus);}
 TabPane roles(){return (TabPane)stage.getScene().lookup("#role-tabs");}
 Node lookup(String id){stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();Node content=roles().getSelectionModel().getSelectedItem().getContent();Node local=content.lookup("#"+id);return local==null?stage.getScene().lookup("#"+id):local;}
 TextInputControl field(String id){return (TextInputControl)lookup(id);}
 Button button(String id){return (Button)lookup(id);}
 Label label(String id){ServiceCounterUiSmoke.revealMoneyFor(id,this::lookup);return (Label)lookup(id);}
 void check(boolean value,String text){if(!value)throw new AssertionError(text);}
 void nav(){check(roles().isVisible()&&roles().getTabs().size()==3&&roles().getTabs().stream().noneMatch(Tab::isDisabled),"Three tabs always available");}
 void stationLayout(){Node content=roles().getSelectionModel().getSelectedItem().getContent();check(content.lookup("#travel-date")==null&&content.lookup("#recover-travel")==null,"Stations contain no date picker or transaction recovery controls");check(content.lookupAll(".titled-pane").stream().noneMatch(n->n instanceof TitledPane p&&p.getText().equals("Tùy chọn giao dịch")),"Stations contain no transaction options section");}
 void bus(){try{
  nav();check(!lookup("counter-tabs").isVisible(),"Counter requires PIN");roles().getSelectionModel().select(1);
  check(!lookup("counter-access").isManaged()&&!field("travel-pin").getParent().isManaged(),"No PIN form at station");stationLayout();
  await(()->!button("read-travel-state").isDisabled(),()->{button("read-travel-state").fire();await(()->!button("validate-trip").isDisabled(),()->{
   check(fixture.source.get().verifications==0,"Bus read must not VERIFY PIN");button("validate-trip").fire();
   await(()->button("confirm-wallet-fallback").isVisible()&&!button("confirm-wallet-fallback").isDisabled(),()->{
    walletNotice("xe buýt");
    check(fixture.stationTrips.get()==1&&label("travel-state").getText().contains("0 đ"),"No implicit wallet debit");
    button("confirm-wallet-fallback").fire();await(()->!button("read-travel-state").isDisabled(),()->{
     check(fixture.stationTrips.get()==2&&label("travel-result").getText().contains("Số dư không đủ"),"Wallet consent is a separate trip");metro();
    });
   });
  });});
 }catch(Throwable error){fail(error);}}
 void metro(){try{
  roles().getSelectionModel().select(2);await(()->!button("read-travel-state").isDisabled(),()->{
   stationLayout();
   button("read-travel-state").fire();await(()->!button("validate-trip").isDisabled(),()->{
    button("validate-trip").fire();await(()->!button("read-travel-state").isDisabled(),()->{
     check(fixture.source.get().verifications==0&&fixture.stationTrips.get()==3,"Both stations work without PIN");
     walletNotice("tàu điện");
     check(fixture.intents.values().stream().filter(i->i.get("kind").equals("TRIP")).allMatch(i->((Number)i.get("route")).intValue()==(i.get("terminalId").equals("BUS-FIXTURE")?1:2)),"Correct credential and route per station");
     snapshot();swapCard();
    });
   });
  });
 }catch(Throwable error){fail(error);}}
 void walletNotice(String transport){Label notice=label("travel-result");check(notice.getText().equals("Vé tháng "+transport+" chưa được đăng ký. Thanh toán bằng tiền trong ví."),"Unregistered pass identifies the station type and offers wallet payment");check(notice.getPseudoClassStates().contains(javafx.css.PseudoClass.getPseudoClass("notice-info"))&&!notice.getPseudoClassStates().contains(javafx.css.PseudoClass.getPseudoClass("notice-error")),"Wallet payment prompt uses blue informational styling");}
 void snapshot(){try{var image=stage.getScene().snapshot(null);var out=new BufferedImage((int)image.getWidth(),(int)image.getHeight(),BufferedImage.TYPE_INT_ARGB);for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,image.getPixelReader().getArgb(x,y));ImageIO.write(out,"png",Path.of("integration-tests/target/station-no-pin.png").toFile());}catch(Exception error){throw new RuntimeException(error);}}
 void swapCard(){try{
  int polls=fixture.polls.get();await(()->fixture.polls.get()>polls,()->{try{fixture.swap("b".repeat(32),"Khách tiếp theo");await(()->button("validate-trip").isDisabled(),()->{
   check(fixture.source.get().verifications==0,"New card never receives old PIN");removeCard();
  });}catch(Throwable error){fail(error);}});
 }catch(Throwable error){fail(error);}}
 void removeCard(){fixture.present=false;await(()->button("read-travel-state").isDisabled(),()->{
  Label feedback=label("customer-message");check(feedback.isVisible()&&feedback.getFont().getSize()>=16,"Card removal has a prominent notice");
  check(feedback.localToScene(feedback.getBoundsInLocal()).getMaxY()<=roles().localToScene(roles().getBoundsInLocal()).getMinY(),"Connection notice is above the active workspace");
  fixture.present=true;await(()->!button("read-travel-state").isDisabled(),this::counter);
 });}
 void counter(){try{
  roles().getSelectionModel().select(0);await(()->!field("card-pin").isDisabled(),()->{
   field("card-pin").setText("123456");button("start-customer-session").fire();await(()->lookup("counter-menu").isVisible(),()->{
    roles().getSelectionModel().select(1);roles().getSelectionModel().select(0);
    check(lookup("counter-menu").isVisible()&&field("card-pin").getText().isEmpty(),"Switching tabs keeps the same card's counter menu");
    fixture.role="TRAM_XE_BUYT";await(()->!lookup("counter-menu").isVisible()&&field("card-pin").isDisabled(),this::revoke);
   });
  });
 }catch(Throwable error){fail(error);}}
 void revoke(){fixture.enabled=false;roles().getSelectionModel().select(2);await(()->button("read-travel-state").isDisabled(),()->{
  nav();check(fixture.logins.get()==0,"No staff login");finished=true;fixture.close();stage.close();Platform.exit();
  System.out.println("PASS: three visible tabs, bus/metro read and trip without any PIN, explicit wallet consent, correct credentials/routes, swap/removal/reconnect, counter PIN menu survives tab switching, role change/revocation.");
 });}
 void await(BooleanSupplier condition,Runnable next){await(condition,next,System.nanoTime()+TimeUnit.SECONDS.toNanos(18));}
 void await(BooleanSupplier condition,Runnable next,long deadline){try{if(condition.getAsBoolean()){next.run();return;}if(System.nanoTime()>deadline)throw new AssertionError("Device role/card timeout");var pause=new PauseTransition(Duration.millis(70));pause.setOnFinished(e->await(condition,next,deadline));pause.play();}catch(Throwable error){fail(error);}}
 void fail(Throwable error){if(finished)return;finished=true;error.printStackTrace();fixture.close();Platform.exit();System.exit(1);}
 public static void main(String[] args){launch(args);}
}
