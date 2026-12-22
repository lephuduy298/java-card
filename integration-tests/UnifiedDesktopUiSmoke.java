import javafx.application.*;
import javafx.animation.PauseTransition;
import javafx.util.Duration;
import javafx.scene.control.*;
import javafx.stage.Stage;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.nio.file.*;
import java.net.*;
import java.net.http.*;
import javax.smartcardio.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import vn.transport.desktop.ui.TransportApp;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.card.transport.CardTransport;
import vn.transport.desktop.model.ConnectionState;
/** Actual unified application; fake PC/SC transport, no backend or user card. */
public class UnifiedDesktopUiSmoke extends Application {
 TransportApp app;CardClient card;Stage stage;final ExecutorService check=Executors.newSingleThreadExecutor();
 @Override public void init()throws Exception{
  Path dir=Path.of("integration-tests/target/unified-ui-"+UUID.randomUUID());Files.createDirectories(dir);Path credential=dir.resolve("terminal.properties");Files.writeString(credential,"terminal.id=UNIFIED-TEST\nterminal.key="+"d".repeat(64));
  CardTransport transport=new CardTransport(){public List<String>readers(){return List.of("UI fixture reader");}public void connect(String n){}public void disconnect(){}public ResponseAPDU transmit(CommandAPDU c){return new ResponseAPDU(c.getINS()==0x10?new byte[]{2,0,5,3,(byte)0x90,0}:new byte[]{(byte)0x90,0});}};
  card=new CardClient(transport);app=new TransportApp(card,0,"http://127.0.0.1:8081",credential,dir.resolve("journal.sqlite"));
 }
 @Override public void start(Stage stage){this.stage=stage;app.start(stage);await(()->((Button)stage.getScene().lookup("#retry-web-connection")).isDisabled()&&!((Button)stage.getScene().lookup("#connect-card")).isDisabled(),this::connected, System.nanoTime()+TimeUnit.SECONDS.toNanos(10));}
 void await(BooleanSupplier condition,Runnable next,long deadline){try{if(condition.getAsBoolean()){next.run();return;}if(System.nanoTime()>deadline)throw new AssertionError("UI timeout");PauseTransition pause=new PauseTransition(Duration.millis(60));pause.setOnFinished(e->await(condition,next,deadline));pause.play();}catch(Throwable e){fail(e);}}
 void connected(){try{
  var tabs=(TabPane)stage.getScene().lookup("#role-tabs");if(!tabs.getTabs().stream().map(Tab::getText).toList().equals(List.of("Quầy dịch vụ","Trạm xe buýt","Trạm tàu điện")))throw new AssertionError("Expected three role tabs");
  if(!tabs.isVisible()||tabs.getTabs().stream().anyMatch(Tab::isDisabled)||stage.getScene().lookup("#counter-tabs").isVisible()||stage.getScene().lookup("#web-pairing-code")!=null)throw new AssertionError("Navigation must remain visible while counter services require PIN");String token="";
  if(stage.getScene().lookup("#device-settings")!=null||stage.getScene().lookup("#staff-login")!=null)throw new AssertionError("Staff configuration must stay on website");var bridgeStatus=(Label)stage.getScene().lookup("#web-connection-status");if(!bridgeStatus.getText().isEmpty()||stage.getScene().lookup("#retry-web-connection").isManaged())throw new AssertionError("Healthy bridge details should be hidden");String label=bridgeStatus.getTooltip().getText();var match=java.util.regex.Pattern.compile("127.0.0.1:(\\d+)").matcher(label);if(!match.find())throw new AssertionError("No service port");String base="http://127.0.0.1:"+match.group(1);
  ((Button)stage.getScene().lookup("#connect-card")).fire();
  await(()->card.state()==ConnectionState.APPLET_SELECTED&&!((Button)stage.getScene().lookup("#connect-card")).isDisabled(),()->{
   check.execute(()->{try{var http=HttpClient.newHttpClient();var response=http.send(HttpRequest.newBuilder(URI.create(base+"/bridge/status")).header("Origin","http://127.0.0.1:4200").header("Authorization","Bearer "+token).GET().build(),HttpResponse.BodyHandlers.ofString());if(response.statusCode()!=200||card.state()!=ConnectionState.APPLET_SELECTED)throw new AssertionError("Bridge discovery disconnected desktop card");Platform.runLater(()->finish(http,base,token));}catch(Throwable e){Platform.runLater(()->fail(e));}});
  },System.nanoTime()+TimeUnit.SECONDS.toNanos(10));
 }catch(Throwable e){fail(e);}}
 void finish(HttpClient http,String base,String token){try{
  var image=stage.getScene().snapshot(null);var out=new BufferedImage((int)image.getWidth(),(int)image.getHeight(),BufferedImage.TYPE_INT_ARGB);for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,image.getPixelReader().getArgb(x,y));ImageIO.write(out,"png",Path.of("integration-tests/target/unified-desktop.png").toFile());app.stop();stage.hide();
  check.execute(()->{try{try{http.send(HttpRequest.newBuilder(URI.create(base+"/bridge/status")).timeout(java.time.Duration.ofSeconds(2)).header("Origin","http://127.0.0.1:4200").header("Authorization","Bearer "+token).GET().build(),HttpResponse.BodyHandlers.ofString());throw new AssertionError("Bridge still running after app close");}catch(java.io.IOException expected){}
   System.out.println("PASS: three role tabs, no pairing UI, background bridge, shared reader session survives discovery, closing app stops bridge.");check.shutdown();Platform.exit();}catch(Throwable e){fail(e);}});
 }catch(Throwable e){fail(e);}}
 void fail(Throwable e){e.printStackTrace();if(app!=null)app.stop();check.shutdownNow();Platform.exit();System.exit(1);}
 public static void main(String[] args){launch(args);}
}
