import javafx.application.*;
import javafx.concurrent.Task;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.stage.Stage;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.net.*;
import com.sun.net.httpserver.HttpServer;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import javax.smartcardio.*;
import vn.transport.desktop.application.BackendClient;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.CardTransport;
import vn.transport.desktop.model.ConnectionState;
import vn.transport.desktop.persistence.IssuanceJournal;
import vn.transport.desktop.ui.*;

/** Two-step PIN flow with source applet and local HTTP fixture; no MySQL or PC/SC. */
public class PinChangeUiSmoke extends Application implements BackgroundRunner {
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private final ObjectMapper json=new ObjectMapper();
 private MaintenancePane pane;private Stage stage;private HttpServer server;private IssuanceJournal journal;private CardClient card;private BackendClient backend;
 private Map<String,Object> operation;private int step,writes;private boolean expectedFailure;

 @Override public void init() throws Exception {
  var dir=Path.of("integration-tests/target/pin-change-"+UUID.randomUUID());Files.createDirectories(dir);
  server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/",exchange->{
   try {
    String route=exchange.getRequestURI().getPath();Object body;
    if(route.endsWith("/begin-write"))body=Map.of("id",route.split("/")[5],"status","WRITE_STARTED");
    else if(route.endsWith("/csrf"))body=Map.of("token","fixture");
    else if(route.endsWith("/login"))body=Map.of("username","staff","roles",List.of("ADMIN"));
    else if(route.endsWith("/card-operations")&&exchange.getRequestMethod().equals("POST")){
     var request=json.readTree(exchange.getRequestBody());operation=new HashMap<>();
     operation.put("id",request.path("id").asText());operation.put("cardHandle",request.path("cardHandle").asText());operation.put("kind",request.path("kind").asText());operation.put("expectedRevision",request.path("expectedRevision").asInt());
     operation.put("photoLength",0);operation.put("status","PENDING");operation.put("createdBy","staff");operation.put("terminalId","PIN-FIXTURE");body=operation;
    }else if(route.endsWith("/confirm")){operation.put("status","CONFIRMED");body=operation;}
    else throw new IllegalStateException("Unexpected fixture route "+route);
    byte[] bytes=json.writeValueAsBytes(body);exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);
   }catch(Exception ex){ex.printStackTrace();exchange.sendResponseHeaders(500,-1);}finally{exchange.close();}
  });server.start();
  backend=new BackendClient("http://127.0.0.1:"+server.getAddress().getPort(),new BackendClient.TerminalCredential("PIN-FIXTURE","a".repeat(64)));backend.login("staff","fixture-password".toCharArray());
  var source=new IssuanceEndToEnd.SourceCard();
  CardTransport transport=new CardTransport(){
   public List<String> readers()throws CardError{return source.readers();}
   public void connect(String reader)throws CardError{source.connect(reader);}
   public void disconnect()throws CardError{source.disconnect();}
   public ResponseAPDU transmit(CommandAPDU command)throws CardError{if(command.getINS()==0x51)writes++;return source.transmit(command);}
  };
  card=new CardClient(transport);card.connect("source");
  card.initialize("a".repeat(32),UUID.randomUUID(),"PIN01","PIN fixture",LocalDate.of(2000,1,1),0,"123456".toCharArray());
  journal=new IssuanceJournal(dir.resolve("journal.sqlite"));
 }
 @Override public void start(Stage stage){
  this.stage=stage;pane=new MaintenancePane(card,this);var scroll=new ScrollPane(pane);scroll.setFitToWidth(true);stage.setScene(new Scene(scroll,900,930));stage.show();pane.session(backend,journal);
  try{locked();expectedFailure=true;field("old-pin").setText("000000");button("verify-old-pin").fire();}catch(Throwable error){fail(error);}
 }
 private TextInputControl field(String id){return (TextInputControl)pane.lookup("#"+id);}
 private Button button(String id){return (Button)pane.lookup("#"+id);}
 private void check(boolean value,String text){if(!value)throw new AssertionError(text);}
 private void locked(){check(field("new-pin").isDisabled()&&field("repeat-pin").isDisabled()&&button("change-pin").isDisabled(),"New PIN must stay locked");}
 @Override public <T>void run(Callable<T> action,Consumer<T> done){
  pane.setBusy(true);Task<T> task=new Task<>(){protected T call()throws Exception{return action.call();}};
  task.setOnSucceeded(e->{try{check(!expectedFailure,"Expected wrong old PIN failure");done.accept(task.getValue());complete();}catch(Throwable error){fail(error);}});
  task.setOnFailed(e->{try{check(expectedFailure&&task.getException() instanceof CardError,"Unexpected task failure: "+task.getException());expectedFailure=false;pane.failure(task.getException().getMessage());complete();}catch(Throwable error){fail(error);}});
  worker.execute(task);
 }
 private void complete(){pane.setBusy(false);step++;Platform.runLater(this::next);}
 private void next(){try{
  if(step==1){locked();check(field("old-pin").getText().isEmpty(),"Wrong old PIN must clear");field("old-pin").setText("123456");button("verify-old-pin").fire();}
  else if(step==2){
   check(!field("new-pin").isDisabled()&&card.state()==ConnectionState.APPLET_SELECTED,"Correct old PIN unlocks form and ends authentication");
   field("new-pin").setText("123456");field("repeat-pin").setText("123456");button("change-pin").fire();
   check(writes==0&&journal.pending()==null&&((Label)pane.lookup("#maintenance-result")).getText().equals("PIN mới phải khác PIN cũ."),"Same PIN must show an error without reserving or writing");
   check(!field("new-pin").isDisabled()&&field("old-pin").getText().equals("123456"),"Same PIN rejection lets the user choose another PIN without verifying again");
   field("new-pin").setText("654321");field("repeat-pin").setText("654322");button("change-pin").fire();
   check(writes==0&&((Label)pane.lookup("#maintenance-result")).getText().contains("không khớp"),"Mismatch must not write");
   field("new-pin").setText("654321");field("repeat-pin").setText("654321");button("change-pin").fire();
  }else if(step==3){
   locked();check(writes==1&&journal.pending()==null,"Exactly one confirmed change");
   for(String id:List.of("old-pin","new-pin","repeat-pin"))check(field(id).getText().isEmpty(),"PIN remains in "+id);
   expectedFailure=true;field("old-pin").setText("123456");button("verify-old-pin").fire();
  }else if(step==4){locked();field("old-pin").setText("654321");button("verify-old-pin").fire();}
  else if(step==5){
   check(!field("new-pin").isDisabled(),"New PIN must authenticate");
   field("new-pin").setText("111111");field("repeat-pin").setText("111111");field("old-pin").setText("654320");locked();
   check(field("new-pin").getText().isEmpty()&&field("repeat-pin").getText().isEmpty(),"Editing old PIN must revoke verification");
   field("old-pin").setText("654321");button("verify-old-pin").fire();
  }else{
   var image=stage.getScene().snapshot(null);var out=new BufferedImage((int)image.getWidth(),(int)image.getHeight(),BufferedImage.TYPE_INT_ARGB);
   for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,image.getPixelReader().getArgb(x,y));
   ImageIO.write(out,"png",Path.of("integration-tests/target/pin-change-ui.png").toFile());
   pane.clearSecrets();pane.setBusy(false);locked();check(field("old-pin").getText().isEmpty()&&writes==1,"Clearing session must clear old PIN");
   System.out.println("PASS: old PIN gate, wrong PIN rejection, same PIN and mismatch rejected without writes, actual PIN change, old PIN rejected, new PIN accepted, editing/session reset and secret clearing.");
   journal.close();card.disconnect();server.stop(0);worker.shutdownNow();stage.close();Platform.exit();
  }
 }catch(Throwable error){fail(error);}}
 private void fail(Throwable error){error.printStackTrace();if(server!=null)server.stop(0);worker.shutdownNow();Platform.exit();System.exit(1);}
 public static void main(String[] args){launch(args);}
}
