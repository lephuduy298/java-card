package vn.transport.backend.wallet;
import java.util.*;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import vn.transport.backend.issuance.IssuanceFailure;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TerminalTopUpScopeTest {
 final String handle="a".repeat(32),actor="device-test",terminal="QUAY-TEST";
 final TopUpService.Request request=new TopUpService.Request(UUID.randomUUID(),handle,0,0L,20000L);
 @Test void deviceCanServeAnyConfirmedCardWithoutTakingAdminOwnership(){
  var service=mock(TopUpService.class);var controller=new TopUpController(service,null,null);
  var auth=new UsernamePasswordAuthenticationToken(actor,null,List.of(new SimpleGrantedAuthority("ROLE_TERMINAL")));
  controller.reserve(request,auth,terminal,null);verify(service).reserve(request,actor,terminal,false,true);
  controller.lookup(request.id(),auth,terminal);verify(service).owned(request.id(),actor,terminal,false);
  controller.confirm(request.id(),null,auth,terminal,null);verify(service).confirm(request.id(),null,actor,terminal,false);
 }
 @Test void deviceCannotReuseHumanIntentEvenForCardItMayServe(){
  var old=new TopUpService.Intent(request.id(),handle,0,20000L,0L,"PENDING","digest","human",terminal,null,null,Instant.EPOCH,null);
  var db=new JdbcTemplate(){
   @Override public List<Map<String,Object>> queryForList(String sql,Object... args){return List.of(Map.of("created_by","human","status","CONFIRMED"));}
   @Override public <T>List<T> queryForList(String sql,Class<T> type,Object... args){if(sql.contains("discarded_card_attempts"))return List.of();throw new AssertionError(sql);}
   @Override public <T>T queryForObject(String sql,Class<T> type,Object... args){return type==Boolean.class?type.cast(false):type.cast(0);}
   @Override public <T>List<T> query(String sql,RowMapper<T> mapper,Object... args){return (List<T>)List.of(old);}
  };
  var service=new TopUpService(db);
  assertEquals(403,assertThrows(IssuanceFailure.class,()->service.reserve(request,actor,terminal,false,true)).status);
  assertEquals(403,assertThrows(IssuanceFailure.class,()->service.owned(request.id(),actor,terminal,false)).status);
 }
 @Test void deviceCannotUseUnconfirmedCard(){
  var db=new JdbcTemplate(){@Override public List<Map<String,Object>> queryForList(String sql,Object... args){return List.of(Map.of("created_by","human","status","PREPARED"));}};
  assertEquals(409,assertThrows(IssuanceFailure.class,()->new TopUpService(db).reserve(request,actor,terminal,false,true)).status);
 }
}
