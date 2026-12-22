package vn.transport.desktop;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import vn.transport.desktop.application.MaintenanceService;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.model.ConnectionState;
import vn.transport.desktop.persistence.IssuanceJournal;
import static org.junit.jupiter.api.Assertions.*;

class PinChangeTest {
 private static final String HANDLE="a".repeat(32);
 private static String identity(String handle){return "02"+handle+"01".repeat(16)+"9000";}
 private static final String METADATA="0001000008009000";

 @Test void validOldPinIsVerifiedAndTemporaryAuthenticationEnds() throws Exception {
  var script=new CardClientTest.Script(identity(HANDLE),METADATA,"9000","9000");
  var card=new CardClient(script);char[] secret="123456".toCharArray();
  var verified=new MaintenanceService(card,null,null).verifyPinForChange(secret);
  assertEquals(HANDLE,verified.cardHandle());assertEquals(1,verified.revision());
  assertArrayEquals(new char[6],secret);assertEquals(ConnectionState.APPLET_SELECTED,card.state());
  assertEquals(1,script.commands.stream().filter(c->c.getINS()==0x20).count());
  assertTrue(script.commands.stream().noneMatch(c->c.getINS()==0x51));
 }

 @Test void wrongOldPinNeverGrantsChangeContext() {
  var script=new CardClientTest.Script(identity(HANDLE),METADATA,"63C4","9000");
  char[] secret="000000".toCharArray();
  var error=assertThrows(CardError.class,()->new MaintenanceService(new CardClient(script),null,null).verifyPinForChange(secret));
  assertEquals(0x63C4,error.sw());assertArrayEquals(new char[6],secret);
  assertTrue(script.commands.stream().noneMatch(c->c.getINS()==0x51));
 }

 @Test void malformedOldPinDoesNotConsumeCardAttempts() {
  var script=new CardClientTest.Script("9000");char[] secret="123".toCharArray();
  assertThrows(IllegalArgumentException.class,()->new MaintenanceService(new CardClient(script),null,null).verifyPinForChange(secret));
  assertArrayEquals(new char[3],secret);
  assertTrue(script.commands.stream().noneMatch(c->c.getINS()==0x20||c.getINS()==0x51));
 }

 @Test void anotherCardCannotReuseVerificationOrReceiveOldPin() throws Exception {
  var script=new CardClientTest.Script(identity(HANDLE),METADATA,"9000","9000",identity("b".repeat(32)));
  var service=new MaintenanceService(new CardClient(script),null,null);
  var verified=service.verifyPinForChange("123456".toCharArray());
  char[] old="123456".toCharArray(),next="654321".toCharArray();
  assertThrows(IllegalStateException.class,()->service.changePin(verified,old,next));
  assertArrayEquals(new char[6],old);assertArrayEquals(new char[6],next);
  assertEquals(1,script.commands.stream().filter(c->c.getINS()==0x20).count());
  assertTrue(script.commands.stream().noneMatch(c->c.getINS()==0x51));
 }

 @Test void changedRevisionRequiresAnotherOldPinVerification() throws Exception {
  var script=new CardClientTest.Script(identity(HANDLE),METADATA,"9000","9000",identity(HANDLE),"0002000008009000");
  var service=new MaintenanceService(new CardClient(script),null,null);
  var verified=service.verifyPinForChange("123456".toCharArray());
  assertThrows(IllegalStateException.class,()->service.changePin(verified,"123456".toCharArray(),"654321".toCharArray()));
  assertEquals(1,script.commands.stream().filter(c->c.getINS()==0x20).count());
  assertTrue(script.commands.stream().noneMatch(c->c.getINS()==0x51));
 }

 @Test void missingOldPinVerificationCannotTouchCard() {
  var script=new CardClientTest.Script();char[] old="123456".toCharArray(),next="654321".toCharArray();
  assertThrows(IllegalStateException.class,()->new MaintenanceService(new CardClient(script),null,null).changePin(null,old,next));
  assertTrue(script.commands.isEmpty());assertArrayEquals(new char[6],old);assertArrayEquals(new char[6],next);
 }
 @Test void sameNewPinIsRejectedBeforeAnyCardAccessAndBothCopiesAreErased(){
  var script=new CardClientTest.Script();char[] old="123456".toCharArray(),next="123456".toCharArray();
  var verified=new MaintenanceService.PinChangeContext(HANDLE,1);
  var error=assertThrows(IllegalArgumentException.class,()->new MaintenanceService(new CardClient(script),null,null).changePin(verified,old,next));
  assertEquals("PIN mới phải khác PIN cũ.",error.getMessage());assertTrue(script.commands.isEmpty());assertArrayEquals(new char[6],old);assertArrayEquals(new char[6],next);
 }
 @Test void directSubmitCannotReserveOrWriteSamePin(@TempDir Path temporary)throws Exception{
  var script=new CardClientTest.Script("9000");char[] old="654321".toCharArray(),next="654321".toCharArray();
  try(var journal=new IssuanceJournal(temporary.resolve("journal.sqlite"))){
   var service=new MaintenanceService(new CardClient(script),null,journal);
   var error=assertThrows(IllegalArgumentException.class,()->service.submit("PIN",null,null,0,old,next,null,null));
   assertEquals("PIN mới phải khác PIN cũ.",error.getMessage());assertNull(journal.pending());
  }
  assertTrue(script.commands.stream().allMatch(c->c.getINS()==0x11));assertArrayEquals(new char[6],old);assertArrayEquals(new char[6],next);
 }
}
