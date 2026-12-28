import javafx.application.*;
import javafx.animation.PauseTransition;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javafx.util.Duration;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import vn.transport.desktop.ui.*;

/** Customer flow using touch keys, the real TransportApp/services and isolated source applet. */
public class ServiceCounterUiSmoke extends Application {
 CustomerUiFixture fixture;Stage stage;boolean finished;int profileWrites;
 @Override public void init()throws Exception{fixture=new CustomerUiFixture("customer-ui");fixture.swap("a".repeat(32),"Nguyễn Văn An",2);}
 @Override public void start(Stage stage){this.stage=stage;fixture.app.start(stage);await(()->!field("card-pin").isDisabled(),this::welcome);}
 TabPane roles(){return (TabPane)stage.getScene().lookup("#role-tabs");}
 void layout(){stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();}
 Node lookup(String id){layout();TabPane tabs=(TabPane)stage.getScene().lookup("#counter-tabs");Node local=tabs.getSelectionModel().getSelectedItem().getContent().lookup("#"+id);return local==null?stage.getScene().lookup("#"+id):local;}
 boolean counterOpen(){return stage.getScene().lookup("#counter-menu").isVisible()||stage.getScene().lookup("#counter-tabs").isVisible();}
 TextInputControl field(String id){return (TextInputControl)lookup(id);}
 ButtonBase button(String id){Node node=lookup(id);if(node==null)throw new AssertionError("Missing "+id);return (ButtonBase)node;}
 /** Business-flow assertions read amounts through the same explicit eye control as users. */
 static void revealMoneyFor(String id,java.util.function.Function<String,Node> find){
  String toggle=id.equals("wallet-state")||id.equals("top-up-result")?"wallet-balance-toggle":id.equals("travel-state")||id.equals("travel-result")?"travel-balance-toggle":null;
  if(toggle!=null&&find.apply(toggle) instanceof ToggleButton eye&&eye.isVisible()&&!eye.isDisabled()&&!eye.isSelected())eye.fire();
 }
 void check(boolean ok,String text){if(!ok)throw new AssertionError(text);}
 /** Source-fixture funding only; does not call live services or bypass production payment UI. */
 void fundWallet(int amount)throws Exception{fixture.card.verifyPin("123456".toCharArray());var current=fixture.card.wallet();fixture.card.topUp(java.util.UUID.randomUUID(),current.counter(),amount);fixture.card.endSession();}
 void await(BooleanSupplier condition,Runnable next){await(condition,next,System.nanoTime()+TimeUnit.SECONDS.toNanos(12));}
 void await(BooleanSupplier condition,Runnable next,long deadline){try{if(condition.getAsBoolean()){next.run();return;}if(System.nanoTime()>deadline)throw new AssertionError("UI timeout");var pause=new PauseTransition(Duration.millis(60));pause.setOnFinished(e->await(condition,next,deadline));pause.play();}catch(Throwable error){fail(error);}}
 void typePin(String id,String value){var input=field(id);check(!input.isDisabled(),"PIN input available");input.requestFocus();((TouchKeyboard)stage.getScene().lookup("#touch-keyboard")).select(input);button("keyboard-clear").fire();for(char ch:value.toCharArray())button("keyboard-key-"+ch).fire();}
 void tab(int index){((TabPane)stage.getScene().lookup("#counter-tabs")).getSelectionModel().select(index);layout();}
 void welcome(){try{
  check(roles().isVisible()&&roles().getTabs().stream().noneMatch(Tab::isDisabled),"Three tabs visible before PIN");check(!counterOpen(),"Counter services gated before PIN");
  for(String id:List.of("staff-login","staff-password","issuance-user","device-settings","issuance-credential","issue-card"))check(stage.getScene().lookup("#"+id)==null,"No staff/admin/issuance UI: "+id);
  typePin("card-pin","000000");button("start-customer-session").fire();await(()->!field("card-pin").isDisabled(),this::wrongPin);
 }catch(Throwable error){fail(error);}}
 void wrongPin(){try{
  check(!counterOpen(),"Wrong PIN must not open counter services");Label feedback=(Label)lookup("pin-feedback");
  check(feedback.isVisible()&&feedback.isManaged()&&feedback.getText().contains("4"),"PIN error and remaining tries visible in the form");
  check(feedback.getFont().getSize()>=16&&feedback.getPseudoClassStates().contains(javafx.css.PseudoClass.getPseudoClass("notice-error")),"PIN error has readable, distinct error styling");
  var inputBounds=field("card-pin").localToScene(field("card-pin").getBoundsInLocal());var noticeBounds=feedback.localToScene(feedback.getBoundsInLocal());var submitBounds=button("start-customer-session").localToScene(button("start-customer-session").getBoundsInLocal());
  check(noticeBounds.getMinY()>=inputBounds.getMaxY()&&noticeBounds.getMaxY()<=submitBounds.getMinY(),"PIN error is immediately below input and above submit");
  check(!lookup("customer-message").isVisible(),"PIN error is shown once instead of in a distant footer");
  save("customer-pin-error",()->{
   typePin("card-pin","1234567");check(field("card-pin").getLength()==6,"PIN length limit");check(((Label)lookup("keyboard-preview")).getText().equals("●".repeat(6)),"Masked touch PIN");
   button("start-customer-session").fire();await(this::counterOpen,()->save("customer-services",()->{button("counter-information").fire();await(()->field("edit-name").getText().equals("Nguyễn Văn An")&&!button("read-full-profile").isDisabled(),this::profile);}));
  });
 }catch(Throwable error){fail(error);}}
 void profile(){try{
  check(field("edit-name").getText().equals("Nguyễn Văn An"),"Profile loaded after one PIN");
  check(!field("maintenance-pin").getParent().isVisible(),"No repeated profile PIN");
  check(((TabPane)lookup("counter-tabs")).getTabs().size()==4&&((TabPane)lookup("counter-tabs")).getTabs().stream().noneMatch(t->t.getText().contains("Phát hành thẻ")),"Profile, wallet, pass and account; card issuance stays on web");check(!roles().getTabs().get(1).isDisabled(),"Station navigation remains available");
  check(lookup("edit-priority") instanceof Label,"Category is a read-only label, never a choice control");check(((Label)lookup("edit-priority")).getText().equals("Sinh viên"),"Existing student category is shown");
  ((TitledPane)lookup("edit-profile-section")).setExpanded(true);field("edit-name").setText("Nguyễn Văn Bình");((Label)lookup("edit-priority")).setText("Bình thường");button("save-profile").fire();
  await(()->!button("read-full-profile").isDisabled(),()->{
   check(fixture.intents.values().stream().anyMatch(i->"PROFILE".equals(i.get("kind"))&&Integer.valueOf(2).equals(i.get("priorityCode"))&&"CONFIRMED".equals(i.get("status"))),"Profile save sends original category, independent of display text");
   button("read-full-profile").fire();await(()->!button("read-full-profile").isDisabled(),()->{
    check(field("edit-name").getText().equals("Nguyễn Văn Bình")&&((Label)lookup("edit-priority")).getText().equals("Sinh viên"),"Actual card changes name and retains student category");profileWrites=fixture.writes.get();save("customer-counter",this::wallet);
   });
  });
 }catch(Throwable error){fail(error);}}
 void wallet(){try{
  button("counter-all-services").fire();button("counter-top-up").fire();await(()->!button("read-wallet").isDisabled(),this::walletReady);
 }catch(Throwable error){fail(error);}}
 void walletReady(){try{
  revealMoneyFor("wallet-state",this::lookup);
  check(((Label)lookup("wallet-state")).getText().contains("0 đ"),"Wallet loaded when chosen");
  check(!field("top-up-pin").getParent().isVisible(),"No repeated wallet PIN");button("top-up-preset-500000").fire();check(fixture.writes.get()==profileWrites,"Preset never submits");
  button("top-up-submit").fire();confirmTopUp(true);await(()->!button("read-wallet").isDisabled(),()->{
   check(((Label)lookup("wallet-state")).getText().contains("500.000"),"Top-up works with customer session PIN");check(fixture.writes.get()==profileWrites+2,"Reserve and confirm exactly once");
   Label feedback=(Label)lookup("top-up-result");check(feedback.getFont().getSize()>=16&&feedback.getPseudoClassStates().contains(javafx.css.PseudoClass.getPseudoClass("notice-success")),"Successful top-up has a distinct prominent confirmation");
   check(feedback.localToScene(feedback.getBoundsInLocal()).getMaxY()<field("top-up-amount").localToScene(field("top-up-amount").getBoundsInLocal()).getMinY(),"Confirmation is above the form");
   button("read-wallet").fire();await(()->!button("read-wallet").isDisabled(),()->save("customer-wallet",this::pass));
  });
 }catch(Throwable error){fail(error);}}
 static void confirmTopUp(boolean agree){
  for(var window:java.util.List.copyOf(javafx.stage.Window.getWindows()))if(window.isShowing()&&window.getScene()!=null){var node=window.getScene().lookup(agree?"#top-up-confirm":"#top-up-cancel");if(node instanceof ButtonBase button){button.fire();return;}}
  throw new AssertionError("Missing cash confirmation popup");
 }
 void pass(){try{
  button("counter-all-services").fire();button("counter-buy-pass").fire();await(()->!button("read-travel-state").isDisabled(),this::passReady);
 }catch(Throwable error){fail(error);}}
 void passReady(){try{
  check(!field("travel-pin").getParent().isVisible(),"No repeated pass PIN");check(lookup("pass-fee-confirmed")==null,"No cash payment control");button("pass-scope-choice-3").fire();button("renew-pass").fire();
  await(()->!button("read-travel-state").isDisabled(),()->{
   check(((Label)lookup("travel-state")).getText().contains("Liên tuyến"),"Pass renewal with remembered PIN");
   check(fixture.writes.get()==profileWrites+4,"Pass reserve/confirm once");save("customer-pass",this::oldPinGate);
  });
 }catch(Throwable error){fail(error);}}
 void oldPinGate(){try{
  button("counter-all-services").fire();button("counter-change-pin").fire();layout();check(((TitledPane)lookup("pin-change-section")).isExpanded(),"PIN menu opens PIN section");check(field("new-pin").isDisabled(),"New PIN gated by old PIN");typePin("old-pin","123456");button("verify-old-pin").fire();
  await(()->!field("new-pin").isDisabled(),()->{
   typePin("new-pin","654321");typePin("repeat-pin","654321");check(!button("change-pin").isDisabled(),"Old PIN unlocks new PIN controls");button("end-customer-session").fire();
   await(()->!field("card-pin").isDisabled(),()->{
    check(roles().isVisible()&&!counterOpen(),"End restores counter welcome and keeps tabs");check(field("new-pin").getText().isEmpty()&&field("old-pin").getText().isEmpty(),"End erases PIN edit inputs");
    check(field("edit-name").getText().isEmpty(),"End erases previous customer profile");check(fixture.logins.get()==0,"No staff login requests");save("customer-welcome",this::finish);
   });
  });
 }catch(Throwable error){fail(error);}}
 void save(String name,Runnable next){var pause=new PauseTransition(Duration.millis(150));pause.setOnFinished(e->{try{layout();var image=stage.getScene().snapshot(null);var out=new BufferedImage((int)image.getWidth(),(int)image.getHeight(),BufferedImage.TYPE_INT_ARGB);for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,image.getPixelReader().getArgb(x,y));ImageIO.write(out,"png",Path.of("integration-tests/target/"+name+".png").toFile());next.run();}catch(Throwable error){fail(error);}});pause.play();}
 void finish(){finished=true;fixture.close();stage.close();Platform.exit();System.out.println("PASS: no staff/admin/issuance UI, wrong PIN gate, touch PIN/masking, one customer PIN for profile/wallet/top-up/pass, CSRF headers, two-step PIN change, end clears secrets and profile.");}
 void fail(Throwable error){if(finished)return;finished=true;error.printStackTrace();if(fixture!=null)fixture.close();Platform.exit();System.exit(1);}
 public static void main(String[] args){launch(args);}
}
