package vn.transport.desktop.ui;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.geometry.Insets;
import javafx.util.StringConverter;
import java.nio.file.Path;
import java.util.*;
import vn.transport.desktop.application.*;
import vn.transport.desktop.persistence.IssuanceJournal;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.model.ConnectionState;

/** Counter receives a web-prepared issuance using the common device session. */
public final class IssuancePane extends VBox implements AutoCloseable {
 private final CardClient card;private final BackgroundRunner runner;
 private final TextField requestId=new TextField();private final PasswordField pin=new PasswordField(),repeat=new PasswordField();
 private final ComboBox<Issuance> requests=new ComboBox<>();private final Label preview=new Label("Chọn phiếu đã chuẩn bị trên website."),result=new Label();
 private final Button refresh=new Button("Tải phiếu phát hành"),load=new Button("Xem phiếu"),issue=new Button("Ghi thẻ theo phiếu"),recover=new Button("Đối chiếu phiếu chờ");
 private BackendClient backend;private vn.transport.desktop.application.IssuanceService service;private Issuance selected;
 public IssuancePane(CardClient card,BackgroundRunner runner){this.card=card;this.runner=runner;setSpacing(10);setPadding(new Insets(16));
  pin.setId("initial-pin");repeat.setId("repeat-initial-pin");requestId.setId("issuance-request-id");load.setId("load-issuance-request");issue.setId("issue-card");result.setId("issuance-result");preview.setId("issuance-preview");
  pin.setPromptText("PIN ban đầu, 6 chữ số");repeat.setPromptText("Nhập lại PIN");requestId.setPromptText("UUID phiếu từ web");preview.setWrapText(true);result.setWrapText(true);
  requests.setMaxWidth(Double.MAX_VALUE);requests.setConverter(new StringConverter<>(){public String toString(Issuance i){return i==null?"":i.cardCode()+" — "+i.fullName();}public Issuance fromString(String s){return null;}});
  requestId.textProperty().addListener((o,a,b)->{selected=null;issue.setDisable(true);});requests.setOnAction(e->{if(requests.getValue()!=null){requestId.setText(requests.getValue().id().toString());show(requests.getValue());}});
  getStyleClass().add("service-page");setPadding(new Insets(22));setSpacing(18);
  ServiceUi.pin(pin,"PIN ban đầu của thẻ");ServiceUi.pin(repeat,"Nhập lại PIN ban đầu");ServiceUi.textInput(requestId,"Mã phiếu phát hành");
  requests.setId("issuance-requests");refresh.setId("refresh-issuance-requests");requests.setPromptText("Chọn khách hàng / phiếu phát hành");ServiceUi.primary(issue);ServiceUi.full(issue);ServiceUi.full(refresh);
  preview.getStyleClass().add("notice");result.getStyleClass().add("notice");
  VBox requestCard=ServiceUi.card("01  Chọn hồ sơ",refresh,requests,preview,ServiceUi.details("Tra cứu bằng mã phiếu",new VBox(10,requestId,load)));
  VBox pinCard=ServiceUi.card("02  Thiết lập PIN",ServiceUi.field("PIN ban đầu",pin),ServiceUi.field("Nhập lại PIN",repeat),ServiceUi.text("Chọn ô PIN, sau đó bấm các phím số bên phải.","muted"),issue);
  getChildren().addAll(ServiceUi.heading("QUẦY DỊCH VỤ","Phát hành thẻ","Tiếp nhận phiếu đã chuẩn bị trên website và ghi vào thẻ trống."),ServiceUi.columns(requestCard,pinCard),result,ServiceUi.details("Đối chiếu phiếu đang chờ",new VBox(10,recover)));
  refresh.setOnAction(e->runner.run(backend::issuanceRequests,list->requests.getItems().setAll(list)));
  load.setOnAction(e->{try{UUID id=UUID.fromString(requestId.getText().trim());runner.run(()->backend.previewIssuance(id),this::show);}catch(IllegalArgumentException ex){result.setText("Mã phiếu phải là UUID.");}});
  issue.setOnAction(e->{if(selected==null)return;UUID id=selected.id();char[] secret=take(pin),again=take(repeat);boolean same=Arrays.equals(secret,again);Arrays.fill(again,'\0');if(!same){Arrays.fill(secret,'\0');result.setText("Hai PIN không khớp.");return;}runner.run(()->service.issueRequest(id,secret),this::done);});
  recover.setOnAction(e->{char[] secret=take(pin);repeat.clear();runner.run(()->service.recover(secret),this::done);});setBusy(false);
 }
 public IssuancePane(CardClient card,BackgroundRunner runner,Path ignored){this(card,runner);}
 public void session(BackendClient b,IssuanceJournal journal){clearSecrets();backend=b;service=b==null?null:new vn.transport.desktop.application.IssuanceService(card,b,journal);setBusy(false);}
 private char[] take(PasswordField f){char[] value=f.getText().toCharArray();f.clear();return value;}
 private void show(Issuance i){selected=i;preview.setText("Phiếu: "+i.id()+"\nMã thẻ: "+i.cardCode()+"\nHọ tên: "+i.fullName()+"\nTrạng thái: "+i.status());}
 private void done(Issuance i){show(i);result.setText(i.status().equals("CONFIRMED")?"Đã phát hành và hoàn tất phiếu: "+i.cardCode():"Phiếu chưa hoàn tất. Giữ thẻ để đối chiếu.");}
 public void setBusy(boolean busy){boolean ready=service!=null,connected=card.state()!=ConnectionState.DISCONNECTED&&card.state()!=ConnectionState.CONNECTED;for(var n:getChildren())n.setDisable(busy||!ready);result.setDisable(false);issue.setDisable(busy||!ready||!connected||selected==null);recover.setDisable(busy||!ready||!connected);}
 public void clearSecrets(){pin.clear();repeat.clear();selected=null;requestId.clear();requests.getItems().clear();preview.setText("Chọn lại phiếu để bắt đầu.");result.setText("");}
 public void failure(String text){pin.clear();repeat.clear();result.setText(text+" Giữ thẻ và journal nếu cần đối chiếu.");}
 @Override public void close(){}
}