import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.stage.Stage;
import java.util.*;

/** Reproduces the live FF card whose GET_BOOKING_FEATURES returns 6D00. */
public final class LegacyPricingUiSmoke extends PricingUiSmoke {
 @Override public void init()throws Exception{super.init();fixture.bookingFeaturesOverride=0;}
 @Override void discount(){try{
  check(text("travel-state").contains("200.000"),"Old card keeps readable wallet");check(text("pass-discount").contains("Học sinh")&&text("pass-discount").contains("60%"),"Legacy card category determines preview discount");
  check(text("pass-price-1").contains("80.000")&&text("pass-price-2").contains("120.000")&&text("pass-price-3").contains("180.000"),"All discounted preview prices remain visible");
  check(button("renew-pass").isDisabled()&&lookup("pass-fee-confirmed")==null,"Unsupported wallet payment disabled; cash option absent");check(lookup("pass-start-date-field")==null,"No start picker");check(text("travel-result").contains("phiên bản cũ")&&text("travel-result").contains("tham khảo"),"Actionable compatibility notice visible on read");
  button("renew-pass").fire();check(fixture.renewCommands.get()==0&&fixture.intents.isEmpty(),"Unsupported purchase cannot create pending work");
  button("read-travel-state").fire();ready(()->{check(text("travel-state").contains("200.000")&&text("pass-discount").contains("60%"),"Refresh retains balance and discounts without failed purchase");save("legacy-pricing-preview",this::upgraded);});
 }catch(Throwable error){fail(error);}}
 void upgraded(){try{
  fixture.bookingFeaturesOverride=null;fixture.card.connect("source-harness");button("read-travel-state").fire();ready(()->{
   check(!button("renew-pass").isDisabled(),"New applet features rechecked after reconnect");check(lookup("pass-start-date-field")==null&&text("pass-booking-preview").contains("Hiệu lực:"),"Updated card previews automatic dates");check(text("travel-result").isEmpty(),"Upgrade notice removed once supported");
   button("renew-pass").fire();ready(()->{check(text("travel-state").contains("120.000")&&text("travel-result").contains("80.000"),"Updated card buys once with student discount");check(fixture.renewCommands.get()==1,"Single payment after reconnect");finish();});
  });
 }catch(Throwable error){fail(error);}}
 @Override void finish(){finished=true;fixture.close();stage.close();javafx.application.Platform.exit();System.out.println("PASS: legacy FF/6D00 card shows wallet and student discount preview, blocks incompatible writes without pending work, and refreshed new features enable a single discounted purchase.");}
 public static void main(String[] args){launch(args);}
}
