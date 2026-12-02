package vn.transport.backend.wallet;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.transport.backend.issuance.IssuanceFailure;
import static org.junit.jupiter.api.Assertions.*;


class TopUpServiceTest {
 private final TopUpService service=new TopUpService(new JdbcTemplate());
 private static final String HANDLE="a".repeat(32);
 private TopUpService.Request request(Integer counter,Long before,Long amount) {
  return new TopUpService.Request(UUID.randomUUID(),HANDLE,counter,before,amount);
 }
 @Test void refusesZeroUuidAndInvalidMoneyOrCounterBeforeAccessingDatabase() {
  for(var r:List.of(request(0,0L,0L),request(0,0L,5_000_001L),request(-1,0L,1L),request(32767,0L,1L),request(0,-1L,1L),request(0,10_000_001L,1L),new TopUpService.Request(new UUID(0,0),HANDLE,0,0L,1L))) {
   assertEquals(400,assertThrows(IssuanceFailure.class,()->service.reserve(r,"staff","QUAY-1",false)).status);
  }
 }
 @Test void requiresTerminalIdentityBeforeReserve() {
  assertEquals(403,assertThrows(IssuanceFailure.class,()->service.reserve(request(0,0L,1L),"staff",null,false)).status);
 }
 @Test void receiptValidationUsesReservedValuesAndBusinessOutcome() {
  var o=new TopUpService.Intent(UUID.fromString("00000000-0000-0000-0000-000000000001"),HANDLE,3,2_000_000L,9_000_000L,"PENDING","digest","staff","QUAY-1",null,null,java.time.Instant.EPOCH,null);
  var rejected=new TopUpService.Receipt(o.id(),HANDLE,4,2_000_000L,9_000_000L,9_000_000L,"REJECTED");
  assertDoesNotThrow(()->TopUpService.validateReceipt(o,rejected));
  for(var r:List.of(new TopUpService.Receipt(o.id(),HANDLE,4,2_000_000L,9_000_000L,11_000_000L,"SUCCESS"),new TopUpService.Receipt(o.id(),HANDLE,4,2_000_000L,9_000_000L,8_000_000L,"REJECTED"),new TopUpService.Receipt(o.id(),HANDLE,3,2_000_000L,9_000_000L,9_000_000L,"REJECTED"),new TopUpService.Receipt(o.id(),HANDLE,4,1L,9_000_000L,9_000_000L,"REJECTED"))) {
   assertEquals(409,assertThrows(IssuanceFailure.class,()->TopUpService.validateReceipt(o,r)).status);
  }
 }
 @Test void successfulReceiptMustEqualExactSumAndRejectionRequiresExceedingCap() {
  var o=new TopUpService.Intent(UUID.randomUUID(),HANDLE,0,1L,0L,"PENDING","digest","staff","QUAY-1",null,null,java.time.Instant.EPOCH,null);
  assertDoesNotThrow(()->TopUpService.validateReceipt(o,new TopUpService.Receipt(o.id(),HANDLE,1,1L,0L,1L,"SUCCESS")));
  assertEquals(409,assertThrows(IssuanceFailure.class,()->TopUpService.validateReceipt(o,new TopUpService.Receipt(o.id(),HANDLE,1,1L,0L,0L,"REJECTED"))).status);
  assertEquals(409,assertThrows(IssuanceFailure.class,()->TopUpService.validateReceipt(o,new TopUpService.Receipt(o.id(),HANDLE,1,1L,0L,2L,"SUCCESS"))).status);
 }
}

