package vn.transport.backend;
import java.time.*;import java.util.*;import java.util.concurrent.*;
import org.junit.jupiter.api.*;import org.springframework.beans.factory.annotation.Autowired;import org.springframework.boot.test.context.SpringBootTest;import org.springframework.test.context.ActiveProfiles;import org.springframework.jdbc.core.JdbcTemplate;import org.springframework.transaction.PlatformTransactionManager;import org.springframework.transaction.support.TransactionTemplate;
import vn.transport.backend.issuance.*;import vn.transport.backend.travel.*;import vn.transport.backend.wallet.*;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest @ActiveProfiles("test")
class TravelConcurrencyIntegrationTest {
 @Autowired JdbcTemplate db;@Autowired IssuanceService issuance;@Autowired TravelService travel;@Autowired TopUpService topup;@Autowired PlatformTransactionManager manager;
 @Test void concurrentReserveAfterRepeatableReadsHasOnlyOnePendingFinancialWrite()throws Exception {
  assertEquals("transport_admin_test",db.queryForObject("SELECT DATABASE()",String.class));
  String terminal="CONCURRENT-"+UUID.randomUUID().toString().substring(0,8).toUpperCase(),actor="travel_race";
  db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Concurrent','QUAY_DICH_VU',?)",terminal,TerminalBootstrap.hash("a".repeat(64)));
  var c=issuance.reserve(UUID.randomUUID(),"Race",LocalDate.of(2000,1,1),0,actor,terminal);String h=c.cardHandle();
  issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,h,c.cardCode(),c.fullName(),c.birthDate(),0),actor,terminal);
  try(var pool=Executors.newFixedThreadPool(2)) {
   var ready=new CountDownLatch(2);var start=new CountDownLatch(1);
   java.util.function.Function<Boolean,Boolean> reserve=renew->new TransactionTemplate(manager).execute(tx->{
    db.queryForObject("SELECT revision FROM card_profiles WHERE card_handle=?",Integer.class,h);ready.countDown();
    try{if(!start.await(5,TimeUnit.SECONDS))throw new IllegalStateException("barrier timeout");}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IllegalStateException(ex);}
    try{if(renew)travel.reserve(new TravelService.Request(UUID.randomUUID(),h,0,0L,"RENEW",1,0,LocalDate.of(2026,12,2),false,true),actor,terminal,false);else topup.reserve(new TopUpService.Request(UUID.randomUUID(),h,0,0L,100L),actor,terminal,false);return true;}
    catch(IssuanceFailure ex){assertEquals(409,ex.status);tx.setRollbackOnly();return false;}
   });
   var a=pool.submit(()->reserve.apply(true));var b=pool.submit(()->reserve.apply(false));assertTrue(ready.await(5,TimeUnit.SECONDS));start.countDown();assertNotEquals(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS));
   assertEquals(1,db.queryForObject("SELECT (SELECT COUNT(*) FROM travel_intents WHERE card_handle=?)+(SELECT COUNT(*) FROM top_up_intents WHERE card_handle=?)",Integer.class,h,h));
  }finally{db.update("DELETE FROM travel_intents WHERE card_handle=?",h);db.update("DELETE FROM top_up_intents WHERE card_handle=?",h);db.update("DELETE FROM card_profiles WHERE card_handle=?",h);db.update("DELETE FROM card_issuances WHERE card_handle=?",h);db.update("DELETE FROM terminals WHERE terminal_id=?",terminal);db.update("DELETE FROM audit_logs WHERE actor=?",actor);}
 }
}
