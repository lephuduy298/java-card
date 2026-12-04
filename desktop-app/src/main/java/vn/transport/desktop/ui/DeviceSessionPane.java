package vn.transport.desktop.ui;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.function.Consumer;
import vn.transport.desktop.application.*;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Staff/device login shared by all role panes; the journal lives for the application. */
public final class DeviceSessionPane extends VBox implements AutoCloseable {
 public record Session(BackendClient backend,IssuanceJournal journal,String role){}
 private final BackgroundRunner runner;private final Path journalPath;
 private final TextField server=new TextField(),username=new TextField("admin"),credential=new TextField();
 private final PasswordField password=new PasswordField();private final Button login=new Button("Đăng nhập thiết bị");
 private final Label state=new Label("Chưa đăng nhập thiết bị.");private IssuanceJournal journal;private Session session;
 private Consumer<Session> listener=s->{};
 private java.util.concurrent.Callable<Void> beforeLogin=()->null;
 public DeviceSessionPane(BackgroundRunner runner,String url,Path credentialFile,Path journalPath){
  this.runner=runner;this.journalPath=journalPath;setSpacing(6);setPadding(new Insets(10));server.setText(url);credential.setText(credentialFile.toString());
  server.setId("issuance-server");username.setId("issuance-user");credential.setId("issuance-credential");password.setId("staff-password");login.setId("staff-login");state.setId("device-session-status");
  server.setPromptText("Backend");username.setPromptText("Nhân viên");credential.setPromptText("File credential quầy hoặc trạm");password.setPromptText("Mật khẩu nhân viên");
  getChildren().addAll(new Label("Phiên thiết bị — đổi credential và đăng nhập lại để chuyển vai"),new HBox(8,server,username,password,login),new HBox(8,new Label("Credential thiết bị"),credential),state);
  HBox.setHgrow(credential,Priority.ALWAYS);state.setWrapText(true);
  login.setOnAction(e->{String urlValue=server.getText().trim(),user=username.getText().trim();Path file;try{file=Path.of(credential.getText().trim());}catch(Exception ex){state.setText("Đường dẫn credential không hợp lệ.");return;}
   char[] secret=password.getText().toCharArray();password.clear();Session previous=session;session=null;state.setText("Chưa đăng nhập — đang xác thực thiết bị…");listener.accept(null);
   runner.run(()->{try{beforeLogin.call();var b=new BackendClient(urlValue,file);b.login(user,secret);var context=b.terminalContext();
    if(journal==null)journal=new IssuanceJournal(journalPath);var pending=journal.pending();if(pending!=null&&pending.terminalId()!=null)journal.requireTerminal(b.terminalId());
    if(pending!=null&&(!pending.actor().equals(b.actor())||!pending.server().equals(b.base())||(previous!=null&&!previous.backend().terminalId().equals(b.terminalId()))))throw new IllegalStateException("Có journal chờ. Dùng đúng nhân viên/backend/thiết bị để đối chiếu.");
    String role=context.path("role").asText();if(!java.util.Set.of("QUAY_DICH_VU","TRAM_XE_BUYT","TRAM_TAU_DIEN").contains(role))throw new IllegalStateException("Vai trò thiết bị không hợp lệ.");return new Session(b,journal,role);
   }finally{Arrays.fill(secret,'\0');}},s->{session=s;state.setText("Nhân viên: "+s.backend().actor()+" · Thiết bị: "+s.backend().terminalId()+" · "+s.role());listener.accept(s);});
  });
 }
 public void onSession(Consumer<Session> listener){this.listener=listener;}
 public void beforeLogin(java.util.concurrent.Callable<Void> action){beforeLogin=action;}
 public void setBusy(boolean busy){login.setDisable(busy);server.setDisable(busy);username.setDisable(busy);credential.setDisable(busy);password.setDisable(busy);}
 @Override public void close(){password.clear();if(journal!=null)try{journal.close();}catch(Exception ignored){}}
}
