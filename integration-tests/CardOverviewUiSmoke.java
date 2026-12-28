import javafx.application.*;
import javafx.animation.PauseTransition;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javafx.util.Duration;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

/** Card overview privacy, current wallet/pass, optional-read failures and card replacement. */
public class CardOverviewUiSmoke extends Application {
 CustomerUiFixture fixture;Stage stage;boolean finished;
 LocalDate passStart=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).minusDays(5);
 public void init()throws Exception{
  fixture=new CustomerUiFixture("card-overview");fixture.t0Only=true;
  fixture.card.verifyPin("123456".toCharArray());fixture.card.topUp(UUID.randomUUID(),0,123456);
  fixture.card.verifyPin("123456".toCharArray());fixture.card.renewPass(UUID.randomUUID(),1,3,passStart);fixture.card.endSession();
 }
 public void start(Stage stage){this.stage=stage;fixture.app.start(stage);await(()->!field("card-pin").isDisabled(),()->login(this::overview));}
 Node find(String id){stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();TabPane tabs=(TabPane)stage.getScene().lookup("#counter-tabs");Node local=tabs.getSelectionModel().getSelectedItem().getContent().lookup("#"+id);return local==null?stage.getScene().lookup("#"+id):local;}
 TextInputControl field(String id){return (TextInputControl)find(id);}
 ButtonBase button(String id){return (ButtonBase)find(id);}
 Label label(String id){return (Label)find(id);}
 void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
 void login(Runnable next){field("card-pin").setText("123456");button("start-customer-session").fire();await(()->find("counter-menu").isVisible(),()->{button("counter-information").fire();await(()->!button("read-full-profile").isDisabled()&&!button("profile-balance-toggle").isDisabled(),next);});}
 void overview(){try{
  check(label("profile-balance").getText().equals("***"),"Balance is masked by default");
  check(!label("profile-balance").getAccessibleText().contains("123"),"Hidden balance is not exposed in accessibility text");
  check(label("profile-pass-name").getText().equals("ALL30 — Liên tuyến"),"Registered package code and name are shown");
  check(label("profile-pass-routes").getText().contains("Xe buýt")&&label("profile-pass-routes").getText().contains("Tàu điện"),"Both registered routes are shown");
  var date=DateTimeFormatter.ofPattern("dd/MM/uuuu");check(label("profile-pass-dates").getText().equals(date.format(passStart)+" – "+date.format(passStart.plusDays(29))),"Pass dates are formatted for users");
  check(label("profile-pass-status").getText().equals("Đang hiệu lực"),"Active pass status is shown");snapshot("card-overview-hidden");
  button("profile-balance-toggle").fire();check(label("profile-balance").getText().equals("123.456 đ"),"Eye reveals actual source-card balance");snapshot("card-overview-visible");
  button("profile-balance-toggle").fire();check(label("profile-balance").getText().equals("***"),"Eye hides balance again");
  button("profile-balance-toggle").fire();button("read-full-profile").fire();check(label("profile-balance").getText().equals("***"),"Refresh hides the old balance immediately");
  await(()->!button("read-full-profile").isDisabled()&&!button("profile-balance-toggle").isDisabled(),this::navigate);
 }catch(Throwable error){fail(error);}}
 void navigate(){try{
  check(label("profile-balance").getText().equals("***"),"Refresh does not reveal balance");
  button("profile-balance-toggle").fire();button("counter-all-services").fire();check(label("profile-balance").getText().equals("***"),"Leaving information hides balance");
  button("counter-information").fire();await(()->!button("read-full-profile").isDisabled()&&!button("profile-balance-toggle").isDisabled(),this::unavailable);
 }catch(Throwable error){fail(error);}}
 void unavailable(){try{
  fixture.rejectWalletRead=true;fixture.rejectPassRead=true;button("read-full-profile").fire();
  await(()->!button("read-full-profile").isDisabled(),()->{
   check(label("read-profile").getText().equals("Nguyễn Văn An"),"Financial read failure preserves profile");
   check(label("profile-balance").getText().equals("***")&&button("profile-balance-toggle").isDisabled(),"Unavailable balance is not invented as zero");
   check(label("profile-pass-name").getText().equals("Chưa đọc được gói vé."),"Unknown package is distinct from no registration");
   fixture.rejectWalletRead=false;fixture.rejectPassRead=false;button("read-full-profile").fire();
   await(()->!button("read-full-profile").isDisabled()&&!button("profile-balance-toggle").isDisabled(),this::remove);
  });
 }catch(Throwable error){fail(error);}}
 void remove(){try{
  button("profile-balance-toggle").fire();fixture.present=false;
  await(()->find("customer-welcome").isVisible(),()->{
   check(label("profile-balance").getText().equals("***")&&button("profile-balance-toggle").isDisabled(),"Removal clears visible amount and disables reveal");
   check(label("profile-pass-routes").getText().isEmpty(),"Removal clears previous package");
   try{fixture.swap("b".repeat(32),"Chủ Thẻ Mới");}catch(Exception error){fail(error);return;}fixture.present=true;
   await(()->!field("card-pin").isDisabled(),()->login(this::newCustomer));
  });
 }catch(Throwable error){fail(error);}}
 void newCustomer(){try{
  check(label("profile-balance").getText().equals("***"),"Next customer starts masked");button("profile-balance-toggle").fire();
  check(label("profile-balance").getText().equals("0 đ"),"New customer sees their own actual zero balance");
  check(label("profile-pass-name").getText().equals("Chưa đăng ký gói vé")&&label("profile-pass-dates").getText().isEmpty(),"New card does not inherit previous registered package");
  finished=true;fixture.close();stage.close();Platform.exit();System.out.println("PASS: overview masks/reveals actual balance, shows active registered pass/routes/dates, masks after refresh/navigation/removal, preserves profile on unavailable finance data and clears previous customer data.");
 }catch(Throwable error){fail(error);}}
 void await(BooleanSupplier condition,Runnable next){await(condition,next,System.nanoTime()+TimeUnit.SECONDS.toNanos(15));}
 void await(BooleanSupplier condition,Runnable next,long deadline){try{if(condition.getAsBoolean()){next.run();return;}if(System.nanoTime()>deadline)throw new AssertionError("Card overview timeout");var pause=new PauseTransition(Duration.millis(70));pause.setOnFinished(e->await(condition,next,deadline));pause.play();}catch(Throwable error){fail(error);}}
 void snapshot(String name)throws Exception{var image=stage.getScene().snapshot(null);var out=new BufferedImage((int)image.getWidth(),(int)image.getHeight(),BufferedImage.TYPE_INT_ARGB);for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,image.getPixelReader().getArgb(x,y));ImageIO.write(out,"png",Path.of("integration-tests/target/"+name+".png").toFile());}
 void fail(Throwable error){if(finished)return;finished=true;error.printStackTrace();try{snapshot("card-overview-failure");}catch(Exception ignored){}fixture.close();Platform.exit();System.exit(1);}
 public static void main(String[] args){launch(args);}
}
