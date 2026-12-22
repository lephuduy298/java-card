package vn.transport.desktop.ui;

import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.*;
import java.util.function.Consumer;
import com.fasterxml.jackson.databind.JsonNode;
import vn.transport.desktop.application.BackendClient;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Credential-only terminal connection. Accounts and device configuration belong to the website. */
public final class DeviceSessionPane extends HBox implements AutoCloseable {
 public record Session(BackendClient backend,IssuanceJournal journal,String role){}
 private record Connection(BackendClient backend,JsonNode context){}
 private final String url;private final Path credential,journalPath;
 private final Label state=new Label("Đang kết nối điểm dịch vụ…");
 private final Button retry=new Button("Thử kết nối lại");
 private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"device-context");t.setDaemon(true);return t;});
 private volatile IssuanceJournal journal;private Session session;private Consumer<Session> listener=s->{};
 private Callable<IssuanceJournal> journalSource;
 private boolean busy,refreshing;private volatile boolean closing;private Runnable deferred;
 public DeviceSessionPane(BackgroundRunner ignored,String url,Path credential,Path journalPath){
  this.url=url;this.credential=credential;this.journalPath=journalPath;
  getStyleClass().add("staff-bar");setSpacing(12);setAlignment(javafx.geometry.Pos.CENTER_LEFT);
  state.setId("device-session-status");state.setWrapText(true);retry.setId("retry-device-session");ServiceUi.hidden(retry);retry.setOnAction(e->refresh());
  Region space=new Region();HBox.setHgrow(space,Priority.ALWAYS);getChildren().addAll(state,space,retry);
 }
 public void onSession(Consumer<Session> listener){this.listener=listener;}
 void useJournal(Callable<IssuanceJournal> source){journalSource=source;}
 public void start(){refresh();worker.scheduleWithFixedDelay(()->Platform.runLater(this::refresh),10,10,TimeUnit.SECONDS);}
 public Session session(){return session;}
 private void refresh(){
  if(closing||busy||refreshing)return;refreshing=true;retry.setDisable(true);Session current=session;
  Task<Connection> task=new Task<>(){
   @Override protected Connection call()throws Exception{
    BackendClient backend=current==null?new BackendClient(url,credential):current.backend();
    JsonNode context=current==null?backend.connectDevice():backend.refreshDeviceContext();
    if(!backend.terminalId().equals(context.path("terminalId").asText())||!backend.actor().equals(context.path("actor").asText())||!Set.of("QUAY_DICH_VU","TRAM_XE_BUYT","TRAM_TAU_DIEN").contains(context.path("role").asText()))throw new IllegalStateException("Thông tin điểm dịch vụ không hợp lệ.");
    if(journal==null){var opened=journalSource==null?new IssuanceJournal(journalPath):journalSource.call();synchronized(DeviceSessionPane.this){if(closing){if(journalSource==null)opened.close();throw new CancellationException();}journal=opened;}}
    return new Connection(backend,context);
   }
  };
  task.setOnSucceeded(e->{refreshing=false;whenIdle(()->apply(task.getValue()));});
  task.setOnFailed(e->{refreshing=false;whenIdle(()->{
   if(closing)return;boolean hadSession=session!=null;session=null;
   state.setText("Điểm dịch vụ chưa sẵn sàng. Quản trị viên kiểm tra thiết bị trên website.");
   state.setTooltip(new Tooltip(task.getException().getMessage()));retry.setVisible(true);retry.setManaged(true);retry.setDisable(busy);
   if(hadSession)listener.accept(null);
  });});
  worker.execute(task);
 }
 private void whenIdle(Runnable action){if(closing)return;if(busy)deferred=action;else action.run();}
 private void apply(Connection connection){
  if(closing)return;String role=connection.context().path("role").asText();
  boolean changed=session==null||session.backend()!=connection.backend()||!role.equals(session.role());
  session=new Session(connection.backend(),journal,role);
  String name=connection.context().path("name").asText(connection.backend().terminalId());
  state.setText(roleName(role)+" · "+name);state.setTooltip(new Tooltip("Thiết bị: "+connection.backend().terminalId()+" · Quản trị trên website."));
  ServiceUi.hidden(retry);if(changed)listener.accept(session);
 }
 public static String roleName(String role){return switch(role){case "QUAY_DICH_VU"->"Quầy dịch vụ";case "TRAM_XE_BUYT"->"Trạm xe buýt";case "TRAM_TAU_DIEN"->"Trạm tàu điện";default->role;};}
 public void setBusy(boolean busy){this.busy=busy;retry.setDisable(busy||refreshing);if(!busy&&deferred!=null){var action=deferred;deferred=null;action.run();}}
 @Override public synchronized void close(){closing=true;worker.shutdownNow();if(journal!=null&&journalSource==null)try{journal.close();}catch(Exception ignored){}}
}
