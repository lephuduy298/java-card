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
 private final BackgroundRunner runner;private TopUpService service;private TopUpService.Readback lastRead;
 private final TextField amount=new TextField();private final PasswordField pin=new PasswordField();
 private final Label wallet=new Label("Chưa đọc ví."),message=new Label("Đăng nhập ở phần Phiên thiết bị để nạp tiền.");
 private final Button read=new Button("Xác thực và đọc ví"),submit=new Button("Nạp tiền"),recover=new Button("Đối chiếu / tiếp tục giao dịch chờ");
 private final CardClient card;private CustomerCardSession customer;
 public WalletPane(CardClient card,BackgroundRunner runner){
  this.card=card;this.runner=runner;setPadding(new Insets(16));setSpacing(12);
  amount.setId("top-up-amount");pin.setId("top-up-pin");wallet.setId("wallet-state");message.setId("top-up-result");read.setId("read-wallet");submit.setId("top-up-submit");recover.setId("top-up-recover");
  amount.setPromptText("Số tiền nguyên đồng, từ 1 đến 5.000.000");pin.setPromptText("PIN thẻ, 6 chữ số");wallet.setWrapText(true);message.setWrapText(true);
  getStyleClass().add("service-page");setPadding(new Insets(22));setSpacing(18);
  ServiceUi.pin(pin,"PIN xác thực ví");ServiceUi.numeric(amount,"Số tiền nạp (đồng)",7);
  wallet.getStyleClass().add("balance-display");message.getStyleClass().add("notice");ServiceUi.feedback(message);ServiceUi.primary(submit);ServiceUi.full(submit);
  FlowPane presets=new FlowPane(10,10);for(int value:new int[]{20000,50000,100000,200000,500000,1000000}){
   Button preset=new Button(money(value));preset.setId("top-up-preset-"+value);preset.getStyleClass().add("amount-chip");preset.setOnAction(e->{amount.setText(Integer.toString(value));amount.requestFocus();});presets.getChildren().add(preset);
  }
  VBox balanceCard=ServiceUi.card("Số dư",ServiceUi.field("PIN thẻ",pin),wallet,read);
  VBox amountCard=ServiceUi.card("Số tiền nạp",presets,ServiceUi.field("Số tiền khác (đồng)",amount),submit);
  getChildren().addAll(ServiceUi.heading("","Nạp tiền",""),message,ServiceUi.columns(balanceCard,amountCard),ServiceUi.details("Giao dịch chưa hoàn tất",new VBox(10,recover)));
  read.setOnAction(e->{char[] secret=take();runner.run(()->service.read(secret),r->{lastRead=r;showWallet();ServiceUi.result(message,customer==null?"Nhập lại PIN để nạp tiền.":"",INFO);});});
  submit.setOnAction(e->{char[] secret=take();try{
   if(lastRead==null)throw new IllegalStateException("Đọc ví của đúng thẻ trước khi nạp.");
   int value=Integer.parseInt(amount.getText().trim());String handle=lastRead.cardHandle();
   runner.run(()->service.submit(handle,value,secret),this::done);
  }catch(RuntimeException ex){Arrays.fill(secret,'\0');failure(ex instanceof NumberFormatException?"Nhập số tiền nguyên đồng hợp lệ.":ex.getMessage());}});
  recover.setOnAction(e->{char[] secret=take();runner.run(()->service.recover(secret),this::done);});setBusy(false);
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
 public void present(String handle,WalletState state){lastRead=new TopUpService.Readback(handle,state);showWallet();ServiceUi.result(message,"Chọn số tiền nạp rồi xác nhận giao dịch mô phỏng.",INFO);}
 public void session(BackendClient backend,IssuanceJournal journal){clearSecrets();service=backend==null?null:new TopUpService(card,backend,journal);ServiceUi.result(message,backend==null?"Điểm dịch vụ chưa sẵn sàng.":"",ERROR);setBusy(false);}
 public void clearSecrets(){pin.clear();lastRead=null;wallet.setText("Chưa đọc ví.");}
 public void failure(String text){clearSecrets();ServiceUi.result(message,text+" Giữ journal và đúng thẻ; dùng đối chiếu khi chưa rõ kết quả.",ERROR);}
 public void setBusy(boolean busy){boolean ready=service!=null;pin.setDisable(busy||!ready);amount.setDisable(busy||!ready);read.setDisable(busy||!ready);submit.setDisable(busy||!ready||lastRead==null);recover.setDisable(busy||!ready);}
}
