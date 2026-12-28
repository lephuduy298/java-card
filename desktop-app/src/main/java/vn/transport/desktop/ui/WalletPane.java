package vn.transport.desktop.ui;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.model.WalletState;
import vn.transport.desktop.persistence.IssuanceJournal;
import static vn.transport.desktop.ui.ServiceUi.NoticeKind.*;

/** Staff terminal only; the web displays the confirmed snapshot. */
public final class WalletPane extends VBox {
 private final BackgroundRunner runner;private CounterWalletService service;private TopUpService.Readback lastRead;private boolean confirming;
 private final MoneyVisibility balancePrivacy=new MoneyVisibility("wallet-balance-toggle","số dư");
 private final TextField amount=new TextField();private final PasswordField pin=new PasswordField();
 private final Label wallet=new Label("Chưa đọc ví."),message=new Label("Đăng nhập ở phần Phiên thiết bị để nạp tiền.");
 private final Button read=new Button("Xác thực và đọc ví"),submit=new Button("Nạp tiền"),recover=new Button("Đối chiếu / tiếp tục giao dịch chờ");
 private final CardClient card;private CustomerCardSession customer;
 public WalletPane(CardClient card,BackgroundRunner runner){
  this.card=card;this.runner=runner;setPadding(new Insets(16));setSpacing(12);
  amount.setId("top-up-amount");pin.setId("top-up-pin");wallet.setId("wallet-state");message.setId("top-up-result");read.setId("read-wallet");submit.setId("top-up-submit");recover.setId("top-up-recover");
  amount.setPromptText("Số tiền nguyên đồng, từ 1 đến 5.000.000");pin.setPromptText("PIN thẻ, 6 chữ số");wallet.setWrapText(true);message.setWrapText(true);balancePrivacy.watch(wallet);balancePrivacy.watchBalanceMentions(message);
  getStyleClass().add("service-page");setPadding(new Insets(22));setSpacing(18);
  ServiceUi.pin(pin,"PIN xác thực ví");ServiceUi.numeric(amount,"Số tiền nạp (đồng)",7);
  wallet.getStyleClass().add("balance-display");message.getStyleClass().add("notice");ServiceUi.feedback(message);ServiceUi.primary(submit);ServiceUi.full(submit);
  FlowPane presets=new FlowPane(10,10);for(int value:new int[]{20000,50000,100000,200000,500000,1000000}){
   Button preset=new Button(money(value));preset.setId("top-up-preset-"+value);preset.getStyleClass().add("amount-chip");preset.setOnAction(e->{amount.setText(Integer.toString(value));amount.requestFocus();});presets.getChildren().add(preset);
  }
  VBox balanceCard=ServiceUi.card("",balancePrivacy.heading("Số dư"),ServiceUi.field("PIN thẻ",pin),wallet,read);
  VBox amountCard=ServiceUi.card("Số tiền nạp",presets,ServiceUi.field("Số tiền khác (đồng)",amount),submit);
  getChildren().addAll(ServiceUi.heading("","Nạp tiền",""),message,ServiceUi.columns(balanceCard,amountCard),ServiceUi.details("Giao dịch chưa hoàn tất",new VBox(10,recover)));
  read.setOnAction(e->{hideMoney();char[] secret=take();runner.run(()->service.read(secret),r->{lastRead=r;showWallet();ServiceUi.result(message,customer==null?"Nhập lại PIN để nạp tiền.":"",INFO);});});
  submit.setOnAction(e->{try{
   if(lastRead==null)throw new IllegalStateException("Đọc ví của đúng thẻ trước khi nạp.");
   int value=Integer.parseInt(amount.getText().trim());String handle=lastRead.cardHandle();
   if(value<1||value>5000000)throw new IllegalArgumentException("Số tiền nạp từ 1 đến 5.000.000 đ.");
   confirmTopUp(handle,value);
  }catch(RuntimeException ex){ServiceUi.result(message,ex instanceof NumberFormatException?"Nhập số tiền nguyên đồng hợp lệ.":ex.getMessage(),ERROR);}});
  recover.setOnAction(e->{char[] secret=take();runner.run(()->service.recover(secret),this::done);});setBusy(false);
 }
 private void confirmTopUp(String handle,int value){
  if(confirming)return;
  ButtonType agree=new ButtonType("Đã chuyển tiền",ButtonBar.ButtonData.OK_DONE),cancel=new ButtonType("Hủy",ButtonBar.ButtonData.CANCEL_CLOSE);
  Alert dialog=new Alert(Alert.AlertType.CONFIRMATION,"",agree,cancel);
  dialog.setTitle("Xác nhận nạp tiền");dialog.setHeaderText("Nạp "+money(value)+" vào thẻ?");dialog.initOwner(getScene().getWindow());dialog.getDialogPane().setId("top-up-confirmation");
  dialog.getDialogPane().lookupButton(agree).setId("top-up-confirm");dialog.getDialogPane().lookupButton(cancel).setId("top-up-cancel");
  var css=ServiceUi.class.getResource("/vn/transport/desktop/ui/service-counter.css");if(css!=null)dialog.getDialogPane().getStylesheets().add(css.toExternalForm());
  confirming=true;setBusy(false);
  dialog.setOnHidden(e->{confirming=false;if(dialog.getResult()==agree){char[] secret=take();runner.run(()->service.submit(handle,value,secret),this::done);}else setBusy(false);});dialog.show();
 }
 private char[] take(){if(customer!=null)return customer.copyPin();char[] value=pin.getText().toCharArray();pin.clear();return value;}
 private String money(int value){return String.format(Locale.forLanguageTag("vi-VN"),"%,d đ",value);}
 private void showWallet(){wallet.setText("Số dư trên thẻ: "+money(lastRead.wallet().balance()));}
 private void done(TopUpIntent result){
  lastRead=new TopUpService.Readback(result.cardHandle(),new WalletState(result.counter(),result.balanceAfter()));showWallet();
  boolean success=result.status().equals("SUCCESS");message.setTooltip(new Tooltip("Mã giao dịch: "+result.id()));ServiceUi.result(message,success?"Đã nạp "+money(result.amount()):"Vượt trần ví. Số dư không đổi.",success?SUCCESS:ERROR);
 }
 public void readCustomerCard(){read.fire();}
 public void useCustomer(CustomerCardSession session){customer=session;ServiceUi.hidden(pin.getParent());read.setText("Làm mới");}
 public void present(String handle,WalletState state){lastRead=new TopUpService.Readback(handle,state);showWallet();ServiceUi.result(message,"Chọn số tiền nạp rồi xác nhận.",INFO);}
 public void session(BackendClient backend,IssuanceJournal journal){clearSecrets();service=backend==null?null:new CounterWalletService(card,backend,journal);ServiceUi.result(message,backend==null?"Điểm dịch vụ chưa sẵn sàng.":"",ERROR);setBusy(false);}
 public void hideMoney(){balancePrivacy.hide();}
 public void clearSecrets(){hideMoney();pin.clear();amount.clear();lastRead=null;wallet.setText("Chưa đọc ví.");message.setText("");message.setTooltip(null);}
 public void failure(String text){clearSecrets();ServiceUi.result(message,text,ERROR);}
 public void setBusy(boolean busy){busy=busy||confirming;boolean ready=service!=null;pin.setDisable(busy||!ready);amount.setDisable(busy||!ready);read.setDisable(busy||!ready);submit.setDisable(busy||!ready||lastRead==null);recover.setDisable(busy||!ready);}
}
