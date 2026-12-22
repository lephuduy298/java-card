import javafx.application.*;
import javafx.concurrent.Task;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.stage.Stage;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.ui.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.persistence.IssuanceJournal;
public class MaintenanceUiSmoke extends Application implements BackgroundRunner {
 private final ExecutorService worker=Executors.newSingleThreadExecutor();private MaintenancePane pane;private Stage stage;private int step;
 private IssuanceJournal journal;private CardClient client;private BackendClient backend;private UUID operation;
 @Override public void init()throws Exception {
  backend=IssuanceEndToEnd.login("http://127.0.0.1:8081",Path.of("integration-tests/target/issuance-e2e/terminal.properties"));
  client=new CardClient(new IssuanceEndToEnd.SourceCard());client.connect("test");journal=new IssuanceJournal(Path.of("integration-tests/target/maintenance-ui-"+UUID.randomUUID()+".sqlite"));
  var web=new WebWorkEndToEnd.Web("http://127.0.0.1:8081");var draft=web.prepare("Trước Cập Nhật",WebWorkEndToEnd.picture(0x187d74));
  var issued=new vn.transport.desktop.application.IssuanceService(client,backend,journal).issueRequest(UUID.fromString(draft.path("id").asText()),"123456".toCharArray());
  var request=web.post("/api/v1/card-operations",java.util.Map.of("id",UUID.randomUUID().toString(),"cardHandle",issued.cardHandle(),"kind","PROFILE","expectedRevision",2,"fullName","Nguyễn Giao Diện Mới","birthDate","2000-01-01","priorityCode",0));operation=UUID.fromString(request.path("id").asText());
 }
 @Override public void start(Stage s) {
  stage=s;pane=new MaintenancePane(client,this);ScrollPane scroll=new ScrollPane(pane);scroll.setFitToWidth(true);stage.setScene(new Scene(scroll,900,930));stage.show();pane.session(backend,journal);
  field("maintenance-pin").setText("123456");button("read-full-profile").fire();
 }
 private TextInputControl field(String id){return (TextInputControl)pane.lookup("#"+id);}private Button button(String id){return (Button)pane.lookup("#"+id);}
 public <T>void run(Callable<T> action,Consumer<T> done){pane.setBusy(true);Task<T> task=new Task<>(){protected T call()throws Exception{return action.call();}};task.setOnFailed(e->fail(task.getException()));task.setOnSucceeded(e->{try{done.accept(task.getValue());pane.setBusy(false);step++;Platform.runLater(this::next);}catch(Throwable ex){fail(ex);}});worker.execute(task);}
 private void next(){try {
  if(step==1){field("operation-request-id").setText(operation.toString());button("load-operation-request").fire();}
  else if(step==2){if(pane.lookup("#edit-name")==null||pane.lookup("#upload-photo")==null)throw new AssertionError("Counter must support direct profile/photo");field("maintenance-pin").setText("123456");button("apply-operation-request").fire();}
  else if(step==3){if(!field("new-pin").isDisabled()||!button("change-pin").isDisabled())throw new AssertionError("Old PIN verification required");field("old-pin").setText("123456");button("verify-old-pin").fire();}
  else if(step==4){if(field("new-pin").isDisabled())throw new AssertionError("New PIN must unlock after verification");field("new-pin").setText("654321");field("repeat-pin").setText("654321");button("change-pin").fire();}
  else if(step==5){field("maintenance-pin").setText("654321");button("read-full-profile").fire();}
  else if(step==6){field("edit-name").setText("Sửa trực tiếp tại quầy");field("maintenance-pin").setText("654321");button("save-profile").fire();}
  else if(step==7){field("maintenance-pin").setText("654321");button("read-full-profile").fire();}
  else{
   if(!((Label)pane.lookup("#read-profile")).getText().contains("Sửa trực tiếp tại quầy")||!field("maintenance-pin").getText().isEmpty()||!field("new-pin").getText().isEmpty()||journal.pending()!=null)throw new AssertionError("UI result/secrets/journal");
   var image=stage.getScene().snapshot(null);var out=new BufferedImage((int)image.getWidth(),(int)image.getHeight(),BufferedImage.TYPE_INT_ARGB);for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,image.getPixelReader().getArgb(x,y));ImageIO.write(out,"png",Path.of("integration-tests/target/maintenance-ui.png").toFile());
   System.out.println("PASS: JavaFX read/edit/PIN change/new PIN read and secret clearing (source doubles, real HTTP/MySQL)");journal.close();worker.shutdownNow();stage.close();Platform.exit();
  }
 }catch(Throwable ex){fail(ex);}}
 private void fail(Throwable ex){ex.printStackTrace();worker.shutdownNow();Platform.exit();System.exit(1);}
 public static void main(String[] args){launch(args);}
}
