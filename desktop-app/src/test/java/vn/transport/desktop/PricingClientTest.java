package vn.transport.desktop;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import java.nio.*;
import java.time.LocalDate;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.model.*;

class PricingClientTest {
 static FarePolicy policy(){return new FarePolicy(1,List.of(200000,300000,450000),List.of(8000,15000),List.of(0,60,40,80),List.of(0,60,40,80));}
 static String receipt(UUID id,FareQuote price){byte[] raw=HexFormat.of().parseHex(ScheduledPassTest.receipt(id,2,3,1,true,price.payable(),500000,500000-price.payable(),1,0,List.of(ScheduledPassTest.p(1,"2026-12-02","2026-12-31"))));var b=ByteBuffer.allocate(raw.length+13).put(raw,0,raw.length-2).putInt(price.version()).putInt(price.basePrice());for(int d:price.discounts())b.put((byte)d);b.put((byte)price.priorityCode()).putShort((short)0x9000);return HexFormat.of().formatHex(b.array());}
 @Test void defaultPricesForEveryCategoryAndIntegerRounding(){
  assertEquals(80000,policy().quote("RENEW",1,1).payable());assertEquals(120000,policy().quote("RENEW",1,2).payable());assertEquals(40000,policy().quote("RENEW",1,3).payable());assertEquals(3200,policy().quote("TRIP",1,1).payable());assertEquals(9000,policy().quote("TRIP",2,2).payable());assertEquals(3000,policy().quote("TRIP",2,3).payable());assertEquals(80001,FareQuote.of(1,200001,List.of(0,60,40,80),1).payable());
 }
 @Test void rejectInvalidAmountsRatesAndCalculatedTotals(){
  assertThrows(IllegalArgumentException.class,()->new FareQuote(1,200000,List.of(0,60,40,80),1,20000));assertThrows(IllegalArgumentException.class,()->FareQuote.of(1,0,List.of(0,60,40,80),1));assertThrows(IllegalArgumentException.class,()->FareQuote.of(1,200000,List.of(0,101,40,80),1));assertThrows(IllegalArgumentException.class,()->FareQuote.of(1,200000,List.of(20,60,40,80),1));
 }
 @Test void commandAndReceiptBindServerSnapshotAndActualCategory()throws Exception{
  UUID id=UUID.randomUUID();var price=policy().quote("RENEW",1,1);var script=new CardClientTest.Script("039000","019000",receipt(id,price));var card=new CardClient(script);assertTrue(card.supportsDynamicPricing());assertTrue(card.supportsCustomPassStart());assertEquals(1,card.pricingPriority());var result=card.bookPassPriced(id,1,1,LocalDate.of(2026,12,2),true,null,price);assertEquals(price,result.pricing());assertEquals(36,script.commands.getLast().getNc());assertEquals(80000,result.charge());assertEquals(List.of(0x15,0x16,0x7B),script.commands.stream().map(c->c.getINS()).toList());
  var wrong=new CardClient(new CardClientTest.Script(receipt(id,policy().quote("RENEW",1,2))));assertThrows(CardError.class,()->wrong.bookPassPriced(id,1,1,LocalDate.of(2026,12,2),true,null,price));
 }
 @Test void quoteJsonHasOnlyTheAgreedContractFields()throws Exception{var node=new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(policy().quote("RENEW",1,1));var keys=new HashSet<String>();node.fieldNames().forEachRemaining(keys::add);assertEquals(Set.of("version","basePrice","discounts","priorityCode","payable"),keys);}
}
