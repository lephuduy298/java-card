import javafx.application.*;
import javafx.animation.PauseTransition;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.robot.Robot;
import javafx.stage.Stage;
import javafx.util.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.nio.file.Path;

/** Real pointer/keyboard login at laptop size, followed by device and card refreshes. */
public class CounterLoginUiSmoke extends Application {
 CustomerUiFixture fixture;Stage stage;boolean finished;Robot robot;String phase="login";
 public void init()throws Exception{fixture=new CustomerUiFixture("counter-login");}
 public void start(Stage stage){this.stage=stage;fixture.rejectProfileRead=true;fixture.app.start(stage);stage.setWidth(1214);stage.setHeight(742);stage.toFront();robot=new Robot();
  ((TabPane)find("role-tabs")).getSelectionModel().selectedItemProperty().addListener((o,a,b)->System.out.println("Selected role: "+(b==null?"none":b.getText())));
  await(()->!find("card-pin").isDisabled(),this::enterPin);
 }
 Node find(String id){stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();TabPane tabs=(TabPane)stage.getScene().lookup("#counter-tabs");Node local=tabs.getSelectionModel().getSelectedItem().getContent().lookup("#"+id);return local==null?stage.getScene().lookup("#"+id):local;}
 void click(String id){Node node=find(id);Bounds bounds=node.localToScreen(node.getBoundsInLocal());robot.mouseMove(bounds.getCenterX(),bounds.getCenterY());robot.mouseClick(MouseButton.PRIMARY);}
 void enterPin(){try{stage.requestFocus();click("card-pin");phase="pin-focus";await(()->stage.isFocused()&&find("card-pin").isFocused(),()->{
  phase="pin-typing";
  // Numeric keypad keys avoid number-row remapping by the Windows input language.
  for(KeyCode key:new KeyCode[]{KeyCode.NUMPAD1,KeyCode.NUMPAD2,KeyCode.NUMPAD3,KeyCode.NUMPAD4,KeyCode.NUMPAD5,KeyCode.NUMPAD6})robot.keyType(key);
  await(()->((PasswordField)find("card-pin")).getLength()==6,()->{click("start-customer-session");await(()->find("counter-menu").isVisible(),this::compactControls);});
 });}catch(Throwable error){fail(error);}}
 boolean shown(Node node){for(Node current=node;current!=null;current=current.getParent())if(!current.isVisible())return false;return true;}
 void compactControls(){try{
  phase="compact-controls";if(find("reader-options").isManaged()||shown(find("touch-keyboard")))throw new AssertionError("Reader options and touch keyboard must be collapsed initially");
  click("toggle-reader-options");await(()->find("reader-options").isManaged(),()->{click("toggle-reader-options");await(()->!find("reader-options").isManaged(),()->{
   click("toggle-keyboard");await(()->shown(find("touch-keyboard")),()->{click("toggle-keyboard");await(()->!shown(find("touch-keyboard")),this::verify);});
  });});
 }catch(Throwable error){fail(error);}}
 void verify(){try{
  phase="information";snapshot("counter-service-menu");
  if(((TabPane)find("role-tabs")).getSelectionModel().getSelectedIndex()!=0)throw new AssertionError("Login changed selected role");
  if(fixture.profileReads.get()!=0||fixture.source.get().verifications!=1)throw new AssertionError("Service menu must need only PIN authentication, no profile/photo/wallet reads");
  for(String id:new String[]{"counter-information","counter-top-up","counter-buy-pass","counter-change-pin"})if(!find(id).isVisible()||find(id).isDisabled())throw new AssertionError("Missing available service: "+id);
  click("counter-change-pin");await(()->((TitledPane)find("pin-change-section")).isExpanded(),()->{
   if(!find("new-pin").isDisabled()||fixture.profileReads.get()!=0)throw new AssertionError("PIN change must open directly without profile reads or unlocking the old-PIN gate");
   click("counter-all-services");await(()->find("counter-menu").isVisible(),()->{fixture.rejectProfileRead=false;click("counter-information");await(()->find("counter-tabs").isVisible()&&!find("read-full-profile").isDisabled()&&((TextInputControl)find("edit-name")).getText().equals("Nguyễn Văn An"),this::wallet);});
  });
 }catch(Throwable error){fail(error);}}
 void wallet(){try{phase="wallet";click("counter-all-services");await(()->find("counter-menu").isVisible(),()->{click("counter-top-up");await(()->!find("read-wallet").isDisabled()&&((Label)find("wallet-state")).getText().contains("***"),()->{ServiceCounterUiSmoke.revealMoneyFor("wallet-state",this::find);if(!((Label)find("wallet-state")).getText().contains("0 đ"))throw new AssertionError("Eye must reveal actual wallet");pass();});});}catch(Throwable error){fail(error);}}
 void pass(){try{phase="pass";click("counter-all-services");await(()->find("counter-menu").isVisible(),()->{click("counter-buy-pass");await(()->!find("read-travel-state").isDisabled()&&((Label)find("travel-state")).getText().contains("Chưa đăng ký"),this::pinChange);});}catch(Throwable error){fail(error);}}
 void pinChange(){try{phase="pin-change";click("counter-all-services");await(()->find("counter-menu").isVisible(),()->{click("counter-change-pin");await(()->((TitledPane)find("pin-change-section")).isExpanded(),()->{
  if(!find("new-pin").isDisabled())throw new AssertionError("Old PIN gate must remain");click("counter-all-services");await(()->find("counter-menu").isVisible(),this::switchTabs);
 });});}catch(Throwable error){fail(error);}}
 void switchTabs(){try{
  phase="tabs-and-refresh";
  var roles=(TabPane)find("role-tabs");roles.getSelectionModel().select(1);if(find("counter-access").isManaged())throw new AssertionError("Stations must not show counter PIN");roles.getSelectionModel().select(0);
  if(!find("counter-menu").isVisible())throw new AssertionError("Tab switching must retain authenticated menu for the same card");
  var pause=new PauseTransition(Duration.seconds(12));pause.setOnFinished(e->{try{
   if(!find("counter-menu").isVisible())throw new AssertionError("Successful PIN login lost its menu after background refresh");
   if(((TabPane)find("counter-tabs")).getTabs().size()!=3)throw new AssertionError("Missing counter services");
   snapshot("counter-service-menu");
   finished=true;fixture.close();stage.close();Platform.exit();System.out.println("PASS: mouse/keyboard PIN login at 1214x742 immediately opens all four services without reading optional data; all menu actions load their service; PIN change gate, tab switching and background refresh preserve the menu.");
  }catch(Throwable error){fail(error);}});pause.play();
 }catch(Throwable error){fail(error);}}
 void await(BooleanSupplier condition,Runnable next){await(condition,next,System.nanoTime()+TimeUnit.SECONDS.toNanos(15));}
 void await(BooleanSupplier condition,Runnable next,long deadline){try{if(condition.getAsBoolean()){next.run();return;}if(System.nanoTime()>deadline)throw new AssertionError("Counter login timeout: "+phase);var pause=new PauseTransition(Duration.millis(70));pause.setOnFinished(e->await(condition,next,deadline));pause.play();}catch(Throwable error){fail(error);}}
 void snapshot(String name)throws Exception{var image=stage.getScene().snapshot(null);var out=new BufferedImage((int)image.getWidth(),(int)image.getHeight(),BufferedImage.TYPE_INT_ARGB);for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,image.getPixelReader().getArgb(x,y));ImageIO.write(out,"png",Path.of("integration-tests/target/"+name+".png").toFile());}
 void fail(Throwable error){if(finished)return;finished=true;try{snapshot("counter-menu-failure");}catch(Exception ignored){}error.printStackTrace();fixture.close();Platform.exit();System.exit(1);}
 public static void main(String[] args){launch(args);}
}
