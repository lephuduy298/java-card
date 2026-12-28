package vn.transport.backend.maintenance;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.*;
import vn.transport.backend.issuance.IssuanceFailure;
import static org.junit.jupiter.api.Assertions.*;

/** Runs the reservation policy without a database or provisioned terminal. */
class CounterPriorityPolicyTest {
 static final String HANDLE="a".repeat(32),ACTOR="staff",TERMINAL="COUNTER-TEST";
 static final LocalDate BIRTH=LocalDate.of(1999,2,3);
 static class Records extends JdbcTemplate {
  MaintenanceService.Snapshot current;MaintenanceService.Operation operation;int inserts;
  Records(int priority){current=new MaintenanceService.Snapshot(HANDLE,1,"Original",BIRTH,priority,0,Instant.EPOCH);}
  @Override public List<Map<String,Object>> queryForList(String sql,Object... args){return List.of(Map.of("created_by",ACTOR,"status","CONFIRMED"));}
  @Override public <T>List<T> queryForList(String sql,Class<T> type,Object... args){return List.of();}
  @Override public <T>T queryForObject(String sql,Class<T> type,Object... args){if(sql.contains("discarded_card_attempts"))return type.cast(0);if(type==Boolean.class)return type.cast(false);if(type==Integer.class)return type.cast(current.revision());if(type==Long.class)return type.cast(0L);throw new AssertionError(sql);}
  @Override @SuppressWarnings("unchecked") public <T>List<T> query(String sql,RowMapper<T> mapper,Object... args){
   if(sql.contains("FROM card_profiles"))return List.of((T)current);
   if(sql.contains("FROM card_operations"))return operation==null?List.of():List.of((T)operation);
   throw new AssertionError(sql);
  }
  @Override public int update(String sql,Object... args){
   if(sql.startsWith("INSERT INTO card_operations")){
    inserts++;operation=new MaintenanceService.Operation(UUID.fromString((String)args[0]),(String)args[1],(String)args[2],(Integer)args[3],(String)args[4],(LocalDate)args[5],(Integer)args[6],(Integer)args[7],(String)args[8],(String)args[9],(String)args[10],"PENDING",Instant.EPOCH,null,"PIN");
   }else if(!sql.startsWith("INSERT INTO audit_logs"))throw new AssertionError(sql);
   return 1;
  }
 }
 MaintenanceService.Request request(UUID id,int revision,int priority){return new MaintenanceService.Request(id,HANDLE,"PROFILE",revision,"Updated Name",BIRTH,priority,0,null);}
 @Test void counterKeepsEveryExistingCategoryWhileUpdatingPersonalDetails(){
  for(int priority=0;priority<=3;priority++){
   var db=new Records(priority);var result=new MaintenanceService(db,null).reserve(request(UUID.randomUUID(),1,priority),ACTOR,TERMINAL,false,false);
   assertEquals(priority,result.priorityCode());assertEquals("Updated Name",result.fullName());assertEquals(1,db.inserts);
  }
 }
 @Test void counterRejectsAnyCategoryChangeEvenWithAdminScope(){
  for(int current=0;current<=3;current++)for(int requested=0;requested<=3;requested++)if(current!=requested)for(boolean admin:List.of(false,true)){
   var db=new Records(current);var service=new MaintenanceService(db,null);var request=request(UUID.randomUUID(),1,requested);
   assertEquals(403,assertThrows(IssuanceFailure.class,()->service.reserve(request,ACTOR,TERMINAL,admin,false)).status);
   assertEquals(0,db.inserts);assertNull(db.operation);
  }
 }
 @Test void existingAuthorizedWebsiteWorkflowStillCanPrepareCategoryUpdate(){
  var db=new Records(0);var result=new MaintenanceService(db,null).reserve(request(UUID.randomUUID(),1,2),ACTOR,null,false,true);
  assertEquals(2,result.priorityCode());assertNull(result.terminalId());assertEquals(1,db.inserts);
 }
 @Test void staleProfileIsRejectedBeforeAnyReservation(){
  var db=new Records(1);var service=new MaintenanceService(db,null);
  assertEquals(409,assertThrows(IssuanceFailure.class,()->service.reserve(request(UUID.randomUUID(),2,1),ACTOR,TERMINAL,false,false)).status);assertEquals(0,db.inserts);
 }
 @Test void retryStillReturnsOriginalOperationWithoutCreatingAnother(){
  var db=new Records(1);var service=new MaintenanceService(db,null);var request=request(UUID.randomUUID(),1,1);var first=service.reserve(request,ACTOR,TERMINAL,false,false);
  db.current=new MaintenanceService.Snapshot(HANDLE,2,"Later profile",BIRTH,2,0,Instant.EPOCH);
  assertEquals(first,service.reserve(request,ACTOR,TERMINAL,false,false));assertEquals(1,db.inserts);
 }
 @Test void pinChangesDoNotAcceptOrModifyCategory(){
  var db=new Records(2);var request=new MaintenanceService.Request(UUID.randomUUID(),HANDLE,"PIN",1,null,null,null,0,null);
  var result=new MaintenanceService(db,null).reserve(request,ACTOR,TERMINAL,false,false);
  assertEquals("PIN",result.kind());assertNull(result.priorityCode());assertEquals(2,db.current.priorityCode());
 }
}
