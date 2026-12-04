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

public final class TravelPane extends VBox {
 private final CardClient card;private final BackgroundRunner runner;private BackendClient backend;private TravelService service;
 private TravelService.Readback lastRead;private TravelIntent fallback;private String role="";
 private final PasswordField pin=new PasswordField();private final DatePicker date=new DatePicker(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")));
 private final ComboBox<Integer> route=new ComboBox<>(),station=new ComboBox<>(),scope=new ComboBox<>();private final CheckBox paid=new CheckBox();
 private final Label device=new Label("Chưa kiểm tra vai trò thiết bị."),state=new Label("Chưa đọc ví/vé."),message=new Label();
 private final Button context=new Button("Kiểm tra quyền thiết bị"),read=new Button("Xác thực và đọc ví/vé"),trip=new Button("Xác nhận lượt đi"),renew=new Button("Mua / gia hạn 30 ngày"),payWallet=new Button("Đồng ý trả bằng ví cho lượt vừa bị từ chối"),recover=new Button("Đối chiếu / tiếp tục giao dịch vé"),requests=new Button("Tải yêu cầu đối chiếu từ web");
 public TravelPane(CardClient card,BackgroundRunner runner){
  this(card,runner,"");
 }
 public TravelPane(CardClient card,BackgroundRunner runner,String mode){
  this.card=card;this.runner=runner;setSpacing(10);setPadding(new Insets(16));pin.setPromptText("PIN mới cho mỗi thao tác, 6 chữ số");
  pin.setId("travel-pin");date.setId("travel-date");route.setId("travel-route");station.setId("travel-station");scope.setId("pass-scope");paid.setId("pass-fee-confirmed");context.setId("travel-context");read.setId("read-travel-state");trip.setId("validate-trip");renew.setId("renew-pass");payWallet.setId("confirm-wallet-fallback");recover.setId("recover-travel");state.setId("travel-state");message.setId("travel-result");
  route.getItems().setAll(1,2);route.setValue(1);station.getItems().setAll(1,2,3);station.setValue(1);scope.getItems().setAll(1,2,3);scope.setValue(1);
  StringConverter<Integer> names=new StringConverter<>(){public String toString(Integer n){return n==null?"":n==1?"B01 — Xe buýt":n==2?"M01 — Tàu điện":"B01 + M01";}public Integer fromString(String s){return null;}};route.setConverter(names);scope.setConverter(names);
  for(Label l:new Label[]{device,state,message})l.setWrapText(true);payWallet.setWrapText(true);feeLabel();
  getChildren().addAll(new Label("Vé lượt và vé tháng"),new Label("Ngày demo do thiết bị cung cấp, chưa có chữ ký. Vé tháng hợp lệ được ưu tiên; trả bằng ví cần xác nhận riêng."),context,device,new Label("Ngày thực hiện (demo)"),date,pin,read,state,new Separator(),new Label("Qua trạm — chọn tuyến và trạm"),new HBox(10,route,station),trip,payWallet,new Separator(),new Label("Quầy — mua/gia hạn vé tháng"),scope,paid,renew,new Separator(),recover,requests,message);
  if(!mode.isEmpty()){
   context.setVisible(false);context.setManaged(false);
   int start=mode.equals("QUAY_DICH_VU")?10:15,end=mode.equals("QUAY_DICH_VU")?15:20;
   for(int i=start;i<end;i++){getChildren().get(i).setVisible(false);getChildren().get(i).setManaged(false);}
   if(!mode.equals("QUAY_DICH_VU")){route.getItems().setAll(mode.equals("TRAM_XE_BUYT")?1:2);route.setValue(mode.equals("TRAM_XE_BUYT")?1:2);}
  }
  context.setOnAction(e->runner.run(backend::terminalContext,c->{role=c.path("role").asText();device.setText("Thiết bị "+c.path("terminalId").asText()+" · "+role);if(role.equals("TRAM_TAU_DIEN"))route.setValue(2);else if(role.equals("TRAM_XE_BUYT"))route.setValue(1);}));
  read.setOnAction(e->{char[] secret=take();runner.run(()->service.read(secret),r->{lastRead=r;fallback=null;showState();message.setText("Đã đọc ví/vé. Nhập lại PIN trước thao tác tiếp theo.");});});
  trip.setOnAction(e->submit(false));renew.setOnAction(e->submit(true));
  payWallet.setOnAction(e->{TravelIntent original=fallback;if(original==null)return;fallback=null;char[] secret=take();runner.run(()->service.submit(original.cardHandle(),"TRIP",original.route(),original.station(),original.date(),true,false,secret),this::done);});
  recover.setOnAction(e->{char[] secret=take();runner.run(()->service.recover(secret),this::done);});
  requests.setOnAction(e->runner.run(backend::reconciliationRequests,rows->{var list=rows.isArray()?rows:rows.path("items");StringBuilder text=new StringBuilder("Yêu cầu từ web (thực hiện bằng journal trên máy gốc):\n");for(var item:list)text.append(item.path("kind").asText()).append(" · ").append(item.path("operationId").asText()).append(" · ").append(item.path("reason").asText()).append('\n');message.setText(text.toString());}));
  scope.setOnAction(e->{paid.setSelected(false);feeLabel();});route.setOnAction(e->{fallback=null;payWallet.setVisible(false);payWallet.setManaged(false);});date.valueProperty().addListener((o,a,b)->{fallback=null;payWallet.setVisible(false);payWallet.setManaged(false);});setBusy(false);
 }
 private char[] take(){char[] value=pin.getText().toCharArray();pin.clear();return value;}
 private String money(int value){return String.format(Locale.forLanguageTag("vi-VN"),"%,d đ",value);}
 private void feeLabel(){paid.setText("Đã thu phí mô phỏng tại quầy: "+money(TravelService.fee(scope.getValue()))+" (không trừ ví)");}
 private void showState(){var p=lastRead.pass();state.setText("Card handle: "+lastRead.cardHandle()+"\nVí: "+money(lastRead.wallet().balance())+" · Counter: "+lastRead.wallet().counter()+"\nVé tháng: "+(p.passScope()==0?"Chưa có":"scope "+p.passScope()+" · "+p.passStart()+" đến "+p.passEnd()));}
 private void submit(boolean renewal){char[] secret=take();try{
  if(lastRead==null)throw new IllegalStateException("Đọc đúng thẻ trước khi ghi.");String handle=lastRead.cardHandle();LocalDate day=date.getValue();int selected=renewal?scope.getValue():route.getValue(),stop=renewal?0:station.getValue();boolean fee=renewal&&paid.isSelected();fallback=null;
  runner.run(()->service.submit(handle,renewal?"RENEW":"TRIP",selected,stop,day,false,fee,secret),this::done);
 }catch(RuntimeException e){Arrays.fill(secret,'\0');failure(e.getMessage());}}
 private void done(TravelIntent result){
  lastRead=new TravelService.Readback(result.cardHandle(),new WalletState(result.counter(),result.balanceAfter()),new PassState(result.passScope(),result.passStart(),result.passEnd()));showState();
  fallback=result.kind().equals("TRIP")&&!result.allowWallet()&&result.status().equals("REJECTED")&&Set.of("NO_PASS","EXPIRED","WRONG_ROUTE","NOT_YET_VALID").contains(result.reason())?result:null;
  Map<String,String> reasons=Map.of("OK","Thành công","INSUFFICIENT","Không đủ tiền","NO_PASS","Chưa có vé tháng","EXPIRED","Vé tháng hết hạn","WRONG_ROUTE","Vé tháng sai tuyến","NOT_YET_VALID","Vé tháng chưa đến ngày hiệu lực","SCOPE_CHANGE_ACTIVE","Không đổi gói khi vé cũ còn hiệu lực");
  message.setText(reasons.getOrDefault(result.reason(),result.reason())+" · Mã giao dịch: "+result.id()+"\n"+(result.kind().equals("RENEW")?"Phí mô phỏng tại quầy: "+money(result.fee())+"; ví không bị trừ.":"Cước ví: "+money(result.charge()))+(fallback==null?"":"\nNếu đồng ý trả bằng ví, nhập PIN mới rồi bấm xác nhận riêng bên trên."));paid.setSelected(false);
 }
 public void session(BackendClient b,IssuanceJournal journal){backend=b;service=b==null?null:new TravelService(card,b,journal);role="";clearSecrets();device.setText("Kiểm tra quyền thiết bị sau khi đăng nhập quầy/trạm.");message.setText(b==null?"Đăng nhập ở phần Phiên thiết bị bằng credential đúng quầy/trạm.":"Kiểm tra quyền thiết bị và đọc ví/vé để bắt đầu.");setBusy(false);}
 public void session(BackendClient b,IssuanceJournal journal,String role){session(b,journal);this.role=b==null?"":role;device.setText(b==null?"Đăng nhập thiết bị đúng vai trò.":"Thiết bị "+b.terminalId()+" · "+role);setBusy(false);}
 public void clearSecrets(){pin.clear();lastRead=null;fallback=null;paid.setSelected(false);state.setText("Chưa đọc ví/vé.");payWallet.setVisible(false);payWallet.setManaged(false);}
 public void failure(String text){clearSecrets();message.setText(text+" Giữ đúng thẻ và journal, dùng đối chiếu khi chưa rõ kết quả.");}
 public void setBusy(boolean busy){boolean ready=service!=null,stationRole=role.equals("TRAM_XE_BUYT")||role.equals("TRAM_TAU_DIEN");for(var node:getChildren())node.setDisable(busy||!ready);message.setDisable(false);trip.setDisable(busy||!ready||!stationRole||lastRead==null);renew.setDisable(busy||!ready||!role.equals("QUAY_DICH_VU")||lastRead==null);recover.setDisable(busy||!ready);payWallet.setVisible(fallback!=null);payWallet.setManaged(fallback!=null);payWallet.setDisable(busy||!ready||!stationRole||fallback==null);}
}
