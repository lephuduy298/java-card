package vn.transport.desktop.ui;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.input.*;
import javafx.geometry.Insets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.bridge.LocalCardBridge;
import vn.transport.desktop.card.client.CardClient;
/** Owns the loopback service for the lifetime of the single desktop window. */
public final class WebConnectionPane extends VBox implements AutoCloseable {
 private final CardClient card;private final CardTaskQueue queue;private final int port;private final String backend;private final Path credential,journal;
 private final PasswordField code=new PasswordField();private final Label state=new Label("Đang khởi động kết nối web…"),activity=new Label("Sẵn sàng.");
 private final Button copy=new Button("Sao chép mã kết nối"),retry=new Button("Thử khởi động lại");private LocalCardBridge bridge;private boolean closed;
 public WebConnectionPane(CardClient card,CardTaskQueue queue){this(card,queue,8765,System.getProperty("transport.backend","http://127.0.0.1:8080"),DesktopPaths.root().resolve(".local/terminal-credentials.properties"),DesktopPaths.root().resolve(".local/issuance-journal.sqlite"));}
 public WebConnectionPane(CardClient card,CardTaskQueue queue,int port,String backend,Path credential,Path journal){
  this.card=card;this.queue=queue;this.port=port;this.backend=backend;this.credential=credential;this.journal=journal;setSpacing(12);setPadding(new Insets(20));
  state.setId("web-connection-status");activity.setId("card-task-status");code.setId("web-pairing-code");copy.setId("copy-web-code");retry.setId("retry-web-connection");code.setEditable(false);code.setMaxWidth(Double.MAX_VALUE);state.setWrapText(true);
  getChildren().addAll(new Label("Kết nối website và đầu đọc"),new Label("Dịch vụ web tự chạy cùng ứng dụng này. Giữ cửa sổ mở khi sử dụng website."),state,new Label("Mã kết nối dịch vụ cục bộ"),code,new HBox(8,copy,retry),new Label("Bấm Sao chép mã kết nối, dán vào trang phát hành rồi chọn Tìm đầu đọc cục bộ."),new Label("Mã thay đổi mỗi lần mở ứng dụng. PIN vẫn nhập trên website khi phát hành."),activity);
  copy.setOnAction(e->{ClipboardContent content=new ClipboardContent();content.putString(code.getText());Clipboard.getSystemClipboard().setContent(content);activity.setText("Đã sao chép mã. Dán vào ô Mã kết nối dịch vụ cục bộ trên web.");});retry.setOnAction(e->startService());copy.setDisable(true);
 }
 public void startService(){
  if(closed||bridge!=null)return;code.clear();copy.setDisable(true);
  try{String token=HexFormat.of().formatHex(new SecureRandom().generateSeed(32));bridge=new LocalCardBridge(port,backend,credential,journal,card,token,Set.of("http://127.0.0.1:4200","http://localhost:4200"),queue);code.setText(token);state.setText("Đang chạy tại http://127.0.0.1:"+bridge.port()+" · Backend: "+backend);retry.setDisable(true);copy.setDisable(false);}
  catch(Exception ex){state.setText("Chưa bật được kết nối web. Kiểm tra backend đã tạo credential quầy và không có ứng dụng cũ đang chiếm cổng "+port+". Sau đó bấm Thử khởi động lại.");retry.setDisable(false);}
 }
 public void activity(String owner){activity.setText(owner==null?"Sẵn sàng.":owner.equals("WEB")?"Website đang thực hiện thao tác trên thẻ. Vui lòng chờ.":owner.equals("WEB_STATUS")?"Website đang tìm đầu đọc.":"JavaFX đang xử lý. Vui lòng chờ.");}
 public int servicePort(){return bridge==null?-1:bridge.port();}
 @Override public void close(){closed=true;if(bridge!=null){bridge.close();bridge=null;}code.clear();copy.setDisable(true);}
}
