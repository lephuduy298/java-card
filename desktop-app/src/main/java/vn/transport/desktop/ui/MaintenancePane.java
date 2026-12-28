package vn.transport.desktop.ui;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.image.*;
import javafx.scene.Group;
import javafx.scene.shape.SVGPath;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.util.StringConverter;
import java.io.ByteArrayInputStream;
import java.time.format.DateTimeFormatter;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.model.ConnectionState;
import vn.transport.desktop.model.PassState;
import vn.transport.desktop.model.PassCalendar;
import vn.transport.desktop.persistence.IssuanceJournal;
import static vn.transport.desktop.ui.ServiceUi.NoticeKind.*;

public final class MaintenancePane extends VBox {
 private final CardClient card;private final BackgroundRunner runner;private MaintenanceService service;private BackendClient backend;
 private final TextField ticket=new TextField();private final Label profile=new Label("Chưa đọc thẻ."),message=new Label("Đăng nhập ở phần Phiên thiết bị."),preview=new Label("Hồ sơ và ảnh được chuẩn bị trên website.");
 private final Label cardNumber=new Label("—"),birthDate=new Label("—"),category=new Label("—"),phoneNumber=new Label("—");
 private final Label balance=new Label("***"),walletHint=new Label(),passName=new Label("Chưa đọc thẻ."),passRoutes=new Label(),passDates=new Label(),passStatus=new Label();
 private final VBox passBookings=new VBox(12);
 private final ToggleButton revealBalance=new ToggleButton();private Integer currentBalance;
 private static final DateTimeFormatter BIRTH_DATE=DateTimeFormatter.ofPattern("dd/MM/uuuu");
 private final PasswordField pin=new PasswordField(),oldPin=new PasswordField(),newPin=new PasswordField(),repeatPin=new PasswordField();
 private final Button verifyOldPin=new Button("Xác thực PIN cũ");
 private MaintenanceService.PinChangeContext verifiedPin;private boolean busy;private CustomerCardSession customer;private Runnable pinChanged=()->{};private Accordion sections;private TitledPane webSection,pinSection;
 private final ComboBox<CardOperation> requests=new ComboBox<>();private final ImageView image=new ImageView();
 private final TextField editName=new TextField();private final DatePicker editBirth=new DatePicker();private final Label editPriority=new Label("—");
 private final Button saveProfile=new Button("Lưu hồ sơ tại quầy"),choosePhoto=new Button("Chọn ảnh tại quầy"),savePhoto=new Button("Ghi ảnh đã chọn");private final Label photoSelection=new Label("Chưa chọn ảnh.");
 private byte[] directPhoto;private String editHandle;private int editRevision,originalPriority=-1;
 private record EditRead(MaintenanceService.Readback data,String handle,MaintenanceService.Overview overview){EditRead(MaintenanceService.Readback data,String handle){this(data,handle,null);}}
 private final Button read=new Button("Xác thực và đọc đầy đủ"),refresh=new Button("Tải phiếu hồ sơ/ảnh"),load=new Button("Xem phiếu cập nhật"),apply=new Button("Thực hiện phiếu web"),change=new Button("Đổi PIN"),recover=new Button("Đối chiếu cập nhật");private CardOperation selected;
 public MaintenancePane(CardClient card,BackgroundRunner runner){this.card=card;this.runner=runner;setSpacing(10);setPadding(new Insets(16));
  pin.setId("maintenance-pin");oldPin.setId("old-pin");verifyOldPin.setId("verify-old-pin");newPin.setId("new-pin");repeatPin.setId("repeat-pin");ticket.setId("operation-request-id");message.setId("maintenance-result");profile.setId("read-profile");read.setId("read-full-profile");change.setId("change-pin");recover.setId("recover-operation");load.setId("load-operation-request");apply.setId("apply-operation-request");
  pin.setPromptText("Chủ thẻ nhập PIN hiện tại: 6 chữ số");oldPin.setPromptText("PIN cũ: 6 chữ số");newPin.setPromptText("PIN mới: 6 chữ số");repeatPin.setPromptText("Nhập lại PIN mới");ticket.setPromptText("UUID phiếu hồ sơ hoặc ảnh từ website");
  requests.setMaxWidth(Double.MAX_VALUE);requests.setConverter(new StringConverter<>(){public String toString(CardOperation o){return o==null?"":o.kind()+" — "+o.id();}public CardOperation fromString(String s){return null;}});
  ticket.textProperty().addListener((o,a,b)->{selected=null;apply.setDisable(true);});requests.setOnAction(e->{if(requests.getValue()!=null){ticket.setText(requests.getValue().id().toString());showPreview(requests.getValue());}});
  image.setPreserveRatio(true);for(Label l:new Label[]{profile,message,preview,cardNumber,birthDate,category})l.setWrapText(true);
  getStyleClass().add("service-page");setPadding(new Insets(22));setSpacing(18);
  ServiceUi.pin(pin,"PIN đọc và cập nhật hồ sơ");ServiceUi.pin(oldPin,"PIN cũ");ServiceUi.pin(newPin,"PIN mới");ServiceUi.pin(repeatPin,"Nhập lại PIN mới");
  newPin.setPromptText("6 chữ số, khác PIN cũ");
  ServiceUi.textInput(editName,"Họ tên khách hàng");ServiceUi.textInput(ticket,"Mã phiếu cập nhật");message.getStyleClass().add("notice");ServiceUi.feedback(message);
  for(Button button:java.util.List.of(saveProfile,change,verifyOldPin,apply))ServiceUi.primary(button);
  editName.setId("edit-name");editBirth.setId("edit-birth");editPriority.setId("edit-priority");editPriority.setAccessibleText("Đối tượng (chỉ xem)");saveProfile.setId("save-profile");choosePhoto.setId("upload-photo");savePhoto.setId("save-photo");
  image.setFitWidth(88);image.setFitHeight(110);
  Label photoHint=ServiceUi.text("Chưa có ảnh","muted");photoHint.visibleProperty().bind(image.imageProperty().isNull());photoHint.managedProperty().bind(photoHint.visibleProperty());
  StackPane photoFrame=new StackPane(image,photoHint);photoFrame.getStyleClass().addAll("photo-frame","profile-photo");photoFrame.setMinSize(106,128);photoFrame.setPrefSize(106,128);photoFrame.setMaxSize(106,128);
  profile.getStyleClass().add("card-holder-name");profile.setMinWidth(0);profile.setMaxWidth(Double.MAX_VALUE);
  cardNumber.setId("profile-card-number");birthDate.setId("profile-birth-date");category.setId("profile-category");category.getStyleClass().add("profile-category");
  HBox nameRow=new HBox(12,profile,read);nameRow.setAlignment(Pos.TOP_LEFT);HBox.setHgrow(profile,Priority.ALWAYS);read.setMinWidth(Region.USE_PREF_SIZE);
  GridPane facts=new GridPane();facts.setHgap(18);facts.setVgap(10);
  ColumnConstraints labels=new ColumnConstraints(),values=new ColumnConstraints();values.setHgrow(Priority.ALWAYS);values.setMinWidth(0);facts.getColumnConstraints().addAll(labels,values);
  Label[] factValues={cardNumber,birthDate,category,phoneNumber};String[] factTitles={"Mã thẻ","Ngày sinh","Đối tượng","Số điện thoại"};
  for(int i=0;i<factValues.length;i++){Label value=factValues[i];value.getStyleClass().add("profile-value");value.setMinWidth(0);facts.add(ServiceUi.text(factTitles[i],"field-label"),0,i);facts.add(value,1,i);}
  cardNumber.setMaxWidth(Double.MAX_VALUE);
  VBox identity=new VBox(14,nameRow,facts);identity.setMinWidth(0);HBox.setHgrow(identity,Priority.ALWAYS);
  HBox customerInfo=new HBox(20,photoFrame,identity);customerInfo.setAlignment(Pos.TOP_LEFT);
  read.setText("Làm mới");saveProfile.setText("Lưu thông tin");choosePhoto.setText("Chọn ảnh");savePhoto.setText("Lưu ảnh");verifyOldPin.setText("Xác thực");
  balance.setId("profile-balance");balance.getStyleClass().add("balance-display");revealBalance.setId("profile-balance-toggle");revealBalance.getStyleClass().add("balance-visibility-button");
  SVGPath eye=new SVGPath();eye.setContent("M1 9 C5 2 13 2 17 9 C13 16 5 16 1 9 Z M12 9 A3 3 0 1 1 6 9 A3 3 0 1 1 12 9");eye.getStyleClass().add("balance-eye-shape");
  SVGPath slash=new SVGPath();slash.setContent("M2 2 L16 16");slash.getStyleClass().add("balance-eye-shape");slash.visibleProperty().bind(revealBalance.selectedProperty().not());
  Group icon=new Group(eye,slash);icon.setMouseTransparent(true);revealBalance.setGraphic(icon);revealBalance.selectedProperty().addListener((o,a,b)->updateBalance());
  HBox balanceLine=new HBox(10,balance,revealBalance);balanceLine.setAlignment(Pos.CENTER_LEFT);
  walletHint.getStyleClass().add("muted");walletHint.setWrapText(true);walletHint.visibleProperty().bind(walletHint.textProperty().isNotEmpty());walletHint.managedProperty().bind(walletHint.visibleProperty());
  VBox walletSummary=new VBox(5,ServiceUi.text("Số dư","field-label"),balanceLine,walletHint);
  passName.setId("profile-pass-name");passRoutes.setId("profile-pass-routes");passDates.setId("profile-pass-dates");passStatus.setId("profile-pass-status");
  passName.getStyleClass().add("profile-pass-name");passStatus.getStyleClass().add("profile-pass-status");passRoutes.getStyleClass().add("muted");passDates.getStyleClass().add("muted");
  for(Label label:new Label[]{passName,passRoutes,passDates,passStatus}){label.setWrapText(true);label.visibleProperty().bind(label.textProperty().isNotEmpty());label.managedProperty().bind(label.visibleProperty());}
  passBookings.setId("profile-pass-bookings");passBookings.visibleProperty().bind(javafx.beans.binding.Bindings.isNotEmpty(passBookings.getChildren()));passBookings.managedProperty().bind(passBookings.visibleProperty());
  VBox passSummary=new VBox(6,ServiceUi.text("Gói đã đăng ký","field-label"),passName,passRoutes,passDates,passStatus,passBookings);
  VBox readCard=ServiceUi.card("",ServiceUi.field("PIN thẻ",pin),customerInfo,new Separator(),ServiceUi.columns(walletSummary,passSummary));readCard.getStyleClass().add("profile-summary");clearFinancialSummary();
  VBox editCard=new VBox(12,ServiceUi.field("Họ tên",editName),ServiceUi.field("Ngày sinh",ServiceUi.date(editBirth,"Ngày sinh")),ServiceUi.field("Đối tượng",editPriority),ServiceUi.full(saveProfile),ServiceUi.actions(choosePhoto,savePhoto),photoSelection);
  TitledPane editSection=ServiceUi.details("Sửa thông tin",editCard);editSection.setId("edit-profile-section");
  TitledPane profileSection=new TitledPane("Thông tin thẻ",new VBox(12,readCard,editSection));profileSection.setAnimated(false);
  VBox oldCard=ServiceUi.card("",ServiceUi.field("PIN cũ",oldPin),ServiceUi.full(verifyOldPin));
  VBox newCard=ServiceUi.card("",ServiceUi.field("PIN mới",newPin),ServiceUi.field("Nhập lại PIN mới",repeatPin),ServiceUi.full(change));
  pinSection=new TitledPane("Đổi mã PIN",ServiceUi.columns(oldCard,newCard));pinSection.setId("pin-change-section");pinSection.setAnimated(false);
  VBox requestCard=ServiceUi.card("Phiếu từ website",refresh,requests,ServiceUi.field("Mã phiếu",ticket),load,preview,apply,recover);
  TitledPane requestsSection=new TitledPane("03   Phiếu cập nhật & đối chiếu",requestCard);requestsSection.setAnimated(false);
  sections=new Accordion(profileSection,pinSection,requestsSection);webSection=requestsSection;sections.setExpandedPane(profileSection);
  getChildren().addAll(message,sections);
  read.setOnAction(e->{clearPinChange();clearFinancialSummary();char[] secret=take(pin);runner.run(()->{try{String handle=card.identity().cardHandle();var overview=service.overview(secret);return new EditRead(overview.card(),handle,overview);}finally{Arrays.fill(secret,'\0');}},this::showReadback);});
  saveProfile.setOnAction(e->{clearPinChange();String name=editName.getText(),handle=editHandle;var birth=editBirth.getValue();int priority=originalPriority,revision=editRevision;char[] secret=take(pin);runner.run(()->{try{checkEdit(handle,revision);return service.submit("PROFILE",name,birth,priority,secret,new char[0],null,null);}finally{Arrays.fill(secret,'\0');}},this::done);});
  choosePhoto.setOnAction(e->{clearPinChange();var chooser=new javafx.stage.FileChooser();chooser.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("Ảnh JPEG/PNG","*.jpg","*.jpeg","*.png"));var file=chooser.showOpenDialog(getScene().getWindow());if(file!=null)runner.run(()->PhotoPreparation.prepare(file.toPath()),bytes->{if(directPhoto!=null)Arrays.fill(directPhoto,(byte)0);directPhoto=bytes;photoSelection.setText(file.getName());});});
  savePhoto.setOnAction(e->{clearPinChange();String handle=editHandle;int revision=editRevision;byte[] photo=directPhoto==null?null:directPhoto.clone();char[] secret=take(pin);runner.run(()->{try{checkEdit(handle,revision);return service.submit("PHOTO",null,null,0,secret,new char[0],photo,null);}finally{Arrays.fill(secret,'\0');if(photo!=null)Arrays.fill(photo,(byte)0);}},this::done);});
  refresh.setOnAction(e->runner.run(backend::operationRequests,list->{requests.getItems().setAll(list);message.setText("Có "+list.size()+" phiếu hồ sơ/ảnh của nhân viên này (tối đa 100).");}));
  load.setOnAction(e->{try{UUID id=UUID.fromString(ticket.getText().trim());runner.run(()->backend.claimOperation(id),this::showPreview);}catch(IllegalArgumentException ex){ServiceUi.result(message,"Mã phiếu phải là UUID.",ERROR);}});
  apply.setOnAction(e->{if(selected==null)return;clearPinChange();UUID id=selected.id();char[] secret=take(pin);runner.run(()->service.submit("PROFILE",null,null,0,secret,new char[0],null,id),this::done);});
  oldPin.textProperty().addListener((o,a,b)->{invalidatePinChange();updatePinControls();});
  newPin.textProperty().addListener((o,a,b)->updatePinControls());repeatPin.textProperty().addListener((o,a,b)->updatePinControls());
  verifyOldPin.setOnAction(e->{invalidatePinChange();char[] secret=oldPin.getText().toCharArray();runner.run(()->service.verifyPinForChange(secret),verified->{verifiedPin=verified;ServiceUi.result(message,"PIN cũ chính xác. Nhập PIN mới và nhập lại PIN mới để đổi.",SUCCESS);});});
  change.setOnAction(e->{var verified=verifiedPin;if(verified==null){ServiceUi.result(message,"Xác thực PIN cũ trước khi đổi PIN.",ERROR);return;}char[] next=take(newPin),again=take(repeatPin);if(!Arrays.equals(next,again)){Arrays.fill(next,'\0');Arrays.fill(again,'\0');ServiceUi.result(message,"Hai PIN mới không khớp.",ERROR);return;}Arrays.fill(again,'\0');char[] previous=oldPin.getText().toCharArray();try{MaintenanceService.validatePinChange(previous,next);}catch(IllegalArgumentException ex){Arrays.fill(next,'\0');ServiceUi.result(message,ex.getMessage(),ERROR);return;}finally{Arrays.fill(previous,'\0');}char[] old=take(oldPin);invalidatePinChange();runner.run(()->service.changePin(verified,old,next),this::done);});
  recover.setOnAction(e->{clearPinChange();char[] secret=take(pin);runner.run(()->service.recover(secret),this::done);});setBusy(false);
 }
 private void invalidatePinChange(){verifiedPin=null;newPin.clear();repeatPin.clear();}
 public void clearPinChange(){oldPin.clear();invalidatePinChange();}
 public void readCustomerCard(){sections.setExpandedPane(sections.getPanes().getFirst());read.fire();}
 public void showPinChange(){clearPinChange();sections.setExpandedPane(pinSection);}
 private void updatePinControls(){
  boolean available=!busy&&service!=null&&card.state()!=ConnectionState.DISCONNECTED&&card.state()!=ConnectionState.CONNECTED&&card.state()!=ConnectionState.PIN_BLOCKED;
  oldPin.setDisable(!available);verifyOldPin.setDisable(!available||!oldPin.getText().matches("[0-9]{6}"));
  boolean unlocked=available&&verifiedPin!=null;newPin.setDisable(!unlocked);repeatPin.setDisable(!unlocked);change.setDisable(!unlocked||newPin.getText().isEmpty()||repeatPin.getText().isEmpty());
 }
 public void useCustomer(CustomerCardSession session,Runnable onPinChanged){customer=session;pinChanged=onPinChanged;ServiceUi.hidden(pin.getParent());read.setText("Làm mới");sections.getPanes().remove(webSection);}
 public void present(String handle,MaintenanceService.Readback data){showReadback(new EditRead(data,handle));}
 private static String priorityName(int value){return value>=0&&value<=3?new String[]{"Bình thường","Học sinh","Sinh viên","Người cao tuổi"}[value]:"—";}
 private void showReadback(EditRead observed){var r=observed.data();editHandle=observed.handle();editRevision=r.metadata().revision();originalPriority=r.profile().priorityCode();editName.setText(r.profile().name());editBirth.setValue(r.profile().birthDate());editPriority.setText(priorityName(originalPriority));profile.setText(r.profile().name());cardNumber.setText(r.profile().cardId());birthDate.setText(r.profile().birthDate()==null?"—":BIRTH_DATE.format(r.profile().birthDate()));category.setText(priorityName(originalPriority));phoneNumber.setText(Objects.toString(r.profile().phoneNumber(),"Chưa có"));image.setImage(r.photo().length==0?null:new Image(new ByteArrayInputStream(r.photo())));showFinancialSummary(observed.overview());message.setText(customer==null?"Nhập lại PIN trước khi lưu thay đổi.":"");}
 public void hideBalance(){revealBalance.setSelected(false);updateBalance();}
 private void updateBalance(){
  boolean visible=currentBalance!=null&&revealBalance.isSelected();balance.setText(visible?String.format(Locale.forLanguageTag("vi-VN"),"%,d đ",currentBalance):"***");
  balance.setAccessibleText(visible?"Số dư: "+balance.getText():"Số dư đang ẩn");String action=visible?"Ẩn số dư":"Hiện số dư";revealBalance.setAccessibleText(action);revealBalance.setTooltip(new Tooltip(currentBalance==null?"Chưa đọc được số dư":action));
 }
 private void clearFinancialSummary(){currentBalance=null;hideBalance();revealBalance.setDisable(true);walletHint.setText("");walletHint.setTooltip(null);passName.setText("Chưa đọc thẻ.");passName.setTooltip(null);passRoutes.setText("");passDates.setText("");passStatus.setText("");passBookings.getChildren().clear();}
 private void showFinancialSummary(MaintenanceService.Overview overview){
  clearFinancialSummary();if(overview==null)return;
  currentBalance=overview.wallet()==null?null:overview.wallet().balance();updateBalance();revealBalance.setDisable(busy||currentBalance==null);
  if(overview.wallet()==null){walletHint.setText("Chưa đọc được ví. Chọn Làm mới.");walletHint.setTooltip(new Tooltip(overview.walletIssue()));}
  showPass(overview.pass());if(overview.pass()==null)passName.setTooltip(new Tooltip(overview.passIssue()));
 }
 private void showPass(PassState pass){
  if(pass==null){passName.setText("Chưa đọc được gói vé.");return;}
  if(pass.periods().size()>1){passName.setText("");var today=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));for(var p:pass.periods()){var title=ServiceUi.text(PassCalendar.name(p.scope())+" · "+PassCalendar.status(p,today),"field-label");var dates=ServiceUi.text(BIRTH_DATE.format(p.start())+" – "+BIRTH_DATE.format(p.end()),"muted");passBookings.getChildren().add(new VBox(4,title,dates));}return;}
  if(pass.passScope()==0){passName.setText("Chưa đăng ký gói vé");return;}
  passName.setText(PassCalendar.name(pass.passScope()));
  passRoutes.setText(switch(pass.passScope()){case 1->"Xe buýt";case 2->"Tàu điện";default->"Xe buýt · Tàu điện";});
  passDates.setText(BIRTH_DATE.format(pass.passStart())+" – "+BIRTH_DATE.format(pass.passEnd()));
  LocalDate today=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));boolean expired=today.isAfter(pass.passEnd()),pending=today.isBefore(pass.passStart());
  passStatus.setText(expired?"Hết hạn":pending?"Chưa có hiệu lực":"Đang hiệu lực");passStatus.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("expired"),expired);passStatus.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("pending"),pending);
 }
 private char[] take(PasswordField f){if(customer!=null&&f==pin)return customer.copyPin();char[] p=f.getText().toCharArray();f.clear();return p;}
 private void showPreview(CardOperation o){selected=o;preview.setText("Phiếu: "+o.id()+"\nLoại: "+o.kind()+"\n"+(o.kind().equals("PROFILE")?"Họ tên: "+o.fullName()+" · ngày sinh: "+o.birthDate()+" · ưu tiên: "+o.priorityCode():"Có ảnh đính kèm.")+"\nTrạng thái: "+o.status());}
 private void checkEdit(String handle,int revision)throws Exception{if(handle==null||!handle.equals(card.identity().cardHandle())||card.metadata().revision()!=revision)throw new IllegalStateException("Thẻ hoặc hồ sơ đã đổi. Đọc lại trước khi sửa.");}
 private void done(CardOperation o){clearPinChange();editHandle=null;ServiceUi.result(message,"Đã xác nhận "+o.kind()+" · phiếu "+o.id()+". Nhập lại PIN để đọc; nếu đổi PIN dùng PIN mới.",SUCCESS);selected=null;preview.setText("Đã hoàn tất phiếu; làm mới danh sách để nhận công việc tiếp theo.");if(customer!=null){ServiceUi.result(message,"Đã cập nhật thông tin thẻ.",SUCCESS);if(o.kind().equals("PIN"))pinChanged.run();}}
 public void session(BackendClient b,IssuanceJournal journal){clearSecrets();backend=b;service=b==null?null:new MaintenanceService(card,b,journal);ServiceUi.result(message,b==null?"Điểm dịch vụ chưa sẵn sàng.":"",ERROR);setBusy(false);}
 public void setBusy(boolean busy){this.busy=busy;boolean ready=service!=null,connected=card.state()!=ConnectionState.DISCONNECTED&&card.state()!=ConnectionState.CONNECTED;for(var n:getChildren())n.setDisable(busy||!ready);message.setDisable(false);read.setDisable(busy||!ready||!connected);revealBalance.setDisable(busy||!ready||currentBalance==null);apply.setDisable(busy||!ready||!connected||selected==null);change.setDisable(busy||!ready||!connected);recover.setDisable(busy||!ready||!connected);saveProfile.setDisable(busy||!ready||!connected||editHandle==null);savePhoto.setDisable(busy||!ready||!connected||editHandle==null||directPhoto==null);updatePinControls();}
 public void clearSecrets(){pin.clear();clearPinChange();clearFinancialSummary();editHandle=null;originalPriority=-1;editName.clear();editBirth.setValue(null);editPriority.setText("—");if(directPhoto!=null)Arrays.fill(directPhoto,(byte)0);directPhoto=null;photoSelection.setText("Chưa chọn ảnh.");image.setImage(null);profile.setText("Chưa đọc thẻ.");phoneNumber.setText("—");cardNumber.setText("—");birthDate.setText("—");category.setText("—");ticket.clear();requests.getItems().clear();selected=null;preview.setText("Chọn phiếu web hoặc đọc thẻ để sửa trực tiếp.");}
 public void failure(String text){pin.clear();clearPinChange();hideBalance();ServiceUi.result(message,text,ERROR);}
}
