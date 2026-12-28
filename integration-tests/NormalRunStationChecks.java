import java.nio.file.*;
import java.time.*;
import java.util.Arrays;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.*;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Actual normally configured backend + production desktop transport + existing owned native card. */
public final class NormalRunStationChecks {
 static void check(boolean value,String text){if(!value)throw new IllegalStateException(text);}
 public static void main(String[] args)throws Exception{
  Path root=DesktopPaths.root();
  try(var transport=new NativeSimulatorTransport();var journal=new IssuanceJournal(root.resolve(".local/normal-run/stations.sqlite"))){
   var card=new CardClient(transport);card.connect(NativeSimulatorTransport.READER);
   check(card.identity().cardHandle().equals("ca0a2f4cd063c422f4a41e0855a6b622"),"Existing isolated card identity must be retained");
   var bus=new BackendClient("http://127.0.0.1:8080",root.resolve(".local/bus-terminal-credentials.properties"));bus.connectDevice();
   var metro=new BackendClient("http://127.0.0.1:8080",root.resolve(".local/metro-terminal-credentials.properties"));metro.connectDevice();
   var day=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));String handle=card.identity().cardHandle();
   check(new TravelService(card,bus,journal).submitTrip(handle,1,1,day,false).charge()==0,"Bus pass read without PIN");
   check(new TravelService(card,metro,journal).submitTrip(handle,2,1,day,false).status().equals("REJECTED"),"Wrong route without wallet permission must reject");
   check(new TravelService(card,metro,journal).submitTrip(handle,2,1,day,true).balanceAfter()==140000,"One actual metro fare15000, starting balance155000");
   card.verifyPin("654321".toCharArray());check(card.wallet().balance()==140000,"Native encrypted wallet readback");
   check(card.readProfile().name().equals("Hồ sơ mã hóa đã sửa"),"Native profile retained across ordinary desktop handoff");
   byte[] image=card.readPhoto();check(image.length>10&&(image[0]&255)==255&&(image[1]&255)==216,"Native encrypted photo readable");Arrays.fill(image,(byte)0);
   card.disconnect();
  }
  Files.writeString(root.resolve(".local/normal-run/stations-pass.txt"),"PASS normal backend8080/original device credentials -> native transport19225: bus/pass0, metro/no-wallet rejected, metro15000 ->140000; original PIN/profile/photo readback. No original PCSC reader accessed.");
  System.out.println("PASS normal-run native stations; isolated card balance140000 before subsequent web acceptance.");
 }
}
