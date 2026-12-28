import javafx.application.*;
import javafx.concurrent.Task;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.stage.Stage;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.ui.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.persistence.IssuanceJournal;

public class TravelUiSmoke extends Application implements BackgroundRunner {
 private final ExecutorService worker=Executors.newSingleThreadExecutor();private TravelPane pane;private Stage stage;private int step;
 private IssuanceJournal journal;private CardClient card;private BackendClient bus,quay;private TravelEndToEnd.TravelCard transport;
 @Override public void init()throws Exception {
  quay=IssuanceEndToEnd.login("http://127.0.0.1:8081",Path.of("integration-tests/target/issuance-e2e/terminal.properties"));
  bus=IssuanceEndToEnd.login("http://127.0.0.1:8081",TravelEndToEnd.station("E2E-BUS-01","TRAM_XE_BUYT"));
  transport=new TravelEndToEnd.TravelCard();card=new CardClient(transport);card.connect("source");journal=new IssuanceJournal(Path.of("integration-tests/target/travel-ui-"+UUID.randomUUID()+".sqlite"));
  var issued=new vn.transport.desktop.application.IssuanceService(card,quay,journal).issue("Vé Giao Diện",TravelEndToEnd.DAY.minusYears(26),0,"123456".toCharArray());new TopUpService(card,quay,journal).submit(issued.cardHandle(),300000,"123456".toCharArray());
 }
 private TextInputControl field(String id){return (TextInputControl)pane.lookup("#"+id);}private Button button(String id){return (Button)pane.lookup("#"+id);}private void secret(){field("travel-pin").setText("123456");}
 @Override public void start(Stage s){stage=s;pane=new TravelPane(card,this);var scroll=new ScrollPane(pane);scroll.setFitToWidth(true);stage.setScene(new Scene(scroll,900,1050));stage.show();pane.session(bus,journal);((DatePicker)pane.lookup("#travel-date")).setValue(TravelEndToEnd.DAY);button("travel-context").fire();}
 public <T>void run(Callable<T> action,Consumer<T> done){pane.setBusy(true);Task<T> task=new Task<>(){protected T call()throws Exception{return action.call();}};task.setOnFailed(e->fail(task.getException()));task.setOnSucceeded(e->{try{done.accept(task.getValue());pane.setBusy(false);step++;Platform.runLater(this::next);}catch(Throwable ex){fail(ex);}});worker.execute(task);}
 private void next(){try{
  if(step==1){if(!button("renew-pass").isDisabled())throw new AssertionError("Station may not renew");secret();button("read-travel-state").fire();}
  else if(step==2){secret();button("validate-trip").fire();}
  else if(step==3){if(!button("confirm-wallet-fallback").isVisible()||!field("travel-pin").getText().isEmpty()||transport.trips!=1)throw new AssertionError("No silent fallback; fresh PIN required");secret();button("confirm-wallet-fallback").fire();}
  else if(step==4){if(transport.trips!=2)throw new AssertionError("Exactly one explicit wallet request");pane.session(quay,journal);button("travel-context").fire();}
  else if(step==5){if(!button("validate-trip").isDisabled())throw new AssertionError("Quay may not validate trips");secret();button("read-travel-state").fire();}
  else if(step==6){if(pane.lookup("#pass-fee-confirmed")!=null)throw new AssertionError("Cash selector must be absent");secret();button("renew-pass").fire();}
  else if(step==7){secret();button("read-travel-state").fire();}
  else {
   String state=((Label)pane.lookup("#travel-state")).getText();if(!state.contains("92.000")||!state.contains("2026-12-31")||!field("travel-pin").getText().isEmpty()||journal.pending()!=null||transport.renewals!=1)throw new AssertionError("Pass UI or wallet renewal");
   var image=stage.getScene().snapshot(null);var out=new BufferedImage((int)image.getWidth(),(int)image.getHeight(),BufferedImage.TYPE_INT_ARGB);for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,image.getPixelReader().getArgb(x,y));ImageIO.write(out,"png",Path.of("integration-tests/target/travel-ui.png").toFile());
   journal.close();card.disconnect();worker.shutdownNow();stage.close();Platform.exit();System.out.println("PASS: JavaFX station role, pass-first rejection, explicit wallet consent, wallet-only pass renewal, receipt and PIN clearing.");
  }
 }catch(Throwable ex){fail(ex);}}
 private void fail(Throwable ex){ex.printStackTrace();worker.shutdownNow();Platform.exit();System.exit(1);}
 public static void main(String[] args){launch(args);}
}
