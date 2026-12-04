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

/** Real JavaFX controls + real HTTP/MySQL; card uses source harness, never touches PC/SC. */
public final class IssuanceUiSmoke extends Application implements BackgroundRunner {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private IssuancePane pane;private DeviceSessionPane sessionPane;private Stage stage;private int step;
    private IssuanceEndToEnd.SourceCard source;
    private UUID request;
    @Override public void init() throws Exception {request=UUID.fromString(new WebWorkEndToEnd.Web("http://127.0.0.1:8081").prepare("Nguyễn Giao Diện",WebWorkEndToEnd.picture(0x187d74)).path("id").asText());}
    @Override public void start(Stage stage) throws Exception {
        this.stage=stage;source=new IssuanceEndToEnd.SourceCard();CardClient client=new CardClient(source);client.connect("test");
        pane=new IssuancePane(client,this);sessionPane=new DeviceSessionPane(this,"http://127.0.0.1:8081",Path.of("integration-tests/target/issuance-e2e/terminal.properties"),Path.of("integration-tests/target/ui-"+UUID.randomUUID()+".sqlite"));sessionPane.onSession(s->pane.session(s==null?null:s.backend(),s==null?null:s.journal()));
        ScrollPane scroll=new ScrollPane(new javafx.scene.layout.VBox(sessionPane,pane));scroll.setFitToWidth(true);stage.setScene(new Scene(scroll,1000,850));stage.show();
        field("issuance-server").setText("http://127.0.0.1:8081");field("issuance-user").setText("admin");
        field("issuance-credential").setText(Path.of("integration-tests/target/issuance-e2e/terminal.properties").toAbsolutePath().toString());
        field("staff-password").setText("Test-only-password-2026");((Button)stage.getScene().lookup("#staff-login")).fire();
    }
    private TextInputControl field(String id) {return (TextInputControl)stage.getScene().lookup("#"+id);}
    @Override public <T> void run(Callable<T> action,Consumer<T> done) {
        pane.setBusy(true);Task<T> task=new Task<>(){protected T call()throws Exception{return action.call();}};
        task.setOnFailed(e->fail(task.getException()));
        task.setOnSucceeded(e->{
            try {done.accept(task.getValue());pane.setBusy(false);step++;Platform.runLater(this::next);}
            catch(Throwable error){fail(error);}
        });worker.execute(task);
    }
    private void next() {
        try {
            if(step==1) {
                field("issuance-request-id").setText(request.toString());((Button)pane.lookup("#load-issuance-request")).fire();
            } else if(step==2) {
                if(pane.lookup("#holder-name")!=null)throw new AssertionError("Counter must not edit profile");
                field("initial-pin").setText("123456");field("repeat-initial-pin").setText("123456");((Button)pane.lookup("#issue-card")).fire();
            } else {
                String result=((Label)pane.lookup("#issuance-result")).getText();
                if(!result.startsWith("Đã phát hành và hoàn tất phiếu")||source.initializations!=1||!field("initial-pin").getText().isEmpty()||!field("staff-password").getText().isEmpty())throw new AssertionError("UI completion or secret clearing failed");
                var image=stage.getScene().snapshot(null);var out=new BufferedImage((int)image.getWidth(),(int)image.getHeight(),BufferedImage.TYPE_INT_ARGB);
                for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,image.getPixelReader().getArgb(x,y));
                ImageIO.write(out,"png",Path.of("integration-tests/target/issuance-ui.png").toFile());
                System.out.println("PASS: JavaFX staff login, issuance controls, HTTP/MySQL ACK and cleared password/PIN (source card harness)");
                sessionPane.close();worker.shutdownNow();stage.close();Platform.exit();
            }
        }catch(Throwable ex){fail(ex);}
    }
    private void fail(Throwable error){error.printStackTrace();if(pane!=null)pane.close();worker.shutdownNow();Platform.exit();System.exit(1);}
    public static void main(String[] args){launch(args);}
}
