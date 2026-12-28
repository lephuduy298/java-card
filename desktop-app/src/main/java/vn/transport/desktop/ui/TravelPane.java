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
 private final PasswordField pin=new PasswordField();
 private final ComboBox<Integer> route=new ComboBox<>(),station=new ComboBox<>(),scope=new ComboBox<>();
 private final Hyperlink topUp=new Hyperlink("Nạp tiền");private Runnable openTopUp;private final javafx.beans.property.BooleanProperty topUpAvailable=new javafx.beans.property.SimpleBooleanProperty();
 private final HBox feedback=new HBox(12);
 private final Label device=new Label("Chưa kiểm tra vai trò thiết bị."),state=new Label("Chưa đọc ví/vé."),message=new Label();
 private final Label paymentHint=ServiceUi.text("","muted");
 private final Label discountHint=ServiceUi.text("","fare-discount");private boolean pricingRequired;
 private final MoneyVisibility balancePrivacy=new MoneyVisibility("travel-balance-toggle","số dư");
 private final Label bookingHint=ServiceUi.text("Đọc thẻ để xem kỳ vé.","field-label");
 private static final java.time.format.DateTimeFormatter DAY_FORMAT=java.time.format.DateTimeFormatter.ofPattern("dd/MM/uuuu");
 private LocalDate bookingDay;
 private FlowPane passChoices;private boolean bookingAvailable=true,busy;
 private final Button context=new Button("Kiểm tra quyền thiết bị"),read=new Button("Xác thực và đọc ví/vé"),trip=new Button("Xác nhận lượt đi"),renew=new Button("Mua / gia hạn 30 ngày"),payWallet=new Button("Đồng ý trả bằng ví cho lượt vừa bị từ chối"),recover=new Button("Đối chiếu / tiếp tục giao dịch vé"),requests=new Button("Tải yêu cầu đối chiếu từ web");
 public TravelPane(CardClient card,BackgroundRunner runner){
  this(card,runner,"");
 }
 public TravelPane(CardClient card,BackgroundRunner runner,String mode){
  this.card=card;this.runner=runner;stationMode=mode.equals("TRAM_XE_BUYT")||mode.equals("TRAM_TAU_DIEN");setSpacing(10);setPadding(new Insets(16));pin.setPromptText("PIN hiện tại, 6 chữ số");
  pin.setId("travel-pin");route.setId("travel-route");station.setId("travel-station");scope.setId("pass-scope");context.setId("travel-context");read.setId("read-travel-state");trip.setId("validate-trip");renew.setId("renew-pass");payWallet.setId("confirm-wallet-fallback");recover.setId("recover-travel");state.setId("travel-state");message.setId("travel-result");
  topUp.setId("travel-top-up");topUp.visibleProperty().bind(message.textProperty().isEqualTo("Số dư không đủ").and(topUpAvailable));topUp.managedProperty().bind(topUp.visibleProperty());topUp.setOnAction(e->{if(openTopUp!=null)openTopUp.run();});
  route.getItems().setAll(1,2);route.setValue(1);station.getItems().setAll(1,2,3);station.setValue(1);scope.getItems().setAll(1,2,3);scope.setValue(1);
  StringConverter<Integer> names=new StringConverter<>(){public String toString(Integer n){return n==null?"":PassCalendar.name(n);}public Integer fromString(String s){return null;}};route.setConverter(names);scope.setConverter(names);
  for(Label l:new Label[]{device,state,message})l.setWrapText(true);payWallet.setWrapText(true);feeLabel();
  getStyleClass().add("service-page");setPadding(new Insets(22));setSpacing(18);
  ServiceUi.pin(pin,"PIN xác thực ví và vé");pin.setPromptText("PIN hiện tại, 6 chữ số");message.getStyleClass().add("notice");ServiceUi.feedback(message);
  for(Button button:java.util.List.of(trip,renew,payWallet))ServiceUi.primary(button);renew.setText("Mua / gia hạn");payWallet.setText("Thanh toán bằng ví");
  if(!mode.isEmpty()&&!mode.equals("QUAY_DICH_VU")){route.getItems().setAll(mode.equals("TRAM_XE_BUYT")?1:2);route.setValue(mode.equals("TRAM_XE_BUYT")?1:2);}
  balancePrivacy.watch(state);balancePrivacy.watchBalanceMentions(message);
  Region readSpace=new Region();HBox.setHgrow(readSpace,Priority.ALWAYS);HBox readHeading=new HBox(10,balancePrivacy.heading("Ví & gói vé"),readSpace,read);readHeading.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
  VBox readCard=ServiceUi.card("",readHeading,ServiceUi.field("PIN thẻ",pin),state,context,device);readCard.getStyleClass().add("pass-wallet-card");state.setMaxWidth(Double.MAX_VALUE);
  if(stationMode){ServiceUi.hidden(pin.getParent());read.setText("Đọc thẻ");ServiceUi.hidden(requests);setId(mode.equals("TRAM_XE_BUYT")?"bus-station-pane":"metro-station-pane");}
  VBox routeOptions=new VBox(8,ServiceUi.text("Tuyến","field-label"),ServiceUi.choices(route,names::toString));if(stationMode)ServiceUi.hidden(routeOptions);
  VBox tripCard=ServiceUi.card("Lượt đi",routeOptions,ServiceUi.text("Chọn trạm","field-label"),ServiceUi.choices(station,value->"Trạm "+value),ServiceUi.full(trip),payWallet);
  paymentHint.setId("pass-payment-hint");
  bookingHint.setId("pass-booking-preview");passChoices=ServiceUi.choices(scope,value->names.toString(value)+"\n"+money(TravelService.fee(value)));
  for(var node:passChoices.getChildren())if(node instanceof ToggleButton choice){int product=(Integer)choice.getUserData();choice.getStyleClass().add("pass-product");choice.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);Label price=ServiceUi.text(money(TravelService.fee(product)),"pass-product-price");VBox graphic=new VBox(5,ServiceUi.text(PassCalendar.code(product),"pass-product-code"),ServiceUi.text(PassCalendar.title(product),"pass-product-name"),price);graphic.setMouseTransparent(true);choice.setGraphic(graphic);}
  for(var node:passChoices.getChildren())if(node instanceof ToggleButton choice)choice.prefWidthProperty().bind(javafx.beans.binding.Bindings.max(94,passChoices.widthProperty().subtract(26).divide(3)));
  VBox bookingPeriod=new VBox(8,bookingHint);bookingPeriod.getStyleClass().add("pass-period-box");
  discountHint.setId("pass-discount");discountHint.visibleProperty().bind(discountHint.textProperty().isNotEmpty());discountHint.managedProperty().bind(discountHint.visibleProperty());
  VBox renewCard=ServiceUi.card("Chọn gói vé · 30 ngày",discountHint,passChoices,bookingPeriod,paymentHint,ServiceUi.full(renew));renewCard.getStyleClass().add("pass-purchase-card");
  discountHint.visibleProperty().addListener((o,a,b)->renewCard.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("discounted"),b));
  VBox transactionCard=new VBox(16,tripCard,renewCard);
  if(!mode.isEmpty()){ServiceUi.hidden(context);ServiceUi.hidden(device);if(mode.equals("QUAY_DICH_VU"))ServiceUi.hidden(tripCard);else ServiceUi.hidden(renewCard);}
  String pageTitle=mode.equals("QUAY_DICH_VU")?"Vé tháng":mode.equals("TRAM_XE_BUYT")?"Trạm xe buýt":mode.equals("TRAM_TAU_DIEN")?"Trạm tàu điện":"Vé lượt & vé tháng";
  feedback.getChildren().setAll(message,topUp);feedback.setAlignment(javafx.geometry.Pos.CENTER_LEFT);feedback.setId("travel-feedback");feedback.visibleProperty().bind(message.visibleProperty().or(topUp.visibleProperty()));feedback.managedProperty().bind(feedback.visibleProperty());HBox.setHgrow(message,Priority.ALWAYS);
  getChildren().addAll(ServiceUi.heading("",pageTitle,""),feedback,ServiceUi.columns(readCard,transactionCard));
  if(!stationMode)getChildren().add(ServiceUi.details("Tùy chọn giao dịch",new VBox(10,recover,requests)));
  for(var control:java.util.List.of(route,station,scope)){ServiceUi.hidden(control);getChildren().add(control);}
  context.setOnAction(e->runner.run(backend::terminalContext,c->{role=c.path("role").asText();device.setText("Thiết bị "+c.path("terminalId").asText()+" · "+role);if(role.equals("TRAM_TAU_DIEN"))route.setValue(2);else if(role.equals("TRAM_XE_BUYT"))route.setValue(1);}));
  read.setOnAction(e->{hideMoney();char[] secret=take();runner.run(()->stationMode?service.readStation():service.read(secret),r->{lastRead=r;fallback=null;showState();if(previewOnly())ServiceUi.result(message,TravelService.PRICING_UPGRADE_REQUIRED,ERROR);else ServiceUi.result(message,!stationMode&&customer==null?"Nhập lại PIN trước thao tác tiếp theo.":"",INFO);});});
  trip.setOnAction(e->submit(false));renew.setOnAction(e->submit(true));
  payWallet.setOnAction(e->{TravelIntent original=fallback;if(original==null)return;fallback=null;char[] secret=take();var expected=lastRead;runner.run(()->stationMode?service.submitTrip(expected,original.route(),original.station(),original.date(),true):service.submitTrip(expected,original.route(),original.station(),original.date(),true,secret),this::done);});
  recover.setOnAction(e->{char[] secret=take();runner.run(()->stationMode?service.recoverTrip():service.recover(secret),this::done);});
  requests.setOnAction(e->runner.run(backend::reconciliationRequests,rows->{var list=rows.isArray()?rows:rows.path("items");StringBuilder text=new StringBuilder("Yêu cầu từ web (thực hiện bằng journal trên máy gốc):\n");for(var item:list)text.append(item.path("kind").asText()).append(" · ").append(item.path("operationId").asText()).append(" · ").append(item.path("reason").asText()).append('\n');message.setText(text.toString());}));
  scope.setOnAction(e->{if(!previewOnly())ServiceUi.result(message,"",INFO);feeLabel();});route.setOnAction(e->{fallback=null;payWallet.setVisible(false);payWallet.setManaged(false);});setBusy(false);
 }
 private char[] take(){if(stationMode)return new char[0];if(customer!=null)return customer.copyPin();char[] value=pin.getText().toCharArray();pin.clear();return value;}
 private String money(int value){return String.format(Locale.forLanguageTag("vi-VN"),"%,d đ",value);}
 private FareQuote quote(int product){return lastRead==null||lastRead.pricing()==null?null:lastRead.pricing().quote("RENEW",product);}
 private boolean previewOnly(){return lastRead!=null&&lastRead.pricing()!=null&&!lastRead.pricing().cardSupportsPricing();}
 private Integer displayPrice(int product){var q=quote(product);if(q!=null)return q.payable();if(lastRead!=null&&!pricingRequired)return TravelService.fee(product);return null;}
 private void feeLabel(){
  var selected=quote(scope.getValue());Integer amount=displayPrice(scope.getValue());
  paymentHint.setText(previewOnly()?"Giá tham khảo sau giảm. Thẻ cần cập nhật để thanh toán.":amount==null?"Đọc thẻ để xem số tiền phải trả.":"Thanh toán bằng ví thẻ: trừ "+money(amount)+".");
  discountHint.setText(selected!=null&&selected.discount()>0?lastRead.pricing().category()+" · Giảm "+selected.discount()+"%":"");
  if(passChoices!=null)for(var node:passChoices.getChildren())if(node instanceof ToggleButton choice){int product=(Integer)choice.getUserData();var q=quote(product);Integer net=displayPrice(product);String price=net==null?"—":net==0?"Miễn phí":money(net);VBox graphic=new VBox(3,ServiceUi.text(PassCalendar.code(product),"pass-product-code"),ServiceUi.text(PassCalendar.title(product),"pass-product-name"));if(q!=null&&q.discount()>0){var original=new javafx.scene.text.Text(money(q.basePrice()));original.getStyleClass().add("fare-original");graphic.getChildren().add(original);}var netLabel=ServiceUi.text(price,"pass-product-price");netLabel.setId("pass-price-"+product);graphic.getChildren().add(netLabel);graphic.setMouseTransparent(true);choice.setText(PassCalendar.name(product)+"\n"+price);choice.setGraphic(graphic);}
  updateBooking();
 }
 private LocalDate transactionDay(){return LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));}
 private void updateBooking(){
  bookingAvailable=false;if(lastRead==null){renew.setText("Đăng ký");bookingHint.setText("Đọc thẻ để xem kỳ vé.");return;}
  var periods=lastRead.pass().periods();var day=bookingDay==null?transactionDay():bookingDay;
  boolean renewing=day!=null&&periods.stream().anyMatch(p->p.scope()==scope.getValue()&&!p.end().isBefore(day));
  boolean overlapping=day!=null&&periods.stream().anyMatch(p->(p.scope()&scope.getValue())!=0&&!p.end().isBefore(day));
  renew.setText(renewing?"Gia hạn":overlapping?"Đăng ký kỳ tiếp theo":"Đăng ký");
  bookingHint.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("invalid-date"),false);
  try{
   if(lastRead.pass().passes()==null){bookingHint.setText("Cần CAP mới để hỗ trợ lịch vé.");bookingAvailable=true;}
   else{var next=PassCalendar.next(periods,scope.getValue(),day);PassCalendar.add(periods,next,day);bookingHint.setText("Hiệu lực: "+DAY_FORMAT.format(next.start())+" – "+DAY_FORMAT.format(next.end()));bookingAvailable=true;}
  }catch(RuntimeException e){bookingHint.setText(e.getMessage());bookingHint.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("invalid-date"),true);}
  if(pricingRequired&&lastRead.pricing()==null){bookingAvailable=false;bookingHint.setText("Chọn Làm mới để cập nhật bảng giá trước khi thanh toán.");}
  if(previewOnly()){bookingAvailable=false;bookingHint.setText("Thẻ chưa hỗ trợ đăng ký theo bảng giá mới.");}
  if(passChoices!=null)for(var node:passChoices.getChildren())if(node instanceof ToggleButton choice){try{int product=(Integer)choice.getUserData();var next=PassCalendar.next(periods,product,day);PassCalendar.add(periods,next,day);choice.setDisable(false);choice.setTooltip(new Tooltip("Kỳ tiếp theo: "+DAY_FORMAT.format(next.start())+" – "+DAY_FORMAT.format(next.end())));}catch(RuntimeException e){choice.setDisable(true);choice.setTooltip(new Tooltip(e.getMessage()));}}
  renew.setDisable(busy||service==null||!role.equals("QUAY_DICH_VU")||!bookingAvailable);
 }
 private void showState(){
  bookingDay=transactionDay();
  var p=lastRead.pass();var today=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));StringBuilder text=new StringBuilder("Số dư: "+money(lastRead.wallet().balance()));VBox graphic=new VBox(14);graphic.setFillWidth(true);
  Label balanceValue=ServiceUi.text(money(lastRead.wallet().balance()),"pass-wallet-balance");balancePrivacy.watch(balanceValue);graphic.getChildren().add(new VBox(2,ServiceUi.text("Số dư ví","field-label"),balanceValue));graphic.getChildren().add(new Separator());
  if(p.periods().isEmpty()){text.append("\nChưa đăng ký gói vé");graphic.getChildren().add(ServiceUi.text("Chưa đăng ký gói vé","muted"));}
  else for(var period:p.periods().stream().sorted(java.util.Comparator.comparing(PassPeriod::start)).toList()){
   String status=PassCalendar.status(period,today),dates=DAY_FORMAT.format(period.start())+" – "+DAY_FORMAT.format(period.end());text.append("\n").append(PassCalendar.name(period.scope())).append(" · ").append(status).append("\n").append(dates);
   Label code=ServiceUi.text(PassCalendar.code(period.scope()),"pass-code"),badge=ServiceUi.text(status,"pass-state");badge.getStyleClass().add(today.isBefore(period.start())?"pass-pending":today.isAfter(period.end())?"pass-expired":"pass-active");
   Region space=new Region();HBox.setHgrow(space,Priority.ALWAYS);HBox header=new HBox(8,code,space,badge);header.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
   VBox entry=new VBox(7,header,ServiceUi.text(PassCalendar.title(period.scope()),"pass-entry-title"),ServiceUi.text(dates,"pass-entry-dates"));entry.getStyleClass().add("pass-entry");entry.setMinWidth(250);graphic.getChildren().add(entry);
  }
  state.setText(text.toString());state.setGraphic(graphic);state.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);if(lastRead.pricing()!=null)pricingRequired=true;feeLabel();
 }
 private void submit(boolean renewal){char[] secret=take();try{
  if(lastRead==null)throw new IllegalStateException("Đọc đúng thẻ trước khi ghi.");LocalDate day=transactionDay();if(renewal&&!day.equals(bookingDay))throw new IllegalStateException("Ngày giao dịch đã thay đổi. Chọn Làm mới trước khi mua vé.");int selected=renewal?scope.getValue():route.getValue(),stop=renewal?0:station.getValue();fallback=null;
  var expected=lastRead;runner.run(()->stationMode?service.submitTrip(expected,selected,stop,day,false):renewal?service.buyPass(expected,selected,day,false,secret):service.submitTrip(expected,selected,stop,day,false,secret),this::done);
 }catch(RuntimeException e){Arrays.fill(secret,'\0');failure(e.getMessage());}}
 private void done(TravelIntent result){
  var prices=lastRead==null?null:lastRead.pricing();if(result.pricing()!=null){pricingRequired=true;if(prices!=null&&prices.policy().version()!=result.pricing().version())prices=null;}
  lastRead=new TravelService.Readback(result.cardHandle(),new WalletState(result.counter(),result.balanceAfter()),new PassState(result.passScope(),result.passStart(),result.passEnd(),result.passes()),prices);showState();
  fallback=result.kind().equals("TRIP")&&!result.allowWallet()&&result.status().equals("REJECTED")&&Set.of("NO_PASS","EXPIRED","WRONG_ROUTE","NOT_YET_VALID").contains(result.reason())?result:null;
  payWallet.setText(prices==null?"Thanh toán bằng ví":"Trả bằng ví: "+money(prices.quote("TRIP",result.route()==2?2:1).payable()));
  Map<String,String> reasons=Map.of("OK","Thành công","INSUFFICIENT","Số dư không đủ","NO_PASS","Chưa có vé tháng","EXPIRED","Vé tháng hết hạn","WRONG_ROUTE","Vé tháng sai tuyến","NOT_YET_VALID","Vé tháng chưa đến ngày hiệu lực","SCOPE_CHANGE_ACTIVE","Không đổi gói khi vé cũ còn hiệu lực","SCHEDULE_FULL","Lịch vé đã đầy. Chờ kỳ cũ hết hạn để đăng ký thêm.");
  boolean success=result.status().equals("SUCCESS");String detail=success?(result.kind().equals("RENEW")?(result.allowWallet()?" · Đã trừ ví: "+money(result.charge()):""):" · Cước: "+money(result.charge())):"";
  String explanation=reasons.getOrDefault(result.reason(),result.reason());
  if(fallback!=null&&Set.of("NO_PASS","WRONG_ROUTE").contains(result.reason()))explanation="Vé tháng "+(result.route()==2?"tàu điện":"xe buýt")+" chưa được đăng ký";
  message.setTooltip(new Tooltip("Mã giao dịch: "+result.id()));ServiceUi.result(message,explanation+detail+(fallback==null?"":". Thanh toán bằng tiền trong ví."),success?SUCCESS:fallback!=null?INFO:ERROR);
 }
 public void readCustomerCard(){read.fire();}
 public void onTopUp(Runnable action){openTopUp=action;topUpAvailable.set(action!=null);}
 public void useCustomer(CustomerCardSession session){customer=session;ServiceUi.hidden(pin.getParent());read.setText("Làm mới");ServiceUi.hidden(requests);}
 public void present(String handle,WalletState wallet,PassState pass){lastRead=new TravelService.Readback(handle,wallet,pass);fallback=null;showState();ServiceUi.result(message,"Chọn gói vé hoặc trạm để tiếp tục.",INFO);}
 public void session(BackendClient b,IssuanceJournal journal){backend=b;service=b==null?null:new TravelService(card,b,journal);role="";clearSecrets();device.setText("Kiểm tra quyền thiết bị sau khi đăng nhập quầy/trạm.");ServiceUi.result(message,b==null?"Điểm dịch vụ chưa sẵn sàng.":"",ERROR);setBusy(false);}
 public void session(BackendClient b,IssuanceJournal journal,String role){session(b,journal);this.role=b==null?"":role;device.setText(b==null?"Đăng nhập thiết bị đúng vai trò.":"Thiết bị "+b.terminalId()+" · "+role);setBusy(false);}
 public void hideMoney(){balancePrivacy.hide();}
 public void clearSecrets(){hideMoney();pin.clear();lastRead=null;fallback=null;pricingRequired=false;bookingDay=null;state.setGraphic(null);state.setContentDisplay(ContentDisplay.TEXT_ONLY);state.setText("Chưa đọc ví/vé.");bookingHint.setText("Đọc thẻ để xem kỳ vé.");payWallet.setVisible(false);payWallet.setManaged(false);payWallet.setText("Thanh toán bằng ví");message.setText("");message.setTooltip(null);feeLabel();}
 public void failure(String text){clearSecrets();ServiceUi.result(message,text,ERROR);}
 public void setBusy(boolean busy){this.busy=busy;boolean ready=service!=null,stationRole=role.equals("TRAM_XE_BUYT")||role.equals("TRAM_TAU_DIEN");for(var node:getChildren())node.setDisable(busy||!ready);feedback.setDisable(false);topUp.setDisable(busy||!ready);trip.setDisable(busy||!ready||!stationRole||lastRead==null);renew.setDisable(busy||!ready||!role.equals("QUAY_DICH_VU")||lastRead==null||!bookingAvailable);recover.setDisable(busy||!ready);payWallet.setVisible(fallback!=null);payWallet.setManaged(fallback!=null);payWallet.setDisable(busy||!ready||!stationRole||fallback==null);}
}
