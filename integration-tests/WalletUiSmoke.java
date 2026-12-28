import javafx.application.*;
import javafx.concurrent.Task;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.stage.Stage;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.ui.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.persistence.IssuanceJournal;

public class WalletUiSmoke extends Application implements BackgroundRunner {
 private final ExecutorService worker=Executors.newSingleThreadExecutor();private WalletPane pane;private Stage stage;private int step;
 private IssuanceJournal journal;private CardClient card;private BackendClient backend;
 @Override public void init()throws Exception {
  backend=IssuanceEndToEnd.login("http://127.0.0.1:8081",Path.of("integration-tests/target/issuance-e2e/terminal.properties"));
  card=new CardClient(new TopUpEndToEnd.MoneyCard());card.connect("source");journal=new IssuanceJournal(Path.of("integration-tests/target/wallet-ui-"+UUID.randomUUID()+".sqlite"));
  new vn.transport.desktop.application.IssuanceService(card,backend,journal).issue("Ví Giao Diện",LocalDate.of(2000,1,1),0,"123456".toCharArray());
 }
 private TextInputControl field(String id){return (TextInputControl)pane.lookup("#"+id);}private Button button(String id){return (Button)pane.lookup("#"+id);}
 @Override public void start(Stage s){stage=s;pane=new WalletPane(card,this);stage.setScene(new Scene(pane,850,620));stage.show();pane.session(backend,journal);field("top-up-pin").setText("123456");button("read-wallet").fire();}
 public <T>void run(Callable<T> action,Consumer<T> done){pane.setBusy(true);Task<T> task=new Task<>(){protected T call()throws Exception{return action.call();}};task.setOnFailed(e->fail(task.getException()));task.setOnSucceeded(e->{try{done.accept(task.getValue());pane.setBusy(false);step++;Platform.runLater(this::next);}catch(Throwable ex){fail(ex);}});worker.execute(task);}
 private void next(){try{
  if(step==1){if(button("top-up-submit").isDisabled())throw new AssertionError("Top-up disabled after wallet read");field("top-up-amount").setText("50000");field("top-up-pin").setText("123456");button("top-up-submit").fire();ServiceCounterUiSmoke.confirmTopUp(true);}
  else {
   if(!((Label)pane.lookup("#top-up-result")).getText().contains("Đã nạp")||!((Label)pane.lookup("#wallet-state")).getText().contains("50.000")||!field("top-up-pin").getText().isEmpty()||journal.pending()!=null)throw new AssertionError("Wallet UI, secret clearing, ACK or journal");
   var image=stage.getScene().snapshot(null);var out=new BufferedImage((int)image.getWidth(),(int)image.getHeight(),BufferedImage.TYPE_INT_ARGB);for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,image.getPixelReader().getArgb(x,y));ImageIO.write(out,"png",Path.of("integration-tests/target/wallet-ui.png").toFile());
   journal.close();card.disconnect();worker.shutdownNow();stage.close();Platform.exit();System.out.println("PASS: JavaFX wallet read/top-up/confirmed balance and PIN cleared; applet source + HTTP/MySQL.");
  }
 }catch(Throwable ex){fail(ex);}}
 private void fail(Throwable ex){ex.printStackTrace();worker.shutdownNow();Platform.exit();System.exit(1);}
 public static void main(String[] args){launch(args);}
}
