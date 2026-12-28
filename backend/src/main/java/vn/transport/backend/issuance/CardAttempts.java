package vn.transport.backend.issuance;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Discards only attempts that have not crossed the durable card-write boundary. */
@Service
public class CardAttempts {
 private final JdbcTemplate db;
 public CardAttempts(JdbcTemplate db){this.db=db;}
 public record Result(UUID id,String status){}
 private static String table(String kind){return switch(kind){case "top-ups"->"top_up_intents";case "travel-intents"->"travel_intents";case "card-operations"->"card_operations";default->throw new IssuanceFailure(400,"INVALID_ATTEMPT","Thao tác không hợp lệ.");};}
 private static IssuanceFailure denied(){return new IssuanceFailure(403,"ATTEMPT_SCOPE_DENIED","Thao tác thuộc tài khoản hoặc thiết bị khác.");}
 public static void requireNew(JdbcTemplate db,String kind,UUID id){if(!db.queryForList("SELECT request_id FROM discarded_card_attempts WHERE kind=? AND request_id=? FOR UPDATE",String.class,kind,id.toString()).isEmpty())throw new IssuanceFailure(409,"ATTEMPT_DISCARDED","Yêu cầu đã kết thúc. Vui lòng thực hiện lại.");}
 private Map<String,Object> owned(String kind,UUID id,String actor,String terminal){
  var rows=db.queryForList("SELECT * FROM "+table(kind)+" WHERE id=?",id.toString());if(rows.isEmpty())return null;var r=rows.getFirst();
  if(!actor.equals(r.get("created_by"))||terminal!=null&&r.get("terminal_id")!=null&&!terminal.equals(r.get("terminal_id")))throw denied();
  db.queryForObject("SELECT revision FROM card_profiles WHERE card_handle=? FOR UPDATE",Integer.class,r.get("card_handle"));
  rows=db.queryForList("SELECT * FROM "+table(kind)+" WHERE id=? FOR UPDATE",id.toString());if(rows.isEmpty())return null;r=rows.getFirst();
  if(!actor.equals(r.get("created_by"))||terminal!=null&&r.get("terminal_id")!=null&&!terminal.equals(r.get("terminal_id")))throw denied();return r;
 }
 @Transactional public Result begin(String kind,UUID id,String actor,String terminal){
  var r=owned(kind,id,actor,terminal);if(r==null)throw new IssuanceFailure(404,"ATTEMPT_NOT_FOUND","Không tìm thấy yêu cầu.");String status=r.get("status").toString();
  if(!Set.of("PENDING","UNKNOWN").contains(status))throw new IssuanceFailure(409,"ATTEMPT_CLOSED","Yêu cầu đã kết thúc.");
  if(!terminal.equals(r.get("terminal_id")))throw denied();db.update("UPDATE "+table(kind)+" SET write_started=TRUE WHERE id=?",id.toString());return new Result(id,"WRITE_STARTED");
 }
 @Transactional public Result discard(String kind,UUID id,String actor,String terminal){
  String table=table(kind);var r=owned(kind,id,actor,terminal);
  if(r==null){var previous=db.queryForList("SELECT created_by,terminal_id FROM discarded_card_attempts WHERE kind=? AND request_id=?",kind,id.toString());if(!previous.isEmpty()&&(!actor.equals(previous.getFirst().get("created_by"))||terminal!=null&&previous.getFirst().get("terminal_id")!=null&&!terminal.equals(previous.getFirst().get("terminal_id"))))throw denied();return new Result(id,"DISCARDED");}
  String status=r.get("status").toString();if(Set.of("SUCCESS","REJECTED","CONFIRMED","FAILED").contains(status))return new Result(id,status.equals("FAILED")?"DISCARDED":status);
  if(Boolean.TRUE.equals(r.get("write_started"))||r.get("write_started") instanceof Number n&&n.intValue()!=0)throw new IssuanceFailure(409,"WRITE_OUTCOME_PENDING","Đang kiểm tra kết quả trên thẻ. Giữ thẻ trên đầu đọc và thử lại.");
  db.update("INSERT IGNORE INTO discarded_card_attempts(kind,request_id,card_handle,created_by,terminal_id) VALUES(?,?,?,?,?)",kind,id.toString(),r.get("card_handle"),actor,r.get("terminal_id"));
  if(kind.equals("card-operations")){db.update("UPDATE card_operations SET status='FAILED' WHERE id=?",id.toString());db.update("DELETE FROM operation_request_photos WHERE operation_id=?",id.toString());db.update("UPDATE account_phone_changes SET status='FAILED' WHERE id=? AND status='PENDING'",id.toString());db.update("UPDATE account_phone_claims SET request_id=NULL WHERE request_id=?",id.toString());}
  else db.update("DELETE FROM "+table+" WHERE id=?",id.toString());
  db.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,'UNWRITTEN_ATTEMPT_DISCARDED','FAILED')",actor);return new Result(id,"DISCARDED");
 }
 public List<Map<String,Object>> pending(String handle,String actor,boolean admin){
  if(handle==null||!handle.matches("[a-f0-9]{32}"))throw new IssuanceFailure(400,"INVALID_CARD","Thẻ không hợp lệ.");
  var scope=db.queryForList("SELECT created_by FROM card_issuances WHERE card_handle=? AND status='CONFIRMED'",String.class,handle);if(scope.isEmpty())throw new IssuanceFailure(404,"CARD_NOT_FOUND","Không tìm thấy thẻ.");if(!admin&&!actor.equals(scope.getFirst()))throw denied();
  var all=new ArrayList<Map<String,Object>>();for(String kind:List.of("top-ups","travel-intents","card-operations"))for(var r:db.queryForList("SELECT * FROM "+table(kind)+" WHERE card_handle=? AND created_by=? AND status IN ('PENDING','UNKNOWN') ORDER BY created_at",handle,actor)){
   var item=new LinkedHashMap<String,Object>();item.put("id",r.get("id"));item.put("type",kind);item.put("terminalId",r.get("terminal_id"));item.put("writeStarted",Boolean.TRUE.equals(r.get("write_started"))||r.get("write_started") instanceof Number n&&n.intValue()!=0);
   if(kind.equals("top-ups"))item.put("amount",r.get("amount"));else{item.put("kind",kind.equals("travel-intents")?"PASS":r.get("kind"));if(kind.equals("travel-intents")){item.put("scope",r.get("route"));item.put("start",Objects.toString(r.get("requested_start"),Objects.toString(r.get("request_date"))));item.put("expectedFee",r.get("fee"));item.put("feeConfirmed",r.get("fee_confirmed"));}}all.add(item);
  }return List.copyOf(all);
 }
}
