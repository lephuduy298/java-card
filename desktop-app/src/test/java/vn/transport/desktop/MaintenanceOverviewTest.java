package vn.transport.desktop;

import org.junit.jupiter.api.Test;
import vn.transport.desktop.application.MaintenanceService;
import vn.transport.desktop.card.client.*;
import static org.junit.jupiter.api.Assertions.*;

class MaintenanceOverviewTest {
 static final String HANDLE="a".repeat(32),METADATA="0001000008009000";
 static String identity(String handle){return "02"+handle+"01".repeat(16)+"9000";}
 static final String PROFILE="010006544330303031020003416E6E03000407D0060F040001009000";
 @Test void readsProfileWalletAndPassWithinOneVerifiedCardSession()throws Exception{
  var script=new CardClientTest.Script(identity(HANDLE),"0201053F9000","9000",PROFILE,METADATA,METADATA,"0000000186A09000","00".repeat(9)+"9000",identity(HANDLE),"9000");
  char[] pin="123456".toCharArray();var result=new MaintenanceService(new CardClient(script),null,null).overview(pin);
  assertEquals("Ann",result.card().profile().name());assertEquals(100000,result.wallet().balance());assertEquals(0,result.pass().passScope());
  assertEquals("",result.walletIssue());assertEquals("",result.passIssue());assertArrayEquals(new char[6],pin);
  assertEquals(1,script.commands.stream().filter(command->command.getINS()==0x20).count());
 }
 @Test void unavailableWalletAndPassDoNotHideSuccessfullyReadProfile()throws Exception{
  var script=new CardClientTest.Script(identity(HANDLE),"0201051F9000","9000",PROFILE,METADATA,METADATA,"6D00","6D00",identity(HANDLE),"9000");
  var result=new MaintenanceService(new CardClient(script),null,null).overview("123456".toCharArray());
  assertEquals("Ann",result.card().profile().name());assertNull(result.wallet());assertNull(result.pass());assertFalse(result.walletIssue().isBlank());assertFalse(result.passIssue().isBlank());
 }
 @Test void oldProfileOnlyAppletIsNotSentUnsupportedFinancialCommands()throws Exception{
  var script=new CardClientTest.Script(identity(HANDLE),"020105039000","9000",PROFILE,METADATA,METADATA,identity(HANDLE),"9000");
  var result=new MaintenanceService(new CardClient(script),null,null).overview("123456".toCharArray());
  assertEquals("Ann",result.card().profile().name());assertNull(result.wallet());assertNull(result.pass());
  assertTrue(script.commands.stream().noneMatch(command->command.getINS()==0x60||command.getINS()==0x63));
 }
 @Test void replacementCardCannotProduceAnOverviewCombiningTwoCustomers(){
  var script=new CardClientTest.Script(identity(HANDLE),"0201053F9000","9000",PROFILE,METADATA,METADATA,"0000000186A09000","00".repeat(9)+"9000",identity("b".repeat(32)),"9000");
  char[] pin="123456".toCharArray();var error=assertThrows(CardError.class,()->new MaintenanceService(new CardClient(script),null,null).overview(pin));
  assertEquals(CardError.Kind.CONNECTION,error.kind());assertArrayEquals(new char[6],pin);
 }
 @Test void rejectedPinIsNeverTreatedAsAnOptionalFinancialReadFailure(){
  var script=new CardClientTest.Script(identity(HANDLE),"0201053F9000","9000",PROFILE,METADATA,METADATA,"63C4","9000");
  char[] pin="123456".toCharArray();var error=assertThrows(CardError.class,()->new MaintenanceService(new CardClient(script),null,null).overview(pin));
  assertEquals(CardError.Kind.WRONG_PIN,error.kind());assertArrayEquals(new char[6],pin);
 }
}
