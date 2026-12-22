import javafx.application.*;
import javafx.animation.PauseTransition;
import javafx.concurrent.Task;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javafx.util.Duration;
import java.net.*;
import java.net.http.*;
import java.util.concurrent.TimeUnit;

/** Blank cards are issued on the website; customer terminal never offers issuance controls. */
public class IssuanceUiSmoke extends Application {
 CustomerUiFixture fixture;Stage stage;long deadline;boolean finished;
 public void init()throws Exception{fixture=new CustomerUiFixture("unissued-ui",false);}
 public void start(Stage stage){this.stage=stage;fixture.app.start(stage);deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(12);await();}
 void check(boolean value,String text){if(!value)throw new AssertionError(text);}
 void await(){try{
  String status=((Label)stage.getScene().lookup("#card-status")).getText();
  if(!status.contains("Thẻ chưa phát hành")){if(System.nanoTime()>deadline)throw new AssertionError("Unissued card status timeout");var pause=new PauseTransition(Duration.millis(70));pause.setOnFinished(e->await());pause.play();return;}
  check(((PasswordField)stage.getScene().lookup("#card-pin")).isDisabled(),"Blank card cannot authenticate");
  check(!((TabPane)stage.getScene().lookup("#role-tabs")).isVisible(),"No service access before issuance");
  check(stage.getScene().lookup("#issue-card")==null&&stage.getScene().lookup("#staff-login")==null,"Issuance and staff login stay on website");
  check(fixture.source.get().initializations==0&&fixture.writes.get()==0,"Terminal cannot issue blank card");
  String base=((Label)stage.getScene().lookup("#web-connection-status")).getTooltip().getText().substring("Dịch vụ web: ".length());
  Task<Integer> discovery=new Task<>(){protected Integer call()throws Exception{return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(base+"/bridge/status")).header("Origin","http://127.0.0.1:4200").GET().build(),HttpResponse.BodyHandlers.discarding()).statusCode();}};
  discovery.setOnFailed(e->fail(discovery.getException()));discovery.setOnSucceeded(e->{try{check(discovery.getValue()==200,"Website can discover bridge for issuance");finished=true;fixture.close();stage.close();Platform.exit();System.out.println("PASS: blank card has no customer access or issuance form; website bridge remains available without JavaFX staff login.");}catch(Throwable error){fail(error);}});
  Thread worker=new Thread(discovery,"blank-card-web-discovery");worker.setDaemon(true);worker.start();
 }catch(Throwable error){fail(error);}}
 void fail(Throwable error){if(finished)return;finished=true;error.printStackTrace();fixture.close();Platform.exit();System.exit(1);}
 public static void main(String[] args){launch(args);}
}