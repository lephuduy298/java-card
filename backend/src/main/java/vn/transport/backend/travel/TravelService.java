package vn.transport.backend.travel;
import java.time.*;
import java.util.*;
import java.sql.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.issuance.*;
import vn.transport.backend.wallet.TopUpService;
@Service
public class TravelService {
 private final JdbcTemplate db; private final TopUpService wallets;
 public TravelService(JdbcTemplate db,TopUpService wallets){this.db=db;this.wallets=wallets;}
 public record Request(UUID id,String cardHandle,Integer expectedCounter,Long balanceBefore,String kind,Integer route,Integer station,LocalDate date,Boolean allowWallet,Boolean feeConfirmed) {}
 public record Receipt(UUID id,String cardHandle,Integer counter,String kind,Integer route,Integer station,LocalDate date,Boolean allowWallet,Long charge,Long balanceBefore,Long balanceAfter,String result,String reason,Integer passScope,LocalDate passStart,LocalDate passEnd) {}
 public record Intent(UUID id,String cardHandle,int expectedCounter,long balanceBefore,String kind,int route,int station,LocalDate date,boolean allowWallet,boolean feeConfirmed,long fee,String status,String digest,String createdBy,String terminalId,Integer counter,Long balanceAfter,Long charge,String result,String reason,Integer passScope,LocalDate passStart,LocalDate passEnd,Instant createdAt,Instant confirmedAt) {}
 public record PassSnapshot(int passScope,LocalDate passStart,LocalDate passEnd,Instant observedAt) {}
 private static IssuanceFailure fail(int status,String m){return new IssuanceFailure(status,"TRAVEL_REJECTED",m);}
 private static LocalDate date(ResultSet r,String key)throws SQLException{var d=r.getDate(key);return d==null?null:d.toLocalDate();}
 private Intent map(ResultSet r,int n)throws SQLException {
  var confirmed=r.getTimestamp("confirmed_at");
  return new Intent(UUID.fromString(r.getString("id")),r.getString("card_handle"),r.getInt("expected_counter"),r.getLong("balance_before"),r.getString("kind"),r.getInt("route"),r.getInt("station"),date(r,"request_date"),r.getBoolean("allow_wallet"),r.getBoolean("fee_confirmed"),r.getLong("fee"),r.getString("status"),r.getString("digest"),r.getString("created_by"),r.getString("terminal_id"),(Integer)r.getObject("counter"),(Long)r.getObject("balance_after"),(Long)r.getObject("charge"),r.getString("result"),r.getString("reason"),(Integer)r.getObject("pass_scope"),date(r,"pass_start"),date(r,"pass_end"),r.getTimestamp("created_at").toInstant(),confirmed==null?null:confirmed.toInstant());
 }
 private Intent byId(UUID id,boolean lock){var rows=db.query("SELECT * FROM travel_intents WHERE id=?"+(lock?" FOR UPDATE":""),this::map,id.toString());if(rows.isEmpty())throw fail(404,"Không tìm thấy phiếu vé.");return rows.getFirst();}
 private void role(String terminal,String kind,int route){var roles=db.queryForList("SELECT role FROM terminals WHERE terminal_id=? AND enabled=1",String.class,terminal);String expected="RENEW".equals(kind)?"QUAY_DICH_VU":route==1?"TRAM_XE_BUYT":"TRAM_TAU_DIEN";if(roles.isEmpty()||!expected.equals(roles.getFirst()))throw fail(403,"Thiết bị không có quyền cho nghiệp vụ/tuyến này.");}
 public Intent owned(UUID id,String actor,String terminal,boolean admin){var o=byId(id,false);if(!o.createdBy().equals(actor)||!o.terminalId().equals(terminal))throw fail(403,"Phiếu thuộc nhân viên/thiết bị khác.");role(terminal,o.kind(),o.route());return o;}
 public List<Intent> list(String handle){return db.query("SELECT * FROM travel_intents WHERE card_handle=? ORDER BY created_at DESC,id DESC LIMIT 100",this::map,handle);}
 public PassSnapshot snapshot(String handle){var rows=db.query("SELECT * FROM card_wallets WHERE card_handle=?",(r,n)->new PassSnapshot(r.getInt("pass_scope"),date(r,"pass_start"),date(r,"pass_end"),r.getTimestamp("observed_at").toInstant()),handle);return rows.isEmpty()?null:rows.getFirst();}
 private void lock(String handle){db.queryForObject("SELECT revision FROM card_profiles WHERE card_handle=? FOR UPDATE",Integer.class,handle);}
 public static void activeAndNoTravel(JdbcTemplate db,String handle){
  var status=db.queryForList("SELECT status FROM card_management WHERE card_handle=? FOR UPDATE",String.class,handle);
  if(!status.isEmpty()&&!"ACTIVE".equals(status.getFirst()))throw fail(409,"Trạng thái quản lý thẻ không cho phép tạo phiếu mới.");
  if(!db.queryForList("SELECT id FROM travel_intents WHERE card_handle=? AND status IN ('PENDING','UNKNOWN') FOR UPDATE",String.class,handle).isEmpty())throw fail(409,"Thẻ có phiếu vé chưa đối chiếu.");
 }
 private String digest(Request r){return TerminalBootstrap.hash(r.id()+"|"+r.cardHandle()+"|"+r.expectedCounter()+"|"+r.balanceBefore()+"|"+r.kind()+"|"+r.route()+"|"+r.station()+"|"+r.date()+"|"+r.allowWallet()+"|"+r.feeConfirmed());}
 @Transactional public Intent reserve(Request r,String actor,String terminal,boolean admin){
  if(r==null||r.id()==null||r.id().equals(new UUID(0,0))||r.cardHandle()==null||!r.cardHandle().matches("[a-f0-9]{32}")||r.expectedCounter()==null||r.expectedCounter()<0||r.expectedCounter()>=32767||r.balanceBefore()==null||r.balanceBefore()<0||r.balanceBefore()>10000000||r.route()==null||r.station()==null||r.allowWallet()==null||r.feeConfirmed()==null||!Set.of("TRIP","RENEW").contains(Objects.toString(r.kind(),"")))throw fail(400,"Phiếu vé không hợp lệ.");
  if(r.kind().equals("RENEW")?(r.station()!=0||r.allowWallet()||!r.feeConfirmed()):(r.station()<1||r.station()>3||r.feeConfirmed()))throw fail(400,"Trạm hoặc xác nhận thu phí không hợp lệ.");
  role(terminal,r.kind(),r.route());wallets.scope(r.cardHandle(),actor,admin);lock(r.cardHandle());
  var old=db.query("SELECT * FROM travel_intents WHERE id=? FOR UPDATE",this::map,r.id().toString());
  if(!old.isEmpty()){var o=old.getFirst();if(!o.createdBy().equals(actor)||!o.terminalId().equals(terminal))throw fail(403,"Phiếu thuộc nhân viên/thiết bị khác.");if(!o.digest().equals(digest(r)))throw fail(409,"UUID đã gắn nội dung khác.");return o;}
  activeAndNoTravel(db,r.cardHandle());
  for(String table:List.of("top_up_intents","card_operations"))if(!db.queryForList("SELECT id FROM "+table+" WHERE card_handle=? AND status IN ('PENDING','UNKNOWN') FOR UPDATE",String.class,r.cardHandle()).isEmpty())throw fail(409,"Thẻ có phiếu chưa đối chiếu.");
  var wallet=db.queryForList("SELECT * FROM card_wallets WHERE card_handle=? FOR UPDATE",r.cardHandle());
  int counter=wallet.isEmpty()?0:((Number)wallet.getFirst().get("counter")).intValue();long balance=wallet.isEmpty()?0:((Number)wallet.getFirst().get("balance")).longValue();
  if(counter!=r.expectedCounter()||balance!=r.balanceBefore())throw fail(409,"Snapshot ví đã thay đổi.");
  TravelPolicy.Pass pass=wallet.isEmpty()?TravelPolicy.Pass.empty():db.queryForObject("SELECT * FROM card_wallets WHERE card_handle=? FOR UPDATE",(rs,n)->new TravelPolicy.Pass(rs.getInt("pass_scope"),date(rs,"pass_start"),date(rs,"pass_end")),r.cardHandle());
  int priority=db.queryForObject("SELECT priority_code FROM card_profiles WHERE card_handle=? FOR UPDATE",Integer.class,r.cardHandle());
  var p=TravelPolicy.evaluate(r.kind(),r.route(),r.date(),r.allowWallet(),priority,balance,pass);
  if(!db.queryForList("SELECT id FROM top_up_intents WHERE id=? FOR UPDATE",String.class,r.id().toString()).isEmpty())throw fail(409,"UUID thuộc giao dịch tiền.");
  try{db.update("INSERT INTO travel_intents(id,card_handle,expected_counter,balance_before,kind,route,station,request_date,allow_wallet,fee_confirmed,fee,digest,created_by,terminal_id,predicted_charge,predicted_balance,predicted_result,predicted_reason,predicted_pass_scope,predicted_pass_start,predicted_pass_end) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",r.id().toString(),r.cardHandle(),counter,balance,r.kind(),r.route(),r.station(),r.date(),r.allowWallet(),r.feeConfirmed(),r.kind().equals("RENEW")?TravelPolicy.fee(r.route()):0,digest(r),actor,terminal,p.charge(),p.balanceAfter(),p.result(),p.reason(),p.pass().scope(),p.pass().start(),p.pass().end());}catch(org.springframework.dao.DuplicateKeyException ex){throw fail(409,"UUID đã được sử dụng.");}
  audit(actor,"TRAVEL_RESERVED","SUCCESS");return byId(r.id(),false);
 }
 private void audit(String actor,String action,String result){db.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,?,?)",actor,action,result);}
 @Transactional public Intent confirm(UUID id,Receipt r,String actor,String terminal,boolean admin){
  var first=owned(id,actor,terminal,admin);lock(first.cardHandle());var o=byId(id,true);
  var p=db.queryForMap("SELECT * FROM travel_intents WHERE id=? FOR UPDATE",id.toString());
  if(r==null||!Objects.equals(r.id(),id)||!Objects.equals(r.cardHandle(),o.cardHandle())||!Objects.equals(r.counter(),o.expectedCounter()+1)||!Objects.equals(r.kind(),o.kind())||!Objects.equals(r.route(),o.route())||!Objects.equals(r.station(),o.station())||!Objects.equals(r.date(),o.date())||!Objects.equals(r.allowWallet(),o.allowWallet())||!Objects.equals(r.balanceBefore(),o.balanceBefore())||!Objects.equals(r.charge(),((Number)p.get("predicted_charge")).longValue())||!Objects.equals(r.balanceAfter(),((Number)p.get("predicted_balance")).longValue())||!Objects.equals(r.result(),p.get("predicted_result"))||!Objects.equals(r.reason(),p.get("predicted_reason"))||!Objects.equals(r.passScope(),p.get("predicted_pass_scope"))||!Objects.equals(r.passStart(),toDate(p.get("predicted_pass_start")))||!Objects.equals(r.passEnd(),toDate(p.get("predicted_pass_end"))))throw fail(409,"Receipt không khớp quyết định nghiệp vụ đã reserve.");
  if(Set.of("SUCCESS","REJECTED").contains(o.status()))return o;
  var s=db.queryForList("SELECT counter,balance FROM card_wallets WHERE card_handle=? FOR UPDATE",o.cardHandle());
  if(s.isEmpty()?(o.expectedCounter()!=0||o.balanceBefore()!=0):(((Number)s.getFirst().get("counter")).intValue()!=o.expectedCounter()||((Number)s.getFirst().get("balance")).longValue()!=o.balanceBefore()))throw fail(409,"Snapshot ví đã thay đổi.");
  if(s.isEmpty())db.update("INSERT INTO card_wallets(card_handle,counter,balance,pass_scope,pass_start,pass_end) VALUES(?,?,?,?,?,?)",o.cardHandle(),r.counter(),r.balanceAfter(),r.passScope(),r.passStart(),r.passEnd());
  else db.update("UPDATE card_wallets SET counter=?,balance=?,pass_scope=?,pass_start=?,pass_end=?,observed_at=CURRENT_TIMESTAMP(6) WHERE card_handle=?",r.counter(),r.balanceAfter(),r.passScope(),r.passStart(),r.passEnd(),o.cardHandle());
  db.update("UPDATE travel_intents SET status=?,counter=?,balance_after=?,charge=?,result=?,reason=?,pass_scope=?,pass_start=?,pass_end=?,confirmed_at=CURRENT_TIMESTAMP(6) WHERE id=?",r.result(),r.counter(),r.balanceAfter(),r.charge(),r.result(),r.reason(),r.passScope(),r.passStart(),r.passEnd(),id.toString());audit(actor,"TRAVEL_CONFIRMED",r.result());return byId(id,false);
 }
 private LocalDate toDate(Object d){return d==null?null:d instanceof java.sql.Date dt?dt.toLocalDate():(LocalDate)d;}
 @Transactional public Intent uncertain(UUID id,String actor,String terminal,boolean admin){var first=owned(id,actor,terminal,admin);lock(first.cardHandle());var o=byId(id,true);if(o.status().equals("PENDING")){db.update("UPDATE travel_intents SET status='UNKNOWN' WHERE id=?",id.toString());audit(actor,"TRAVEL_UNCERTAIN","UNKNOWN");}return byId(id,false);}
}
