import javafx.application.*;
import javafx.animation.PauseTransition;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javafx.util.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** P5 real JavaFX controls with an isolated source card and injected protected-read error. */
public final class EncryptedStorageUiSmoke extends Application {
 CustomerUiFixture fixture;Stage stage;boolean finished;
 public void init()throws Exception{fixture=new CustomerUiFixture("encrypted-storage-ui");}
 public void start(Stage stage){this.stage=stage;fixture.app.start(stage);await(()->!field("card-pin").isDisabled(),()->{
  try{check(label("card-status").getText().contains("mã hóa"),"Encrypted-card status visible");field("card-pin").setText("123456");button("start-customer-session").fire();await(()->stage.getScene().lookup("#counter-menu").isVisible(),this::failRead);}catch(Throwable failure){fail(failure);}
 });}
 TextInputControl field(String id){return (TextInputControl)stage.getScene().lookup("#"+id);}
 Label label(String id){return (Label)stage.getScene().lookup("#"+id);}
 ButtonBase button(String id){return (ButtonBase)stage.getScene().lookup("#"+id);}
 void check(boolean value,String message){if(!value)throw new AssertionError(message);}
 void failRead(){try{
  fixture.encryptedReadError=0x6984;button("counter-top-up").fire();await(()->stage.getScene().lookup("#customer-welcome").isVisible()&&(label("pin-feedback").getText()+label("customer-message").getText()).contains("Dữ liệu mã hóa"),()->{
   try{check(fixture.encryptedErrorReads.get()==1,"No protected-read retry");check(fixture.topUpCommands.get()==0,"No financial write");check(field("card-pin").getText().isEmpty(),"PIN field cleared");check(!field("card-pin").getPseudoClassStates().contains(javafx.css.PseudoClass.getPseudoClass("input-error")),"Storage error is not shown as wrong PIN");finished=true;fixture.close();stage.close();Platform.exit();System.out.println("PASS P5 JavaFX: encrypted status visible; protected-data error shown, customer views cleared, no read retry/write or wrong-PIN styling, PIN field cleared.");}catch(Throwable error){fail(error);}
  });
 }catch(Throwable error){fail(error);}}
 void await(BooleanSupplier test,Runnable next){await(test,next,System.nanoTime()+TimeUnit.SECONDS.toNanos(20));}
 void await(BooleanSupplier test,Runnable next,long deadline){try{stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();if(test.getAsBoolean()){next.run();return;}if(System.nanoTime()>deadline)throw new AssertionError("P5 JavaFX timeout");var pause=new PauseTransition(Duration.millis(80));pause.setOnFinished(event->await(test,next,deadline));pause.play();}catch(Throwable error){fail(error);}}
 void fail(Throwable error){if(finished)return;finished=true;error.printStackTrace();fixture.close();Platform.exit();System.exit(1);}
 public static void main(String[] args){launch(args);}
}
