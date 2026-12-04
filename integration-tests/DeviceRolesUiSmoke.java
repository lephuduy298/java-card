import javafx.application.*;
import javafx.animation.PauseTransition;
import javafx.util.Duration;
import javafx.scene.control.*;
import javafx.stage.Stage;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import vn.transport.desktop.ui.TransportApp;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.model.ConnectionState;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Actual TransportApp role switching against test backend and a source-applet card. */
public class DeviceRolesUiSmoke extends Application {
 TransportApp app;CardClient card;Stage stage;Path quay,bus,metro,journal;
 public void init()throws Exception{
  quay=Path.of("integration-tests/target/issuance-e2e/terminal.properties");bus=TravelEndToEnd.station("E2E-ROLE-BUS","TRAM_XE_BUYT");metro=TravelEndToEnd.station("E2E-ROLE-METRO","TRAM_TAU_DIEN");
  journal=Path.of("integration-tests/target/device-roles-"+UUID.randomUUID()+".sqlite");card=new CardClient(new IssuanceEndToEnd.SourceCard());card.connect("source-harness");
  try(var j=new IssuanceJournal(journal)){new vn.transport.desktop.application.IssuanceService(card,IssuanceEndToEnd.login("http://127.0.0.1:8081",quay),j).issue("Vai trò UI",java.time.LocalDate.of(2000,1,1),0,"123456".toCharArray());}
  card.verifyPin("123456".toCharArray());app=new TransportApp(card,0,"http://127.0.0.1:8081",quay,journal);
 }
 public void start(Stage stage){this.stage=stage;app.start(stage);await(()->!button("staff-login").isDisabled(),()->login(quay,"QUAY_DICH_VU",()->{
  checkRole(0);if(card.state()==ConnectionState.AUTHENTICATED)throw new AssertionError("Login must end previous PIN session");field("card-pin").setText("654321");
  login(bus,"TRAM_XE_BUYT",()->{checkRole(1);if(!field("card-pin").getText().isEmpty())throw new AssertionError("PIN survived role switch");login(metro,"TRAM_TAU_DIEN",()->{checkRole(2);app.stop();stage.close();Platform.exit();System.out.println("PASS: actual TransportApp QUAY/BUS/METRO sessions restrict tabs, clear PIN and end card authentication.");});});
 }),System.nanoTime()+TimeUnit.SECONDS.toNanos(15));}
 TextInputControl field(String id){return (TextInputControl)stage.getScene().lookup("#"+id);}Button button(String id){return (Button)stage.getScene().lookup("#"+id);}
 void login(Path credential,String role,Runnable next){field("issuance-credential").setText(credential.toAbsolutePath().toString());field("staff-password").setText("Test-only-password-2026");button("staff-login").fire();await(()->!button("staff-login").isDisabled()&&((Label)stage.getScene().lookup("#device-session-status")).getText().contains(role),next,System.nanoTime()+TimeUnit.SECONDS.toNanos(15));}
 void checkRole(int index){var tabs=(TabPane)stage.getScene().lookup("#role-tabs");for(int i=0;i<3;i++)if(tabs.getTabs().get(i).isDisabled()!=(i!=index))throw new AssertionError("Incorrect role tab permissions");if(tabs.getSelectionModel().getSelectedIndex()!=index)throw new AssertionError("Role tab was not selected");}
 void await(BooleanSupplier condition,Runnable next,long deadline){try{if(condition.getAsBoolean()){next.run();return;}if(System.nanoTime()>deadline)throw new AssertionError("Role UI timeout");var pause=new PauseTransition(Duration.millis(60));pause.setOnFinished(e->await(condition,next,deadline));pause.play();}catch(Throwable e){e.printStackTrace();app.stop();Platform.exit();System.exit(1);}}
 public static void main(String[] args){launch(args);}
}
