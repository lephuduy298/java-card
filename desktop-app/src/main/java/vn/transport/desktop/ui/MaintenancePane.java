package vn.transport.desktop.ui;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.image.*;
import javafx.geometry.Insets;
import javafx.util.StringConverter;
import java.io.ByteArrayInputStream;
import java.util.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.model.ConnectionState;
import vn.transport.desktop.persistence.IssuanceJournal;

public final class MaintenancePane extends VBox {
 private final CardClient card;private final BackgroundRunner runner;private MaintenanceService service;private BackendClient backend;
 private final TextField ticket=new TextField();private final Label profile=new Label("Chưa đọc thẻ."),message=new Label("Đăng nhập ở tab Phát hành thẻ."),preview=new Label("Hồ sơ và ảnh được chuẩn bị trên website.");
 private final PasswordField pin=new PasswordField(),newPin=new PasswordField(),repeatPin=new PasswordField();
 private final ComboBox<CardOperation> requests=new ComboBox<>();private final ImageView image=new ImageView();
 private final Button read=new Button("Xác thực và đọc đầy đủ"),refresh=new Button("Tải phiếu hồ sơ/ảnh"),load=new Button("Xem phiếu cập nhật"),apply=new Button("Thực hiện phiếu web"),change=new Button("Đổi PIN"),recover=new Button("Đối chiếu cập nhật");private CardOperation selected;
 public MaintenancePane(CardClient card,BackgroundRunner runner){this.card=card;this.runner=runner;setSpacing(10);setPadding(new Insets(16));
  pin.setId("maintenance-pin");newPin.setId("new-pin");repeatPin.setId("repeat-pin");ticket.setId("operation-request-id");message.setId("maintenance-result");profile.setId("read-profile");read.setId("read-full-profile");change.setId("change-pin");recover.setId("recover-operation");load.setId("load-operation-request");apply.setId("apply-operation-request");
  pin.setPromptText("Chủ thẻ nhập PIN hiện tại: 6 chữ số");newPin.setPromptText("PIN mới: 6 chữ số");repeatPin.setPromptText("Nhập lại PIN mới");ticket.setPromptText("UUID phiếu hồ sơ hoặc ảnh từ website");
  requests.setMaxWidth(Double.MAX_VALUE);requests.setConverter(new StringConverter<>(){public String toString(CardOperation o){return o==null?"":o.kind()+" — "+o.id();}public CardOperation fromString(String s){return null;}});
  ticket.textProperty().addListener((o,a,b)->{selected=null;apply.setDisable(true);});requests.setOnAction(e->{if(requests.getValue()!=null){ticket.setText(requests.getValue().id().toString());showPreview(requests.getValue());}});
  image.setFitWidth(120);image.setFitHeight(120);image.setPreserveRatio(true);for(Label l:new Label[]{profile,message,preview})l.setWrapText(true);
  getChildren().addAll(new Label("Quầy dịch vụ — đọc thẻ, thực hiện phiếu và đổi PIN"),pin,read,profile,image,new Separator(),refresh,requests,new HBox(8,ticket,load),preview,apply,new Separator(),new Label("Đổi PIN trực tiếp trên thẻ; PIN không gửi lên website."),newPin,repeatPin,change,recover,message);
  read.setOnAction(e->{char[] secret=take(pin);runner.run(()->service.read(secret),r->{profile.setText("Mã thẻ: "+r.profile().cardId()+"\nHọ tên: "+r.profile().name()+"\nNgày sinh: "+r.profile().birthDate()+" · ưu tiên: "+r.profile().priorityCode()+"\nPhiên bản: "+r.metadata().revision()+" · ảnh: "+r.photo().length+" byte");image.setImage(r.photo().length==0?null:new Image(new ByteArrayInputStream(r.photo())));message.setText("Đã đọc thẻ. Nhập lại PIN trước thao tác ghi.");});});
  refresh.setOnAction(e->runner.run(backend::operationRequests,list->{requests.getItems().setAll(list);message.setText("Có "+list.size()+" phiếu hồ sơ/ảnh của nhân viên này (tối đa 100).");}));
  load.setOnAction(e->{try{UUID id=UUID.fromString(ticket.getText().trim());runner.run(()->backend.claimOperation(id),this::showPreview);}catch(IllegalArgumentException ex){message.setText("Mã phiếu phải là UUID.");}});
  apply.setOnAction(e->{if(selected==null)return;UUID id=selected.id();char[] secret=take(pin);runner.run(()->service.submit("PROFILE",null,null,0,secret,new char[0],null,id),this::done);});
  change.setOnAction(e->{char[] old=take(pin),next=take(newPin),again=take(repeatPin);if(!Arrays.equals(next,again)){Arrays.fill(old,'\0');Arrays.fill(next,'\0');Arrays.fill(again,'\0');message.setText("Hai PIN mới không khớp.");return;}Arrays.fill(again,'\0');runner.run(()->service.submit("PIN",null,null,0,old,next,null,null),this::done);});
  recover.setOnAction(e->{char[] secret=take(pin);runner.run(()->service.recover(secret),this::done);});setBusy(false);
 }
 private char[] take(PasswordField f){char[] p=f.getText().toCharArray();f.clear();return p;}
 private void showPreview(CardOperation o){selected=o;preview.setText("Phiếu: "+o.id()+"\nLoại: "+o.kind()+" · phiên bản gốc: "+o.expectedRevision()+"\n"+(o.kind().equals("PROFILE")?"Họ tên: "+o.fullName()+" · ngày sinh: "+o.birthDate()+" · ưu tiên: "+o.priorityCode():"Ảnh đính kèm: "+o.photoLength()+" byte")+"\nTrạng thái: "+o.status());}
 private void done(CardOperation o){message.setText("Đã xác nhận "+o.kind()+" · phiếu "+o.id()+" · phiên bản "+(o.expectedRevision()+1)+". Nhập lại PIN để đọc; nếu đổi PIN dùng PIN mới.");selected=null;preview.setText("Đã hoàn tất phiếu; làm mới danh sách để nhận công việc tiếp theo.");}
 public void session(BackendClient b,IssuanceJournal journal){clearSecrets();backend=b;service=b==null?null:new MaintenanceService(card,b,journal);message.setText(b==null?"Cần đăng nhập quầy.":"Chọn phiếu hồ sơ/ảnh từ website hoặc đọc thẻ/đổi PIN trực tiếp.");setBusy(false);}
 public void setBusy(boolean busy){boolean ready=service!=null,connected=card.state()!=ConnectionState.DISCONNECTED&&card.state()!=ConnectionState.CONNECTED;for(var n:getChildren())n.setDisable(busy||!ready);message.setDisable(false);read.setDisable(busy||!ready||!connected);apply.setDisable(busy||!ready||!connected||selected==null);change.setDisable(busy||!ready||!connected);recover.setDisable(busy||!ready||!connected);}
 public void clearSecrets(){pin.clear();newPin.clear();repeatPin.clear();image.setImage(null);profile.setText("Chưa đọc thẻ.");ticket.clear();requests.getItems().clear();selected=null;preview.setText("Hồ sơ và ảnh được chuẩn bị trên website.");}
 public void failure(String text){pin.clear();newPin.clear();repeatPin.clear();message.setText(text+" Nếu đã ghi, giữ thẻ/journal và đối chiếu; không tự lặp thao tác.");}
}
