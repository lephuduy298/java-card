package vn.transport.desktop.ui;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.model.WalletState;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Staff terminal only; the web displays the confirmed snapshot. */
public final class WalletPane extends VBox {
 private final BackgroundRunner runner;private TopUpService service;private TopUpService.Readback lastRead;
 private final TextField amount=new TextField();private final PasswordField pin=new PasswordField();
 private final Label wallet=new Label("Chưa đọc ví."),message=new Label("Đăng nhập ở phần Phiên thiết bị để nạp tiền.");
 private final Button read=new Button("Xác thực và đọc ví"),submit=new Button("Nạp tiền"),recover=new Button("Đối chiếu / tiếp tục giao dịch chờ");
 private final CardClient card;
 public WalletPane(CardClient card,BackgroundRunner runner){
  this.card=card;this.runner=runner;setPadding(new Insets(16));setSpacing(12);
  amount.setId("top-up-amount");pin.setId("top-up-pin");wallet.setId("wallet-state");message.setId("top-up-result");read.setId("read-wallet");submit.setId("top-up-submit");recover.setId("top-up-recover");
  amount.setPromptText("Số tiền nguyên đồng, từ 1 đến 5.000.000");pin.setPromptText("PIN thẻ, 6 chữ số");wallet.setWrapText(true);message.setWrapText(true);
  getChildren().addAll(new Label("Ví thẻ — nạp tiền tại quầy"),new Label("Dữ liệu demo. Trần ví 10.000.000 đồng. Mỗi thao tác cần nhập lại PIN."),pin,read,wallet,new Label("Số tiền nạp (đồng)"),amount,submit,new Separator(),recover,message);
  read.setOnAction(e->{char[] secret=take();runner.run(()->service.read(secret),r->{lastRead=r;showWallet();message.setText("Đã đọc ví. Nhập lại PIN để nạp tiền.");});});
  submit.setOnAction(e->{char[] secret=take();try{
   if(lastRead==null)throw new IllegalStateException("Đọc ví của đúng thẻ trước khi nạp.");
   int value=Integer.parseInt(amount.getText().trim());String handle=lastRead.cardHandle();
   runner.run(()->service.submit(handle,value,secret),this::done);
  }catch(RuntimeException ex){Arrays.fill(secret,'\0');failure(ex instanceof NumberFormatException?"Nhập số tiền nguyên đồng hợp lệ.":ex.getMessage());}});
  recover.setOnAction(e->{char[] secret=take();runner.run(()->service.recover(secret),this::done);});setBusy(false);
 }
 private char[] take(){char[] value=pin.getText().toCharArray();pin.clear();return value;}
 private String money(int value){return String.format(Locale.forLanguageTag("vi-VN"),"%,d đ",value);}
 private void showWallet(){wallet.setText("Card handle: "+lastRead.cardHandle()+"\nSố dư trên thẻ: "+money(lastRead.wallet().balance())+" · Bộ đếm: "+lastRead.wallet().counter());}
 private void done(TopUpIntent result){
  lastRead=new TopUpService.Readback(result.cardHandle(),new WalletState(result.counter(),result.balanceAfter()));showWallet();
  message.setText((result.status().equals("SUCCESS")?"Đã nạp "+money(result.amount()):"Từ chối nạp: vượt trần ví, số dư giữ nguyên")+". Mã giao dịch: "+result.id()+". Backend đã nhận kết quả do quầy báo cáo.");
 }
 public void session(BackendClient backend,IssuanceJournal journal){clearSecrets();service=backend==null?null:new TopUpService(card,backend,journal);message.setText(backend==null?"Cần đăng nhập ở phần Phiên thiết bị.":"Đọc ví để bắt đầu. Nếu có giao dịch chờ, chọn đối chiếu trước khi nạp tiếp.");setBusy(false);}
 public void clearSecrets(){pin.clear();lastRead=null;wallet.setText("Chưa đọc ví.");}
 public void failure(String text){clearSecrets();message.setText(text+" Giữ journal và đúng thẻ; dùng đối chiếu khi chưa rõ kết quả.");}
 public void setBusy(boolean busy){boolean ready=service!=null;pin.setDisable(busy||!ready);amount.setDisable(busy||!ready);read.setDisable(busy||!ready);submit.setDisable(busy||!ready||lastRead==null);recover.setDisable(busy||!ready);}
}
