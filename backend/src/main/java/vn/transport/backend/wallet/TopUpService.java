package vn.transport.backend.wallet;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.issuance.IssuanceFailure;

@Service
public class TopUpService {
 private final JdbcTemplate db;
 @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();

 public TopUpService(JdbcTemplate db) {this.db=db;}
 public record Request(UUID id,String cardHandle,Integer expectedCounter,Long balanceBefore,Long amount) {}
 public record Receipt(UUID id,String cardHandle,Integer counter,Long amount,Long balanceBefore,Long balanceAfter,String result) {}
 public record Intent(UUID id,String cardHandle,int expectedCounter,long amount,long balanceBefore,String status,String digest,String createdBy,String terminalId,Integer counter,Long balanceAfter,Instant createdAt,Instant confirmedAt) {}
 public record Snapshot(int counter,long balance,Instant observedAt) {}
 public record History(Snapshot snapshot,List<Intent> transactions,String evidenceLevel) {}
 private static IssuanceFailure fail(int status,String message) {return new IssuanceFailure(status,"TOP_UP_REJECTED",message);}
 private Intent map(ResultSet r,int row) throws SQLException {
  String id=r.getString("id");var confirmed=r.getTimestamp("confirmed_at");
  return new Intent(UUID.fromString(r.getString("id")),r.getString("card_handle"),r.getInt("expected_counter"),storage.number(r,"top_up_intents",id,"amount"),storage.number(r,"top_up_intents",id,"balance_before"),r.getString("status"),r.getString("digest"),r.getString("created_by"),r.getString("terminal_id"),(Integer)r.getObject("counter"),storage.number(r,"top_up_intents",id,"balance_after"),r.getTimestamp("created_at").toInstant(),confirmed==null?null:confirmed.toInstant());
 }
 public void scope(String handle,String actor,boolean admin) {
  var rows=db.queryForList("SELECT created_by,status FROM card_issuances WHERE card_handle=?",handle);
  if(rows.isEmpty())throw fail(404,"Không tìm thấy thẻ.");
  if(!admin&&!Objects.equals(actor,rows.getFirst().get("created_by")))throw fail(403,"Thẻ không thuộc phạm vi nhân viên này.");
  if(!"CONFIRMED".equals(rows.getFirst().get("status")))throw fail(409,"Thẻ chưa được xác nhận phát hành.");
 }
 public Snapshot snapshot(String handle) {return snapshot(handle,false);}
 // Mutations must read current rows after the card lock, even under MySQL REPEATABLE READ.
 private Snapshot snapshot(String handle,boolean lock) {
  var rows=db.query("SELECT * FROM card_wallets WHERE card_handle=?"+(lock?" FOR UPDATE":""),(r,n)->new Snapshot(r.getInt("counter"),storage.number(r,"card_wallets",handle,"balance"),r.getTimestamp("observed_at").toInstant()),handle);
  return rows.isEmpty()?null:rows.getFirst();
 }
 public List<Intent> list(String handle) {return db.query("SELECT * FROM top_up_intents WHERE card_handle=? ORDER BY created_at DESC,id DESC LIMIT 100",this::map,handle);}
 private Intent byId(UUID id,boolean lock) {
  if(id==null)throw fail(400,"Thiếu mã nạp tiền.");
  var rows=db.query("SELECT * FROM top_up_intents WHERE id=?"+(lock?" FOR UPDATE":""),this::map,id.toString());
  if(rows.isEmpty())throw fail(404,"Không tìm thấy phiếu nạp tiền.");return rows.getFirst();
 }
 private static void terminal(String actor,String terminal) {
  if(actor==null||actor.isBlank()||terminal==null||!terminal.matches("[A-Z0-9_-]{3,64}"))throw fail(403,"Cần nhân viên và thiết bị quầy hợp lệ.");
 }
 public Intent owned(UUID id,String actor,String terminal,boolean admin) {
  terminal(actor,terminal);
  if(storage.enabled()){
   var access=db.queryForList("SELECT created_by,terminal_id FROM top_up_intents WHERE id=?",id.toString());
   if(!access.isEmpty()&&((!admin&&!actor.equals(access.getFirst().get("created_by")))||!terminal.equals(access.getFirst().get("terminal_id"))))throw fail(403,"Phiếu không thuộc nhân viên/thiết bị này.");
  }
  Intent o=byId(id,false);
  if((!admin&&!o.createdBy().equals(actor))||!o.terminalId().equals(terminal))throw fail(403,"Phiếu không thuộc nhân viên/thiết bị này.");return o;
 }
 private void lockCard(String handle) {db.queryForObject("SELECT revision FROM card_profiles WHERE card_handle=? FOR UPDATE",Integer.class,handle);}
 static void validate(Request r) {
  if(r==null||r.id()==null||r.id().equals(new UUID(0,0))||r.cardHandle()==null||!r.cardHandle().matches("[a-f0-9]{32}")||r.expectedCounter()==null||r.expectedCounter()<0||r.expectedCounter()>=32767||r.balanceBefore()==null||r.balanceBefore()<0||r.balanceBefore()>10_000_000||r.amount()==null||r.amount()<1||r.amount()>5_000_000)throw fail(400,"Phiếu nạp tiền không hợp lệ.");
 }
 private static String digest(Request r) {
  String canonical=r.id()+"|"+r.cardHandle()+"|"+r.expectedCounter()+"|"+r.balanceBefore()+"|"+r.amount();
  try {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.US_ASCII)));}
  catch(java.security.NoSuchAlgorithmException ex) {throw new IllegalStateException(ex);}
 }
 @Transactional public Intent reserve(Request r,String actor,String terminal,boolean admin){return reserve(r,actor,terminal,admin,admin);}
 @Transactional public Intent reserve(Request r,String actor,String terminal,boolean admin,boolean allCards) {
  return reserve(r,actor,terminal,admin,allCards,false);
 }
 @Transactional public Intent reserve(Request r,String actor,String terminal,boolean admin,boolean allCards,boolean counterAuthorized) {
  terminal(actor,terminal);validate(r);scope(r.cardHandle(),actor,allCards);lockCard(r.cardHandle());vn.transport.backend.issuance.CardAttempts.requireNew(db,"top-ups",r.id());
  if(!counterAuthorized&&db.queryForObject("SELECT credit_key_version FROM card_issuances WHERE card_handle=?",Integer.class,r.cardHandle())!=0)throw fail(409,"Thẻ yêu cầu nạp bằng quyền của quầy, kèm biên nhận xác thực.");
  if(!counterAuthorized)vn.transport.backend.issuance.CardPinPolicy.requireChanged(db,r.cardHandle());
  if(storage.enabled()){
   var access=db.queryForList("SELECT card_handle,created_by,terminal_id FROM top_up_intents WHERE id=? FOR UPDATE",r.id().toString());
   if(!access.isEmpty()){
    var previous=access.getFirst();
    if((!admin&&!actor.equals(previous.get("created_by")))||!terminal.equals(previous.get("terminal_id")))throw fail(403,"Phiếu không thuộc nhân viên/thiết bị này.");
    if(!r.cardHandle().equals(previous.get("card_handle")))throw fail(409,"Mã nạp tiền đã gắn với nội dung khác.");
   }
  }
  var existing=db.query("SELECT * FROM top_up_intents WHERE id=? FOR UPDATE",this::map,r.id().toString());
  if(!existing.isEmpty()) {
   var old=existing.getFirst();
   if((!admin&&!old.createdBy().equals(actor))||!old.terminalId().equals(terminal))throw fail(403,"Phiếu không thuộc nhân viên/thiết bị này.");
   if(!old.cardHandle().equals(r.cardHandle())||old.expectedCounter()!=r.expectedCounter()||old.balanceBefore()!=r.balanceBefore()||old.amount()!=r.amount())throw fail(409,"Mã nạp tiền đã gắn với nội dung khác.");return old;
  }
  vn.transport.backend.travel.TravelService.activeAndNoTravel(db,r.cardHandle());
  if(!db.queryForList("SELECT id FROM travel_intents WHERE id=? FOR UPDATE",String.class,r.id().toString()).isEmpty())throw fail(409,"UUID thuộc giao dịch vé.");
  Snapshot s=snapshot(r.cardHandle(),true);
  if((s==null&&(r.expectedCounter()!=0||r.balanceBefore()!=0))||(s!=null&&(s.counter()!=r.expectedCounter()||s.balance()!=r.balanceBefore())))throw fail(409,"Ví đã thay đổi; cần đọc lại và đối chiếu.");
  if(!db.queryForList("SELECT id FROM top_up_intents WHERE card_handle=? AND status IN ('PENDING','UNKNOWN') FOR UPDATE",String.class,r.cardHandle()).isEmpty())throw fail(409,"Thẻ đang có giao dịch tiền chưa đối chiếu.");
  if(!db.queryForList("SELECT id FROM card_operations WHERE card_handle=? AND status NOT IN ('CONFIRMED','FAILED') FOR UPDATE",String.class,r.cardHandle()).isEmpty())throw fail(409,"Thẻ đang có phiếu cập nhật chờ.");
  try {
   db.update("INSERT INTO top_up_intents(id,card_handle,expected_counter,amount,balance_before,digest,created_by,terminal_id) VALUES(?,?,?,?,?,?,?,?)",r.id().toString(),r.cardHandle(),r.expectedCounter(),storage.write("top_up_intents",r.id().toString(),"amount",r.amount()),storage.write("top_up_intents",r.id().toString(),"balance_before",r.balanceBefore()),digest(r),actor,terminal);
  } catch(org.springframework.dao.DuplicateKeyException ex) {throw fail(409,"Mã nạp tiền đã được sử dụng.");}
  db.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,'TOP_UP_RESERVED','SUCCESS')",actor);return byId(r.id(),false);
 }
 public static void validateReceipt(Intent o,Receipt r) {
  if(r==null||!o.id().equals(r.id())||!o.cardHandle().equals(r.cardHandle())||r.counter()==null||r.counter()!=o.expectedCounter()+1||r.amount()==null||r.amount()!=o.amount()||r.balanceBefore()==null||r.balanceBefore()!=o.balanceBefore()||r.balanceAfter()==null)throw fail(409,"Receipt không khớp phiếu nạp tiền.");
  long total=o.balanceBefore()+o.amount();
  if(total<=10_000_000) {
   if(!"SUCCESS".equals(r.result())||r.balanceAfter()!=total)throw fail(409,"Kết quả nạp tiền không hợp lệ.");
  } else if(!"REJECTED".equals(r.result())||r.balanceAfter()!=o.balanceBefore())throw fail(409,"Receipt vượt trần ví phải từ chối và giữ nguyên số dư.");
 }
 @Transactional public Intent confirm(UUID id,Receipt r,String actor,String terminal,boolean admin) {
  owned(id,actor,terminal,admin);
  if(!"PIN".equals(db.queryForObject("SELECT authorization_mode FROM top_up_intents WHERE id=?",String.class,id.toString())))throw fail(409,"Giao dịch cần biên nhận xác thực từ thẻ.");
  return confirmVerified(id,r,actor,terminal,admin);
 }
 @Transactional public Intent confirmVerified(UUID id,Receipt r,String actor,String terminal,boolean admin) {
  var first=owned(id,actor,terminal,admin);lockCard(first.cardHandle());var o=byId(id,true);validateReceipt(o,r);
  if(Set.of("SUCCESS","REJECTED").contains(o.status())) {
   if(!o.status().equals(r.result())||!Objects.equals(o.counter(),r.counter())||!Objects.equals(o.balanceAfter(),r.balanceAfter()))throw fail(409,"Receipt đã xác nhận không khớp.");return o;
  }
  Snapshot s=snapshot(o.cardHandle(),true);
  if((s==null&&(o.expectedCounter()!=0||o.balanceBefore()!=0))||(s!=null&&(s.counter()!=o.expectedCounter()||s.balance()!=o.balanceBefore())))throw fail(409,"Snapshot đã thay đổi; cần đối chiếu.");
  if(s==null)db.update("INSERT INTO card_wallets(card_handle,counter,balance) VALUES(?,?,?)",o.cardHandle(),r.counter(),storage.write("card_wallets",o.cardHandle(),"balance",r.balanceAfter()));
  else db.update("UPDATE card_wallets SET counter=?,balance=?,observed_at=CURRENT_TIMESTAMP(6) WHERE card_handle=?",r.counter(),storage.write("card_wallets",o.cardHandle(),"balance",r.balanceAfter()),o.cardHandle());
  db.update("UPDATE top_up_intents SET status=?,counter=?,balance_after=?,confirmed_at=CURRENT_TIMESTAMP(6) WHERE id=?",r.result(),r.counter(),storage.write("top_up_intents",id.toString(),"balance_after",r.balanceAfter()),id.toString());
  vn.transport.backend.notifications.CardUsageEvents.record(db,storage,o.cardHandle(),r.counter(),"TOP_UP",id,r.result(),r.amount(),r.balanceAfter(),null,null,"SIMULATED",r.result().equals("SUCCESS")?"OK":"WALLET_LIMIT");
  db.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,'TOP_UP_CONFIRMED',?)",actor,r.result());return byId(id,false);
 }
 @Transactional public Intent uncertain(UUID id,String actor,String terminal,boolean admin) {
  var first=owned(id,actor,terminal,admin);lockCard(first.cardHandle());var o=byId(id,true);
  if(o.status().equals("PENDING")) {
   db.update("UPDATE top_up_intents SET status='UNKNOWN' WHERE id=?",id.toString());
   db.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,'TOP_UP_UNCERTAIN','UNKNOWN')",actor);
  }return byId(id,false);
 }
}
