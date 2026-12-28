import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.stage.Window;
import java.time.LocalDate;
import java.util.UUID;

/** Real customer window + source applet + issuer proof verification, no live devices or data. */
public final class AccountEnrollmentUiSmoke extends ServiceCounterUiSmoke {
 @Override public void init()throws Exception{
  fixture=new CustomerUiFixture("account-enrollment-ui",true,true);
  fixture.card.verifyPin("123456".toCharArray());fixture.card.updateProfile(UUID.randomUUID(),1,"Nguyễn Văn An",LocalDate.of(2000,6,15),0,"0912345678");fixture.card.endSession();
 }
 @Override void welcome(){try{
  check(!counterOpen(),"Account service gated by customer PIN");field("card-pin").setText("123456");button("start-customer-session").fire();
  await(()->counterOpen(),()->{button("counter-enroll-account").fire();await(()->!button("enroll-card-account").isDisabled(),this::enrollAccount);});
 }catch(Throwable error){fail(error);}}
 void enrollAccount(){try{
  check(((Label)lookup("account-card-profile")).getText().contains("0912345678"),"Phone read from actual card");button("enroll-card-account").fire();
  await(()->!button("issue-card-account-code").isDisabled(),()->{
   check(fixture.accountCreates.get()==1,"One pending account");
   Platform.runLater(()->{for(Window window:java.util.List.copyOf(Window.getWindows()))if(window.isShowing()&&window.getScene()!=null&&window.getScene().getRoot() instanceof DialogPane dialog){((ButtonBase)dialog.lookupButton(ButtonType.OK)).fire();return;}});
   button("issue-card-account-code").fire();await(()->!((Label)lookup("account-activation-code")).getText().isEmpty(),this::delivered);
  });
 }catch(Throwable error){fail(error);}}
 void delivered(){try{
  check(((Label)lookup("account-activation-code")).getText().contains("c".repeat(24)),"Code delivered only after card proof");check(fixture.logins.get()==0,"No administrator login at customer counter");
  save("account-enrollment-counter",()->{button("complete-account-enrollment").fire();await(()->!field("card-pin").isDisabled(),()->{
   check(!counterOpen(),"Finish ends customer session");check(((Label)lookup("account-activation-code")).getText().isEmpty(),"No activation code remains for next customer");finish();
  });});
 }catch(Throwable error){fail(error);}}
 @Override void finish(){finished=true;fixture.close();stage.close();Platform.exit();System.out.println("PASS: JavaFX fifth service, PIN gate, actual card phone, account proof, one enrollment, explicit activation-code confirmation, finish erases code/session; no admin login.");}
 public static void main(String[] args){launch(args);}
}
