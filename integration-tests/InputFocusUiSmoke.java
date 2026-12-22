import javafx.application.*;
import javafx.animation.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.stage.Stage;
import javafx.util.Duration;
import java.nio.file.*;
import java.net.*;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;
import javax.smartcardio.*;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.card.transport.CardTransport;
import vn.transport.desktop.ui.TransportApp;

/** Actual customer application, repeated status/context/discovery using isolated fixtures. */
public class InputFocusUiSmoke extends Application {
 private final AtomicInteger discoveries=new AtomicInteger();
 private final ExecutorService web=Executors.newSingleThreadExecutor();
 private volatile boolean finished;
 private TransportApp app;private Stage stage;private TextInputControl input;private Timeline typing;private boolean watching;private int ticks;private String expected="";
 private CustomerUiFixture fixture;
 @Override public void init()throws Exception{fixture=new CustomerUiFixture("customer-focus");app=fixture.app;}
 @Override public void start(Stage stage){this.stage=stage;app.start(stage);await(()->!((TextInputControl)stage.getScene().lookup("#card-pin")).isDisabled(),()->{
  ((TextInputControl)stage.getScene().lookup("#card-pin")).setText("123456");button("start-customer-session").fire();
  await(()->stage.getScene().lookup("#counter-menu").isVisible(),()->{button("counter-information").fire();await(()->((TextInputControl)stage.getScene().lookup("#edit-name")).getText().equals("Nguyễn Văn An")&&!button("read-full-profile").isDisabled(),this::typeContinuously,System.nanoTime()+TimeUnit.SECONDS.toNanos(10));},System.nanoTime()+TimeUnit.SECONDS.toNanos(10));
 },System.nanoTime()+TimeUnit.SECONDS.toNanos(10));} private Button button(String id){return (Button)stage.getScene().lookup("#"+id);}
 private void await(BooleanSupplier condition,Runnable next,long deadline){
  try{if(condition.getAsBoolean()){next.run();return;}if(System.nanoTime()>deadline)throw new AssertionError("UI timeout");
   var pause=new PauseTransition(Duration.millis(40));pause.setOnFinished(e->await(condition,next,deadline));pause.play();
  }catch(Throwable error){fail(error);}
 }
 private void typeContinuously(){
  try{
   ((TitledPane)stage.getScene().lookup("#edit-profile-section")).setExpanded(true);
   input=(TextInputControl)stage.getScene().lookup("#edit-name");input.clear();input.requestFocus();
   await(()->stage.getScene().getFocusOwner()==input,()->{
    watching=true;
    input.disabledProperty().addListener((o,a,disabled)->{if(watching&&disabled)fail(new AssertionError("Background task disabled the focused input"));});
    stage.getScene().focusOwnerProperty().addListener((o,a,owner)->{if(watching&&owner!=input)fail(new AssertionError("Background task moved input focus"));});
    var status=(Label)stage.getScene().lookup("#web-connection-status");String address=status.getTooltip().getText().substring("Dịch vụ web: ".length());
    web.execute(()->{
     try{var http=HttpClient.newHttpClient();while(!finished){var response=http.send(HttpRequest.newBuilder(URI.create(address+"/bridge/status")).header("Origin","http://127.0.0.1:4200").GET().build(),HttpResponse.BodyHandlers.ofString());if(response.statusCode()!=200)throw new AssertionError("Discovery failed");discoveries.incrementAndGet();Thread.sleep(300);}}
     catch(Throwable error){if(!finished)Platform.runLater(()->fail(error));}
    });
    typing=new Timeline(new KeyFrame(Duration.millis(100),e->typeCharacter()));typing.setCycleCount(120);typing.setOnFinished(e->finish());typing.play();
   },System.nanoTime()+TimeUnit.SECONDS.toNanos(5));
  }catch(Throwable error){fail(error);}
 }
 private void typeCharacter(){try{
  if(stage.getScene().getFocusOwner()!=input||input.isDisabled())throw new AssertionError("Input lost focus");
  if(ticks==60)input.positionCaret(2);
  int position=input.getCaretPosition();String ch=String.valueOf((char)('a'+ticks%26));
  expected=expected.substring(0,position)+ch+expected.substring(position);
  stage.getScene().getFocusOwner().fireEvent(new KeyEvent(KeyEvent.KEY_TYPED,ch,ch,KeyCode.UNDEFINED,false,false,false,false));
  if(!input.getText().equals(expected)||input.getCaretPosition()!=position+1)throw new AssertionError("Lost text or caret movement");
  ticks++;
 }catch(Throwable error){fail(error);}}
 private void finish(){try{
  if(fixture.polls.get()<3||fixture.contexts.get()<2||discoveries.get()<3||ticks!=120)throw new AssertionError("Need repeated polling and discovery");
  watching=false;finished=true;fixture.close();web.shutdownNow();stage.close();Platform.exit();
  System.out.println("PASS: 120 typed characters and caret preserved across "+fixture.polls.get()+" status reads and "+discoveries.get()+" web discoveries.");
 }catch(Throwable error){fail(error);}}
 private void fail(Throwable error){if(finished)return;watching=false;finished=true;error.printStackTrace();if(typing!=null)typing.stop();web.shutdownNow();if(fixture!=null)fixture.close();Platform.exit();System.exit(1);}
 public static void main(String[] args){launch(args);}
}
