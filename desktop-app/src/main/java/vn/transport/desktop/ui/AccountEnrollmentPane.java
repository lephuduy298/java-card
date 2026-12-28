package vn.transport.desktop.ui;

import java.util.*;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.util.Duration;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import com.fasterxml.jackson.databind.JsonNode;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.CardClient;

/** Card-scoped self service; never signs in as an administrator. */
public final class AccountEnrollmentPane extends VBox {
    private final Runnable finish;private final CardClient card;private final BackgroundRunner runner;private final CustomerCardSession customer;
    private BackendClient api;private boolean busy;private String state="";private UUID pendingEnrollment;
    private final Label profile=new Label(),message=new Label(),code=new Label();
    private final Button refresh=new Button("Đọc trạng thái"),enroll=new Button("Xác nhận cấp tài khoản"),issue=new Button("Cấp mã kích hoạt"),done=new Button("Hoàn tất");
    private final Timeline codeClock=new Timeline(new KeyFrame(Duration.seconds(1),e->updateCodeCountdown()));
    private String activationCode="";private java.time.Instant codeExpiresAt;
    public AccountEnrollmentPane(CardClient card,BackgroundRunner runner,CustomerCardSession customer,Runnable finish){
        this.finish=finish;this.card=card;this.runner=runner;this.customer=customer;setSpacing(16);setPadding(new javafx.geometry.Insets(22));
        done.setId("complete-account-enrollment");refresh.setId("read-card-account");profile.setId("account-card-profile");message.setId("account-enrollment-result");code.setId("account-activation-code");enroll.setId("enroll-card-account");issue.setId("issue-card-account-code");
        for(Label label:List.of(profile,message,code))label.setWrapText(true);
        ServiceUi.primary(enroll);ServiceUi.feedback(message);code.setStyle("-fx-font-family: monospace; -fx-font-size: 18px;");
        getChildren().addAll(ServiceUi.text("Cấp tài khoản ứng dụng","page-title"),ServiceUi.text("Dùng số điện thoại đã lưu trên thẻ để đăng nhập Android hoặc web.","muted"),profile,message,code,new HBox(10,refresh,enroll,issue,done));
        refresh.setOnAction(e->readCard());enroll.setOnAction(e->execute("ENROLL"));
        issue.setOnAction(e->{var confirmation=new Alert(Alert.AlertType.CONFIRMATION,"Mã cũ sẽ hết hiệu lực. Bạn muốn cấp mã kích hoạt mới?",ButtonType.OK,ButtonType.CANCEL);confirmation.setOnHidden(event->{if(confirmation.getResult()==ButtonType.OK)execute("CODE");});confirmation.show();});
        done.setOnAction(e->{clearCode();finish.run();});codeClock.setCycleCount(Animation.INDEFINITE);controls();
    }
    public void session(BackendClient backend){clearSecrets();api=backend;controls();}
    public void readCard(){pendingEnrollment=null;clearCode();execute("STATUS");}
    private void execute(String purpose){
        if(busy||api==null||!customer.active())return;
        if(purpose.equals("CODE"))clearCode();
        char[] pin=customer.copyPin();UUID request=purpose.equals("ENROLL")?(pendingEnrollment==null?(pendingEnrollment=UUID.randomUUID()):pendingEnrollment):UUID.randomUUID();BackendClient backend=api;
        runner.run(()->{
            try{
                customer.requireCard(card);if(!card.supportsPhone())throw new IllegalStateException("Thẻ chưa hỗ trợ cấp tài khoản. Liên hệ nhân viên trên website.");
                card.verifyPin(pin.clone());var info=card.readProfile();if(info.phoneNumber()==null)throw new IllegalStateException("Thẻ chưa có SĐT. Liên hệ nhân viên cập nhật trên website.");
                String handle=card.identity().cardHandle();var challenge=backend.accountChallenge(request,handle,purpose);
                customer.requireCard(card);card.verifyPin(pin.clone());String proof=card.accountProof(challenge.path("payloadHex").asText());
                var result=backend.completeAccount(request,proof);return new View(info.name(),info.cardId(),info.phoneNumber(),result);
            }finally{Arrays.fill(pin,'\0');}
        },view->{
            if(!customer.active()){clearSecrets();return;}
            var account=view.result().path("account");state=account.path("state").asText();
            profile.setText(view.name()+"\nMã thẻ: "+view.cardCode()+"\nSĐT đăng nhập: "+view.phone());
            message.setText(switch(state){case "NOT_ISSUED"->"Thẻ chưa có tài khoản. Kiểm tra SĐT rồi xác nhận cấp.";case "PENDING_ACTIVATION"->"Tài khoản chờ kích hoạt. Lấy mã rồi tự đặt mật khẩu trên app/web.";case "ACTIVE"->"Đã có tài khoản. Đăng nhập bằng tài khoản được cấp.";default->"Tài khoản đang ngưng. Liên hệ nhân viên hỗ trợ.";});
            if(purpose.equals("ENROLL"))pendingEnrollment=null;
            var issued=view.result().path("issuedCode");if(!issued.isNull()&&!issued.isMissingNode()){codeClock.stop();activationCode=issued.path("code").asText();codeExpiresAt=java.time.Instant.parse(issued.path("expiresAt").asText());updateCodeCountdown();if(codeExpiresAt.isAfter(java.time.Instant.now()))codeClock.playFromStart();}
            controls();
        });
    }
    private record View(String name,String cardCode,String phone,JsonNode result){}
    private void updateCodeCountdown(){
        if(activationCode.isEmpty()||codeExpiresAt==null)return;
        long remaining=Math.max(0,(java.time.Duration.between(java.time.Instant.now(),codeExpiresAt).toMillis()+999)/1000);
        code.setText("Mã kích hoạt: "+activationCode+"\n"+(remaining==0?"Mã đã hết hạn. Cấp mã kích hoạt mới để tiếp tục.":"Còn hiệu lực: "+String.format(java.util.Locale.ROOT,"%02d:%02d",remaining/60,remaining%60)+" · Mã có hạn 5 phút."));
        if(remaining==0)codeClock.stop();controls();
    }
    private void clearCode(){codeClock.stop();activationCode="";codeExpiresAt=null;code.setText("");controls();}
    public void clearSecrets(){clearCode();profile.setText("");message.setText("");state="";pendingEnrollment=null;controls();}
    public void failure(String text){message.setText(text);}
    public void setBusy(boolean value){busy=value;controls();}
    private void controls(){boolean disabled=busy||api==null||!customer.active();refresh.setDisable(disabled);enroll.setDisable(disabled||!state.equals("NOT_ISSUED"));issue.setDisable(disabled||!state.equals("PENDING_ACTIVATION"));done.setDisable(code.getText().isEmpty());}
}
