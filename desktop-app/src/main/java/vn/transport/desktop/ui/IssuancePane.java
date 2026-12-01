package vn.transport.desktop.ui;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.geometry.Insets;
import javafx.util.StringConverter;
import java.nio.file.*;
import java.util.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.persistence.IssuanceJournal;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.model.ConnectionState;

/** Counter: staff login, receive a prepared web request, then write the physical card. */
public final class IssuancePane extends VBox implements AutoCloseable {
 private final CardClient card;private final BackgroundRunner runner;private final Path journalPath;
 private final TextField server=new TextField("http://127.0.0.1:8080"),username=new TextField("admin"),credential=new TextField(),requestId=new TextField();
 private final PasswordField password=new PasswordField(),pin=new PasswordField(),repeat=new PasswordField();
 private final ComboBox<Issuance> requests=new ComboBox<>();
 private final Label account=new Label("Chưa đăng nhập backend."),preview=new Label("Chọn phiếu đã chuẩn bị trên website."),result=new Label(),pending=new Label();
 private final Button login=new Button("Đăng nhập quầy"),refresh=new Button("Tải phiếu phát hành"),load=new Button("Xem phiếu"),issue=new Button("Ghi thẻ theo phiếu"),recover=new Button("Đối chiếu phiếu chờ");
 private BackendClient backend;private IssuanceJournal journal;private vn.transport.desktop.application.IssuanceService service;private Issuance selected;
 private java.util.function.BiConsumer<BackendClient,IssuanceJournal> listener=(b,j)->{};
 public void onSession(java.util.function.BiConsumer<BackendClient,IssuanceJournal> listener){this.listener=listener;}
 public IssuancePane(CardClient card,BackgroundRunner runner){this(card,runner,null);}
 public IssuancePane(CardClient card,BackgroundRunner runner,Path path){
  this.card=card;this.runner=runner;journalPath=path;setSpacing(10);setPadding(new Insets(16));
  server.setId("issuance-server");username.setId("issuance-user");credential.setId("issuance-credential");password.setId("staff-password");pin.setId("initial-pin");repeat.setId("repeat-initial-pin");requestId.setId("issuance-request-id");login.setId("staff-login");load.setId("load-issuance-request");issue.setId("issue-card");result.setId("issuance-result");preview.setId("issuance-preview");
  try{credential.setText(DesktopPaths.root().resolve(".local/terminal-credentials.properties").toString());}catch(IllegalStateException ignored){}
  password.setPromptText("Mật khẩu nhân viên");requestId.setPromptText("UUID phiếu phát hành từ website");pin.setPromptText("Chủ thẻ nhập PIN ban đầu: 6 chữ số");repeat.setPromptText("Nhập lại PIN ban đầu");
  requests.setMaxWidth(Double.MAX_VALUE);requests.setConverter(new StringConverter<>(){public String toString(Issuance i){return i==null?"":i.cardCode()+" — "+i.fullName();}public Issuance fromString(String s){return null;}});
  requests.setOnAction(e->{selected=null;if(requests.getValue()!=null){requestId.setText(requests.getValue().id().toString());showPreview(requests.getValue());}});
  requestId.textProperty().addListener((o,a,b)->{selected=null;issue.setDisable(true);});
  for(Label l:new Label[]{account,preview,result,pending})l.setWrapText(true);
  getChildren().addAll(new Label("Quầy dịch vụ — nhận phiếu từ website và ghi thẻ"),new Label("Backend"),server,new Label("Credential HTTP quầy"),credential,new Label("Nhân viên"),username,password,login,account,new Separator(),refresh,requests,new HBox(8,requestId,load),preview,new Label("Thông tin hồ sơ và ảnh được chuẩn bị trên website. PIN chỉ nhập tại quầy."),pin,repeat,new HBox(8,issue,recover),pending,result);
  login.setOnAction(e->{String url=server.getText().trim(),user=username.getText().trim(),file=credential.getText().trim();char[] secret=take(password);backend=null;service=null;selected=null;requests.getItems().clear();listener.accept(null,null);
   runner.run(()->{try{var b=new BackendClient(url,Path.of(file));b.login(user,secret);if(journal==null)journal=new IssuanceJournal(journalPath==null?DesktopPaths.root().resolve(".local/issuance-journal.sqlite"):journalPath);backend=b;service=new vn.transport.desktop.application.IssuanceService(card,b,journal);return b.actor();}finally{Arrays.fill(secret,'\0');}},actor->{listener.accept(backend,journal);account.setText("Đã đăng nhập: "+actor);result.setText("Bấm Tải phiếu phát hành để nhận công việc từ website.");});});
  refresh.setOnAction(e->runner.run(backend::issuanceRequests,list->{requests.getItems().setAll(list);result.setText("Có "+list.size()+" phiếu phát hành của nhân viên này (tối đa 100).");}));
  load.setOnAction(e->{try{UUID id=UUID.fromString(requestId.getText().trim());runner.run(()->backend.previewIssuance(id),this::showPreview);}catch(IllegalArgumentException ex){result.setText("Mã phiếu phải là UUID.");}});
  issue.setOnAction(e->{if(selected==null)return;UUID id=selected.id();char[] secret=take(pin),again=take(repeat);if(!Arrays.equals(secret,again)){Arrays.fill(secret,'\0');Arrays.fill(again,'\0');result.setText("Hai PIN không khớp.");return;}Arrays.fill(again,'\0');
   runner.run(()->service.issueRequest(id,secret),this::show);});
  recover.setOnAction(e->{char[] secret=take(pin);repeat.clear();runner.run(()->service.recover(secret),this::show);});setBusy(false);
 }
 private char[] take(PasswordField f){char[] p=f.getText().toCharArray();f.clear();return p;}
 private void showPreview(Issuance i){selected=i;preview.setText("Phiếu: "+i.id()+"\nMã thẻ: "+i.cardCode()+"\nHọ tên: "+i.fullName()+"\nNgày sinh: "+i.birthDate()+" · ưu tiên: "+i.priorityCode()+"\nẢnh: "+(i.photoDigest()==null?"không có":"có ảnh đính kèm, ghi sau hồ sơ")+" · trạng thái: "+i.status());}
 private void show(Issuance i){showPreview(i);result.setText(i.status().equals("CONFIRMED")?"Đã phát hành và hoàn tất phiếu: "+i.cardCode()+" — "+i.fullName():"Phiếu chưa ghi xong. Giữ đúng thẻ và tiếp tục theo phiếu.");pending.setText(i.status().equals("CONFIRMED")?"Không còn thao tác chờ của phiếu này.":"Cần tiếp tục phiếu.");}
 public void setBusy(boolean busy){login.setDisable(busy);server.setDisable(busy);username.setDisable(busy);credential.setDisable(busy);password.setDisable(busy);boolean online=service!=null;boolean connected=card.state()!=ConnectionState.DISCONNECTED&&card.state()!=ConnectionState.CONNECTED;refresh.setDisable(busy||!online);requests.setDisable(busy||!online);requestId.setDisable(busy||!online);load.setDisable(busy||!online);issue.setDisable(busy||!online||!connected||selected==null);recover.setDisable(busy||!online||!connected);pin.setDisable(busy||!online);repeat.setDisable(busy||!online);}
 public void clearSecrets(){pin.clear();repeat.clear();selected=null;requestId.clear();requests.getSelectionModel().clearSelection();preview.setText("Thẻ đã được thao tác từ website; chọn lại phiếu nếu cần.");result.setText("");pending.setText("");}
 public void failure(String message){pin.clear();repeat.clear();result.setText(message+" Nếu đã ghi, giữ thẻ/journal để đối chiếu. Phiếu ảnh dùng tab Hồ sơ, ảnh và PIN.");}
 @Override public void close(){if(journal!=null)try{journal.close();}catch(Exception ignored){}}
}
