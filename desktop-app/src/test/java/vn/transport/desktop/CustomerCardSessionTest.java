package vn.transport.desktop;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import vn.transport.desktop.application.CustomerCardSession;
import vn.transport.desktop.card.client.CardClient;
import static org.junit.jupiter.api.Assertions.*;

class CustomerCardSessionTest {
 private static final String HANDLE="a".repeat(32);
 @Test void consumesInputAndErasesAllCopiesAtEnd(){
  var session=new CustomerCardSession();char[] input="123456".toCharArray();session.open(HANDLE,input);
  assertArrayEquals(new char[6],input);char[] copy=session.copyPin();assertEquals("123456",new String(copy));
  session.close();assertFalse(session.active());assertArrayEquals(new char[6],copy);assertEquals(0,session.copyPin().length);
 }
 @Test void operationBatchIsWipedEvenWhenGuardFails()throws Exception{
  var session=new CustomerCardSession();session.open(HANDLE,"123456".toCharArray());char[] copy=session.copyPin();
  var script=new CardClientTest.Script("02"+"b".repeat(32)+"01".repeat(16)+"9000");
  try(var secrets=session.takeIssued()){assertThrows(IllegalStateException.class,()->session.requireCard(new CardClient(script)));}
  assertFalse(session.active());assertArrayEquals(new char[6],copy);assertTrue(script.commands.stream().noneMatch(c->c.getINS()==0x20));
 }
 @Test void idleExpiryAndTouchUseMonotonicClock(){
  var clock=new AtomicLong();var session=new CustomerCardSession(clock::get,100);session.open(HANDLE,"123456".toCharArray());
  clock.set(99);assertTrue(session.active());session.touch();clock.set(198);assertTrue(session.active());
  char[] copy=session.copyPin();clock.set(298);assertFalse(session.active());assertArrayEquals(new char[6],copy);
 }
 @Test void newCustomerCannotInheritOldPin(){
  var session=new CustomerCardSession();session.open(HANDLE,"123456".toCharArray());char[] old=session.copyPin();
  session.open("b".repeat(32),"654321".toCharArray());assertArrayEquals(new char[6],old);assertEquals("654321",new String(session.copyPin()));session.close();
 }
 @Test void correctCardCheckDoesNotSendPin()throws Exception{
  var session=new CustomerCardSession();session.open(HANDLE,"123456".toCharArray());
  var script=new CardClientTest.Script("02"+HANDLE+"01".repeat(16)+"9000");session.requireCard(new CardClient(script));
  assertTrue(session.active());assertEquals(1,script.commands.size());assertEquals(0x12,script.commands.getFirst().getINS());session.close();
 }
 @Test void invalidPinNeverStartsSession(){
  var session=new CustomerCardSession();char[] input="12x456".toCharArray();
  assertThrows(IllegalArgumentException.class,()->session.open(HANDLE,input));assertArrayEquals(new char[6],input);assertFalse(session.active());
 }
}