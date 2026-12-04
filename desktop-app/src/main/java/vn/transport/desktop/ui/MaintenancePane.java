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
 private final TextField ticket=new TextField();private final Label profile=new Label("Chưa đọc thẻ."),message=new Label("Đăng nhập ở phần Phiên thiết bị."),preview=new Label("Hồ sơ và ảnh được chuẩn bị trên website.");
 private final PasswordField pin=new PasswordField(),newPin=new PasswordField(),repeatPin=new PasswordField();
 private final ComboBox<CardOperation> requests=new ComboBox<>();private final ImageView image=new ImageView();
 private final TextField editName=new TextField();private final DatePicker editBirth=new DatePicker();private final ComboBox<Integer> editPriority=new ComboBox<>();
 private final Button saveProfile=new Button("Lưu hồ sơ tại quầy"),choosePhoto=new Button("Chọn ảnh tại quầy"),savePhoto=new Button("Ghi ảnh đã chọn");private final Label photoSelection=new Label("Chưa chọn ảnh.");
 private byte[] directPhoto;private String editHandle;private int editRevision;
 private record EditRead(MaintenanceService.Readback data,String handle){}
 private final Button read=new Button("Xác thực và đọc đầy đủ"),refresh=new Button("Tải phiếu hồ sơ/ảnh"),load=new Button("Xem phiếu cập nhật"),apply=new Button("Thực hiện phiếu web"),change=new Button("Đổi PIN"),recover=new Button("Đối chiếu cập nhật");private CardOperation selected;
 public MaintenancePane(CardClient card,BackgroundRunner runner){this.card=card;this.runner=runner;setSpacing(10);setPadding(new Insets(16));
  pin.setId("maintenance-pin");newPin.setId("new-pin");repeatPin.setId("repeat-pin");ticket.setId("operation-request-id");message.setId("maintenance-result");profile.setId("read-profile");read.setId("read-full-profile");change.setId("change-pin");recover.setId("recover-operation");load.setId("load-operation-request");apply.setId("apply-operation-request");
  pin.setPromptText("Chủ thẻ nhập PIN hiện tại: 6 chữ số");newPin.setPromptText("PIN mới: 6 chữ số");repeatPin.setPromptText("Nhập lại PIN mới");ticket.setPromptText("UUID phiếu hồ sơ hoặc ảnh từ website");
  requests.setMaxWidth(Double.MAX_VALUE);requests.setConverter(new StringConverter<>(){public String toString(CardOperation o){return o==null?"":o.kind()+" — "+o.id();}public CardOperation fromString(String s){return null;}});
  ticket.textProperty().addListener((o,a,b)->{selected=null;apply.setDisable(true);});requests.setOnAction(e->{if(requests.getValue()!=null){ticket.setText(requests.getValue().id().toString());showPreview(requests.getValue());}});
  image.setFitWidth(120);image.setFitHeight(120);image.setPreserveRatio(true);for(Label l:new Label[]{profile,message,preview})l.setWrapText(true);
  getChildren().addAll(new Label("Quầy dịch vụ — đọc thẻ, thực hiện phiếu và đổi PIN"),pin,read,profile,image,new Separator(),refresh,requests,new HBox(8,ticket,load),preview,apply,new Separator(),new Label("Đổi PIN trực tiếp trên thẻ; PIN không gửi lên website."),newPin,repeatPin,change,recover,message);
  editName.setId("edit-name");editBirth.setId("edit-birth");editPriority.setId("edit-priority");saveProfile.setId("save-profile");choosePhoto.setId("upload-photo");savePhoto.setId("save-photo");editPriority.getItems().setAll(0,1,2,3);editPriority.setValue(0);
  editPriority.setConverter(new StringConverter<>(){public String toString(Integer v){return v==null?"":new String[]{"Bình thường","Học sinh","Sinh viên","Người cao tuổi"}[v];}public Integer fromString(String s){return null;}});
  getChildren().addAll(new Separator(),new Label("Sửa trực tiếp tại quầy — đọc đúng thẻ trước khi sửa"),new Label("Họ tên"),editName,new Label("Ngày sinh"),editBirth,new Label("Đối tượng ưu tiên"),editPriority,saveProfile,new HBox(8,choosePhoto,savePhoto),photoSelection);
  read.setOnAction(e->{char[] secret=take(pin);runner.run(()->{try{String handle=card.identity().cardHandle();return new EditRead(service.read(secret),handle);}finally{Arrays.fill(secret,'\0');}},observed->{var r=observed.data();editHandle=observed.handle();editRevision=r.metadata().revision();editName.setText(r.profile().name());editBirth.setValue(r.profile().birthDate());editPriority.setValue(r.profile().priorityCode());profile.setText("Mã thẻ: "+r.profile().cardId()+"\nHọ tên: "+r.profile().name()+"\nNgày sinh: "+r.profile().birthDate()+" · ưu tiên: "+r.profile().priorityCode()+"\nPhiên bản: "+r.metadata().revision()+" · ảnh: "+r.photo().length+" byte");image.setImage(r.photo().length==0?null:new Image(new ByteArrayInputStream(r.photo())));message.setText("Đã đọc thẻ. Nhập lại PIN trước thao tác ghi.");});});
  saveProfile.setOnAction(e->{String name=editName.getText(),handle=editHandle;var birth=editBirth.getValue();int priority=editPriority.getValue(),revision=editRevision;char[] secret=take(pin);runner.run(()->{try{checkEdit(handle,revision);return service.submit("PROFILE",name,birth,priority,secret,new char[0],null,null);}finally{Arrays.fill(secret,'\0');}},this::done);});
  choosePhoto.setOnAction(e->{var chooser=new javafx.stage.FileChooser();chooser.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("Ảnh JPEG/PNG","*.jpg","*.jpeg","*.png"));var file=chooser.showOpenDialog(getScene().getWindow());if(file!=null)runner.run(()->PhotoPreparation.prepare(file.toPath()),bytes->{if(directPhoto!=null)Arrays.fill(directPhoto,(byte)0);directPhoto=bytes;photoSelection.setText(file.getName()+" · "+bytes.length+" byte");});});
  savePhoto.setOnAction(e->{String handle=editHandle;int revision=editRevision;byte[] photo=directPhoto==null?null:directPhoto.clone();char[] secret=take(pin);runner.run(()->{try{checkEdit(handle,revision);return service.submit("PHOTO",null,null,0,secret,new char[0],photo,null);}finally{Arrays.fill(secret,'\0');if(photo!=null)Arrays.fill(photo,(byte)0);}},this::done);});
  refresh.setOnAction(e->runner.run(backend::operationRequests,list->{requests.getItems().setAll(list);message.setText("Có "+list.size()+" phiếu hồ sơ/ảnh của nhân viên này (tối đa 100).");}));
  load.setOnAction(e->{try{UUID id=UUID.fromString(ticket.getText().trim());runner.run(()->backend.claimOperation(id),this::showPreview);}catch(IllegalArgumentException ex){message.setText("Mã phiếu phải là UUID.");}});
  apply.setOnAction(e->{if(selected==null)return;UUID id=selected.id();char[] secret=take(pin);runner.run(()->service.submit("PROFILE",null,null,0,secret,new char[0],null,id),this::done);});
  change.setOnAction(e->{char[] old=take(pin),next=take(newPin),again=take(repeatPin);if(!Arrays.equals(next,again)){Arrays.fill(old,'\0');Arrays.fill(next,'\0');Arrays.fill(again,'\0');message.setText("Hai PIN mới không khớp.");return;}Arrays.fill(again,'\0');runner.run(()->service.submit("PIN",null,null,0,old,next,null,null),this::done);});
  recover.setOnAction(e->{char[] secret=take(pin);runner.run(()->service.recover(secret),this::done);});setBusy(false);
 }
 private char[] take(PasswordField f){char[] p=f.getText().toCharArray();f.clear();return p;}
 private void showPreview(CardOperation o){selected=o;preview.setText("Phiếu: "+o.id()+"\nLoại: "+o.kind()+" · phiên bản gốc: "+o.expectedRevision()+"\n"+(o.kind().equals("PROFILE")?"Họ tên: "+o.fullName()+" · ngày sinh: "+o.birthDate()+" · ưu tiên: "+o.priorityCode():"Ảnh đính kèm: "+o.photoLength()+" byte")+"\nTrạng thái: "+o.status());}
 private void checkEdit(String handle,int revision)throws Exception{if(handle==null||!handle.equals(card.identity().cardHandle())||card.metadata().revision()!=revision)throw new IllegalStateException("Thẻ hoặc hồ sơ đã đổi. Đọc lại trước khi sửa.");}
 private void done(CardOperation o){editHandle=null;message.setText("Đã xác nhận "+o.kind()+" · phiếu "+o.id()+" · phiên bản "+(o.expectedRevision()+1)+". Nhập lại PIN để đọc; nếu đổi PIN dùng PIN mới.");selected=null;preview.setText("Đã hoàn tất phiếu; làm mới danh sách để nhận công việc tiếp theo.");}
 public void session(BackendClient b,IssuanceJournal journal){clearSecrets();backend=b;service=b==null?null:new MaintenanceService(card,b,journal);message.setText(b==null?"Cần đăng nhập quầy.":"Chọn phiếu hồ sơ/ảnh từ website hoặc đọc thẻ/đổi PIN trực tiếp.");setBusy(false);}
 public void setBusy(boolean busy){boolean ready=service!=null,connected=card.state()!=ConnectionState.DISCONNECTED&&card.state()!=ConnectionState.CONNECTED;for(var n:getChildren())n.setDisable(busy||!ready);message.setDisable(false);read.setDisable(busy||!ready||!connected);apply.setDisable(busy||!ready||!connected||selected==null);change.setDisable(busy||!ready||!connected);recover.setDisable(busy||!ready||!connected);saveProfile.setDisable(busy||!ready||!connected||editHandle==null);savePhoto.setDisable(busy||!ready||!connected||editHandle==null||directPhoto==null);}
 public void clearSecrets(){pin.clear();newPin.clear();repeatPin.clear();editHandle=null;editName.clear();editBirth.setValue(null);editPriority.setValue(0);if(directPhoto!=null)Arrays.fill(directPhoto,(byte)0);directPhoto=null;photoSelection.setText("Chưa chọn ảnh.");image.setImage(null);profile.setText("Chưa đọc thẻ.");ticket.clear();requests.getItems().clear();selected=null;preview.setText("Chọn phiếu web hoặc đọc thẻ để sửa trực tiếp.");}
 public void failure(String text){pin.clear();newPin.clear();repeatPin.clear();message.setText(text+" Nếu đã ghi, giữ thẻ/journal và đối chiếu; không tự lặp thao tác.");}
}
