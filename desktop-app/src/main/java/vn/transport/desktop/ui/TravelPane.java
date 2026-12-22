package vn.transport.desktop.ui;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.util.StringConverter;
import java.time.*;
import java.util.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.model.*;
import vn.transport.desktop.persistence.IssuanceJournal;
import static vn.transport.desktop.ui.ServiceUi.NoticeKind.*;

public final class TravelPane extends VBox {
 private final CardClient card;private final BackgroundRunner runner;private BackendClient backend;private TravelService service;
 private CustomerCardSession customer;private TravelService.Readback lastRead;private TravelIntent fallback;private String role="";private final boolean stationMode;
 private final PasswordField pin=new PasswordField();private final DatePicker date=new DatePicker(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")));
 private final ComboBox<Integer> route=new ComboBox<>(),station=new ComboBox<>(),scope=new ComboBox<>();private final CheckBox paid=new CheckBox();
 private final Label device=new Label("Chưa kiểm tra vai trò thiết bị."),state=new Label("Chưa đọc ví/vé."),message=new Label();
 private final Button context=new Button("Kiểm tra quyền thiết bị"),read=new Button("Xác thực và đọc ví/vé"),trip=new Button("Xác nhận lượt đi"),renew=new Button("Mua / gia hạn 30 ngày"),payWallet=new Button("Đồng ý trả bằng ví cho lượt vừa bị từ chối"),recover=new Button("Đối chiếu / tiếp tục giao dịch vé"),requests=new Button("Tải yêu cầu đối chiếu từ web");
 public TravelPane(CardClient card,BackgroundRunner runner){
  this(card,runner,"");
 }
 public TravelPane(CardClient card,BackgroundRunner runner,String mode){
  this.card=card;this.runner=runner;stationMode=mode.equals("TRAM_XE_BUYT")||mode.equals("TRAM_TAU_DIEN");setSpacing(10);setPadding(new Insets(16));pin.setPromptText("PIN hiện tại, 6 chữ số");
  pin.setId("travel-pin");date.setId("travel-date");route.setId("travel-route");station.setId("travel-station");scope.setId("pass-scope");paid.setId("pass-fee-confirmed");context.setId("travel-context");read.setId("read-travel-state");trip.setId("validate-trip");renew.setId("renew-pass");payWallet.setId("confirm-wallet-fallback");recover.setId("recover-travel");state.setId("travel-state");message.setId("travel-result");
  route.getItems().setAll(1,2);route.setValue(1);station.getItems().setAll(1,2,3);station.setValue(1);scope.getItems().setAll(1,2,3);scope.setValue(1);
  StringConverter<Integer> names=new StringConverter<>(){public String toString(Integer n){return n==null?"":n==1?"B01 — Xe buýt":n==2?"M01 — Tàu điện":"B01 + M01";}public Integer fromString(String s){return null;}};route.setConverter(names);scope.setConverter(names);
  for(Label l:new Label[]{device,state,message})l.setWrapText(true);payWallet.setWrapText(true);feeLabel();
  getStyleClass().add("service-page");setPadding(new Insets(22));setSpacing(18);
  ServiceUi.pin(pin,"PIN xác thực ví và vé");pin.setPromptText("PIN hiện tại, 6 chữ số");message.getStyleClass().add("notice");ServiceUi.feedback(message);paid.setWrapText(true);
  for(Button button:java.util.List.of(trip,renew,payWallet))ServiceUi.primary(button);renew.setText("Mua / gia hạn");payWallet.setText("Thanh toán bằng ví");
  if(!mode.isEmpty()&&!mode.equals("QUAY_DICH_VU")){route.getItems().setAll(mode.equals("TRAM_XE_BUYT")?1:2);route.setValue(mode.equals("TRAM_XE_BUYT")?1:2);}
  VBox readCard=ServiceUi.card("Thẻ",ServiceUi.field("PIN thẻ",pin),read,state,context,device);
  if(stationMode){ServiceUi.hidden(pin.getParent());read.setText("Đọc thẻ");ServiceUi.hidden(requests);setId(mode.equals("TRAM_XE_BUYT")?"bus-station-pane":"metro-station-pane");}
  VBox routeOptions=new VBox(8,ServiceUi.text("Tuyến","field-label"),ServiceUi.choices(route,names::toString));if(stationMode)ServiceUi.hidden(routeOptions);
  VBox tripCard=ServiceUi.card("Lượt đi",routeOptions,ServiceUi.text("Chọn trạm","field-label"),ServiceUi.choices(station,value->"Trạm "+value),ServiceUi.full(trip),payWallet);
  VBox renewCard=ServiceUi.card("Vé 30 ngày",ServiceUi.choices(scope,value->names.toString(value)+"\n"+money(TravelService.fee(value))),paid,ServiceUi.full(renew));
  VBox transactionCard=new VBox(16,tripCard,renewCard);
  if(!mode.isEmpty()){ServiceUi.hidden(context);ServiceUi.hidden(device);if(mode.equals("QUAY_DICH_VU"))ServiceUi.hidden(tripCard);else ServiceUi.hidden(renewCard);}
  String pageTitle=mode.equals("QUAY_DICH_VU")?"Vé tháng":mode.equals("TRAM_XE_BUYT")?"Trạm xe buýt":mode.equals("TRAM_TAU_DIEN")?"Trạm tàu điện":"Vé lượt & vé tháng";
  getChildren().addAll(ServiceUi.heading("",pageTitle,""),message,ServiceUi.columns(readCard,transactionCard),ServiceUi.details("Tùy chọn giao dịch",new VBox(10,ServiceUi.field("Ngày giao dịch",ServiceUi.date(date,"Ngày giao dịch")),recover,requests)));
  for(var control:java.util.List.of(route,station,scope)){ServiceUi.hidden(control);getChildren().add(control);}
  context.setOnAction(e->runner.run(backend::terminalContext,c->{role=c.path("role").asText();device.setText("Thiết bị "+c.path("terminalId").asText()+" · "+role);if(role.equals("TRAM_TAU_DIEN"))route.setValue(2);else if(role.equals("TRAM_XE_BUYT"))route.setValue(1);}));
  read.setOnAction(e->{char[] secret=take();runner.run(()->stationMode?service.readStation():service.read(secret),r->{lastRead=r;fallback=null;showState();ServiceUi.result(message,!stationMode&&customer==null?"Nhập lại PIN trước thao tác tiếp theo.":"",INFO);});});
  trip.setOnAction(e->submit(false));renew.setOnAction(e->submit(true));
  payWallet.setOnAction(e->{TravelIntent original=fallback;if(original==null)return;fallback=null;char[] secret=take();runner.run(()->stationMode?service.submitTrip(original.cardHandle(),original.route(),original.station(),original.date(),true):service.submit(original.cardHandle(),"TRIP",original.route(),original.station(),original.date(),true,false,secret),this::done);});
  recover.setOnAction(e->{char[] secret=take();runner.run(()->stationMode?service.recoverTrip():service.recover(secret),this::done);});
  requests.setOnAction(e->runner.run(backend::reconciliationRequests,rows->{var list=rows.isArray()?rows:rows.path("items");StringBuilder text=new StringBuilder("Yêu cầu từ web (thực hiện bằng journal trên máy gốc):\n");for(var item:list)text.append(item.path("kind").asText()).append(" · ").append(item.path("operationId").asText()).append(" · ").append(item.path("reason").asText()).append('\n');message.setText(text.toString());}));
  scope.setOnAction(e->{paid.setSelected(false);feeLabel();});route.setOnAction(e->{fallback=null;payWallet.setVisible(false);payWallet.setManaged(false);});date.valueProperty().addListener((o,a,b)->{fallback=null;payWallet.setVisible(false);payWallet.setManaged(false);});setBusy(false);
 }
 private char[] take(){if(stationMode)return new char[0];if(customer!=null)return customer.copyPin();char[] value=pin.getText().toCharArray();pin.clear();return value;}
 private String money(int value){return String.format(Locale.forLanguageTag("vi-VN"),"%,d đ",value);}
 private void feeLabel(){paid.setText("Đã thu tiền vé: "+money(TravelService.fee(scope.getValue())));}
 private void showState(){var p=lastRead.pass();state.setText("Số dư: "+money(lastRead.wallet().balance())+"\nVé tháng: "+(p.passScope()==0?"Chưa có":scope.getConverter().toString(p.passScope())+" · "+p.passStart()+" đến "+p.passEnd()));}
 private void submit(boolean renewal){char[] secret=take();try{
  if(lastRead==null)throw new IllegalStateException("Đọc đúng thẻ trước khi ghi.");String handle=lastRead.cardHandle();LocalDate day=date.getValue();int selected=renewal?scope.getValue():route.getValue(),stop=renewal?0:station.getValue();boolean fee=renewal&&paid.isSelected();fallback=null;
  runner.run(()->stationMode?service.submitTrip(handle,selected,stop,day,false):service.submit(handle,renewal?"RENEW":"TRIP",selected,stop,day,false,fee,secret),this::done);
 }catch(RuntimeException e){Arrays.fill(secret,'\0');failure(e.getMessage());}}
 private void done(TravelIntent result){
  lastRead=new TravelService.Readback(result.cardHandle(),new WalletState(result.counter(),result.balanceAfter()),new PassState(result.passScope(),result.passStart(),result.passEnd()));showState();
  fallback=result.kind().equals("TRIP")&&!result.allowWallet()&&result.status().equals("REJECTED")&&Set.of("NO_PASS","EXPIRED","WRONG_ROUTE","NOT_YET_VALID").contains(result.reason())?result:null;
  Map<String,String> reasons=Map.of("OK","Thành công","INSUFFICIENT","Không đủ tiền","NO_PASS","Chưa có vé tháng","EXPIRED","Vé tháng hết hạn","WRONG_ROUTE","Vé tháng sai tuyến","NOT_YET_VALID","Vé tháng chưa đến ngày hiệu lực","SCOPE_CHANGE_ACTIVE","Không đổi gói khi vé cũ còn hiệu lực");
  boolean success=result.status().equals("SUCCESS");message.setTooltip(new Tooltip("Mã giao dịch: "+result.id()));ServiceUi.result(message,reasons.getOrDefault(result.reason(),result.reason())+(success?(result.kind().equals("RENEW")?" · Tiền vé: "+money(result.fee()):" · Cước: "+money(result.charge())):"")+(fallback==null?"":". Chọn Thanh toán bằng ví nếu đồng ý."),success?SUCCESS:ERROR);paid.setSelected(false);
 }
 public void readCustomerCard(){read.fire();}
 public void useCustomer(CustomerCardSession session){customer=session;ServiceUi.hidden(pin.getParent());read.setText("Làm mới");ServiceUi.hidden(requests);}
 public void present(String handle,WalletState wallet,PassState pass){lastRead=new TravelService.Readback(handle,wallet,pass);fallback=null;showState();ServiceUi.result(message,"Chọn gói vé hoặc trạm để tiếp tục.",INFO);}
 public void session(BackendClient b,IssuanceJournal journal){backend=b;service=b==null?null:new TravelService(card,b,journal);role="";clearSecrets();device.setText("Kiểm tra quyền thiết bị sau khi đăng nhập quầy/trạm.");ServiceUi.result(message,b==null?"Điểm dịch vụ chưa sẵn sàng.":"",ERROR);setBusy(false);}
 public void session(BackendClient b,IssuanceJournal journal,String role){session(b,journal);this.role=b==null?"":role;device.setText(b==null?"Đăng nhập thiết bị đúng vai trò.":"Thiết bị "+b.terminalId()+" · "+role);setBusy(false);}
 public void clearSecrets(){pin.clear();lastRead=null;fallback=null;paid.setSelected(false);state.setText("Chưa đọc ví/vé.");payWallet.setVisible(false);payWallet.setManaged(false);}
 public void failure(String text){clearSecrets();ServiceUi.result(message,text+" Giữ đúng thẻ và journal, dùng đối chiếu khi chưa rõ kết quả.",ERROR);}
 public void setBusy(boolean busy){boolean ready=service!=null,stationRole=role.equals("TRAM_XE_BUYT")||role.equals("TRAM_TAU_DIEN");for(var node:getChildren())node.setDisable(busy||!ready);message.setDisable(false);trip.setDisable(busy||!ready||!stationRole||lastRead==null);renew.setDisable(busy||!ready||!role.equals("QUAY_DICH_VU")||lastRead==null);recover.setDisable(busy||!ready);payWallet.setVisible(fallback!=null);payWallet.setManaged(fallback!=null);payWallet.setDisable(busy||!ready||!stationRole||fallback==null);}
}
