package vn.transport.desktop;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import vn.transport.desktop.application.TopUpService;
import vn.transport.desktop.application.TravelService;
import vn.transport.desktop.card.client.*;
import static org.junit.jupiter.api.Assertions.*;

class AuthenticatedReadServiceTest {
 private static final String HANDLE="a".repeat(32);
 private static String identity(String handle){return "02"+handle+"01".repeat(16)+"9000";}
 private static long verifies(CardClientTest.Script script){return script.commands.stream().filter(command->command.getINS()==0x20).count();}

 @Test void walletReadReauthenticatesSameCardOnceWithoutAskingForAnotherPin()throws Exception{
  var script=new CardClientTest.Script(identity(HANDLE),"0201051F9000","9000","6982",identity(HANDLE),"9000","0000000186A09000","9000");
  char[] pin="123456".toCharArray();var read=new TopUpService(new CardClient(script),null,null).read(pin);
  assertEquals(100000,read.wallet().balance());assertEquals(2,verifies(script));assertArrayEquals(new char[6],pin);
  assertEquals(2,script.commands.stream().filter(command->command.getINS()==0x60).count());
 }
 @Test void passReadRecoversIndependentlyWhenWalletReadAlreadySucceeded()throws Exception{
  var script=new CardClientTest.Script(identity(HANDLE),"0201051F9000","9000","0000000000009000","6982",identity(HANDLE),"9000","00".repeat(9)+"9000","9000");
  char[] pin="123456".toCharArray();var read=new TravelService(new CardClient(script),null,null).read(pin);
  assertEquals(0,read.pass().passScope());assertEquals(2,verifies(script));assertArrayEquals(new char[6],pin);
  assertEquals(1,script.commands.stream().filter(command->command.getINS()==0x60).count());
 }
 @Test void repeatedAuthenticationRefusalDoesNotLoopOrConsumeRepeatedPinAttempts(){
  var script=new CardClientTest.Script(identity(HANDLE),"0201051F9000","9000","6982",identity(HANDLE),"9000","6982","9000");
  char[] pin="123456".toCharArray();var error=assertThrows(CardError.class,()->new TopUpService(new CardClient(script),null,null).read(pin));
  assertEquals(CardError.Kind.AUTH_REQUIRED,error.kind());assertEquals(2,verifies(script));assertArrayEquals(new char[6],pin);
 }
 @Test void replacementCardNeverReceivesCachedPinDuringReadRecovery(){
  var script=new CardClientTest.Script(identity(HANDLE),"0201051F9000","9000","6982",identity("b".repeat(32)),"9000");
  char[] pin="123456".toCharArray();var error=assertThrows(CardError.class,()->new TopUpService(new CardClient(script),null,null).read(pin));
  assertEquals(CardError.Kind.CONNECTION,error.kind());assertEquals(1,verifies(script));assertArrayEquals(new char[6],pin);
 }
 @Test void wrongPinAndUnsupportedCommandsAreNotRetriedAsAuthenticationLoss(){
  for(String response:new String[]{"63C4","6D00"}){
   var script=new CardClientTest.Script(identity(HANDLE),"0201051F9000","9000",response,"9000");
   char[] pin="123456".toCharArray();assertThrows(CardError.class,()->new TopUpService(new CardClient(script),null,null).read(pin));
   assertEquals(1,verifies(script));assertTrue(Arrays.equals(new char[6],pin));
  }
 }
}
