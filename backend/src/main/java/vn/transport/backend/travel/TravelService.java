package vn.transport.backend.travel;
import java.time.*;
import java.util.*;
import java.sql.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.issuance.*;
import vn.transport.backend.wallet.TopUpService;
import vn.transport.backend.pricing.PricingService;
@Service
public class TravelService {
 @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();
 private final JdbcTemplate db; private final TopUpService wallets;private final PricingService pricing;
 private final com.fasterxml.jackson.databind.ObjectMapper json=new com.fasterxml.jackson.databind.ObjectMapper().registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule()).disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
 public TravelService(JdbcTemplate db,TopUpService wallets,PricingService pricing){this.db=db;this.wallets=wallets;this.pricing=pricing;}
 public record Request(UUID id,String cardHandle,Integer expectedCounter,Long balanceBefore,String kind,Integer route,Integer station,LocalDate date,Boolean allowWallet,Boolean feeConfirmed,boolean scheduled,LocalDate requestedStart,PricingService.Quote pricing) {
  public Request(UUID id,String h,Integer c,Long b,String k,Integer r,Integer s,LocalDate d,Boolean w,Boolean f,boolean scheduled,LocalDate start){this(id,h,c,b,k,r,s,d,w,f,scheduled,start,null);}
  public Request(UUID id,String h,Integer c,Long b,String k,Integer r,Integer s,LocalDate d,Boolean w,Boolean f,boolean scheduled){this(id,h,c,b,k,r,s,d,w,f,scheduled,null);}
  public Request(UUID id,String h,Integer c,Long b,String k,Integer r,Integer s,LocalDate d,Boolean w,Boolean f){this(id,h,c,b,k,r,s,d,w,f,false);}
 }
 public record Receipt(UUID id,String cardHandle,Integer counter,String kind,Integer route,Integer station,LocalDate date,Boolean allowWallet,Long charge,Long balanceBefore,Long balanceAfter,String result,String reason,Integer passScope,LocalDate passStart,LocalDate passEnd,List<TravelPolicy.Pass> passes,LocalDate requestedStart,PricingService.Quote pricing) {
  public Receipt(UUID id,String h,Integer c,String k,Integer r,Integer s,LocalDate d,Boolean w,Long charge,Long before,Long after,String result,String reason,Integer scope,LocalDate start,LocalDate end,List<TravelPolicy.Pass> passes,LocalDate requested){this(id,h,c,k,r,s,d,w,charge,before,after,result,reason,scope,start,end,passes,requested,null);}
  public Receipt(UUID id,String h,Integer c,String k,Integer r,Integer s,LocalDate d,Boolean w,Long charge,Long before,Long after,String result,String reason,Integer scope,LocalDate start,LocalDate end,List<TravelPolicy.Pass> passes){this(id,h,c,k,r,s,d,w,charge,before,after,result,reason,scope,start,end,passes,null);}
  public Receipt(UUID id,String h,Integer c,String k,Integer r,Integer s,LocalDate d,Boolean w,Long charge,Long before,Long after,String result,String reason,Integer scope,LocalDate start,LocalDate end){this(id,h,c,k,r,s,d,w,charge,before,after,result,reason,scope,start,end,null);}
 }
 public record Intent(UUID id,String cardHandle,int expectedCounter,long balanceBefore,String kind,int route,int station,LocalDate date,boolean allowWallet,boolean feeConfirmed,long fee,String status,String digest,String createdBy,String terminalId,Integer counter,Long balanceAfter,Long charge,String result,String reason,Integer passScope,LocalDate passStart,LocalDate passEnd,Instant createdAt,Instant confirmedAt,boolean scheduled,List<TravelPolicy.Pass> passes,LocalDate requestedStart,PricingService.Quote pricing) {}
 public record PassSnapshot(int passScope,LocalDate passStart,LocalDate passEnd,Instant observedAt,List<TravelPolicy.Pass> passes) {}
 private List<TravelPolicy.Pass> bookings(String raw){try{return raw==null?null:PassCalendar.checked(json.readValue(raw,new com.fasterxml.jackson.core.type.TypeReference<List<TravelPolicy.Pass>>(){}));}catch(Exception e){throw fail(409,"Snapshot lịch vé sai định dạng.");}}
 private String bookingsJson(List<TravelPolicy.Pass> passes){try{return passes==null?null:json.writeValueAsString(PassCalendar.checked(passes));}catch(Exception e){throw fail(409,"Lịch vé không hợp lệ.");}}
 private PricingService.Quote quote(String raw){try{return raw==null?null:json.readValue(raw,PricingService.Quote.class);}catch(Exception e){throw fail(409,"Báo giá đã lưu sai định dạng.");}}
 private String quoteJson(PricingService.Quote quote){try{return quote==null?null:json.writeValueAsString(quote);}catch(Exception e){throw fail(400,"Báo giá không hợp lệ.");}}
 private static IssuanceFailure fail(int status,String m){return new IssuanceFailure(status,"TRAVEL_REJECTED",m);}
 private static LocalDate date(ResultSet r,String key)throws SQLException{var d=r.getDate(key);return d==null?null:d.toLocalDate();}
 private Intent map(ResultSet r,int n)throws SQLException {
  String id=r.getString("id");var confirmed=r.getTimestamp("confirmed_at");
  return new Intent(UUID.fromString(r.getString("id")),r.getString("card_handle"),r.getInt("expected_counter"),storage.number(r,"travel_intents",id,"balance_before"),r.getString("kind"),r.getInt("route"),r.getInt("station"),date(r,"request_date"),r.getBoolean("allow_wallet"),r.getBoolean("fee_confirmed"),storage.number(r,"travel_intents",id,"fee"),r.getString("status"),r.getString("digest"),r.getString("created_by"),r.getString("terminal_id"),(Integer)r.getObject("counter"),storage.number(r,"travel_intents",id,"balance_after"),storage.number(r,"travel_intents",id,"charge"),r.getString("result"),storage.text(r,"travel_intents",id,"reason"),storage.integer(r,"travel_intents",id,"pass_scope"),storage.date(r,"travel_intents",id,"pass_start"),storage.date(r,"travel_intents",id,"pass_end"),r.getTimestamp("created_at").toInstant(),confirmed==null?null:confirmed.toInstant(),r.getBoolean("scheduled"),bookings(storage.text(r,"travel_intents",id,"pass_bookings")),storage.date(r,"travel_intents",id,"requested_start"),quote(storage.text(r,"travel_intents",id,"pricing_quote")));
 }
 private Intent byId(UUID id,boolean lock){var rows=db.query("SELECT * FROM travel_intents WHERE id=?"+(lock?" FOR UPDATE":""),this::map,id.toString());if(rows.isEmpty())throw fail(404,"Không tìm thấy phiếu vé.");return rows.getFirst();}
 private void role(String terminal,String kind,int route){var roles=db.queryForList("SELECT role FROM terminals WHERE terminal_id=? AND enabled=1",String.class,terminal);String expected="RENEW".equals(kind)?"QUAY_DICH_VU":route==1?"TRAM_XE_BUYT":"TRAM_TAU_DIEN";if(roles.isEmpty()||!expected.equals(roles.getFirst()))throw fail(403,"Thiết bị không có quyền cho nghiệp vụ/tuyến này.");}
 public Intent owned(UUID id,String actor,String terminal,boolean admin){
  if(storage.enabled()){
   var access=db.queryForList("SELECT created_by,terminal_id,kind,route FROM travel_intents WHERE id=?",id.toString());
   if(!access.isEmpty()){
    var a=access.getFirst();if(!actor.equals(a.get("created_by"))||!terminal.equals(a.get("terminal_id")))throw fail(403,"Phiếu thuộc nhân viên/thiết bị khác.");
    role(terminal,(String)a.get("kind"),((Number)a.get("route")).intValue());
   }
  }
  var o=byId(id,false);if(!o.createdBy().equals(actor)||!o.terminalId().equals(terminal))throw fail(403,"Phiếu thuộc nhân viên/thiết bị khác.");role(terminal,o.kind(),o.route());return o;
 }
 public List<Intent> list(String handle){return db.query("SELECT * FROM travel_intents WHERE card_handle=? ORDER BY created_at DESC,id DESC LIMIT 100",this::map,handle);}
 public PassSnapshot snapshot(String handle){var rows=db.query("SELECT * FROM card_wallets WHERE card_handle=?",(r,n)->{
  var passes=bookings(storage.text(r,"card_wallets",handle,"pass_bookings"));Integer scope=storage.integer(r,"card_wallets",handle,"pass_scope");if(scope==null)scope=0;
  var start=storage.date(r,"card_wallets",handle,"pass_start");var finish=storage.date(r,"card_wallets",handle,"pass_end");
  if(passes==null)passes=scope==0?List.of():List.of(new TravelPolicy.Pass(scope,start,finish));
  return new PassSnapshot(scope,start,finish,r.getTimestamp("observed_at").toInstant(),passes);},handle);return rows.isEmpty()?null:rows.getFirst();}
 private void lock(String handle){db.queryForObject("SELECT revision FROM card_profiles WHERE card_handle=? FOR UPDATE",Integer.class,handle);}
 public static void activeAndNoTravel(JdbcTemplate db,String handle){
  activeAndNoTravel(db,handle,false);
 }
 public static void activeAndNoTravel(JdbcTemplate db,String handle,boolean adminUnlock){
  var status=db.queryForList("SELECT status FROM card_management WHERE card_handle=? FOR UPDATE",String.class,handle);
  if(!status.isEmpty()&&!"ACTIVE".equals(status.getFirst())&&!(adminUnlock&&"SUSPENDED".equals(status.getFirst())))throw fail(409,"Trạng thái quản lý thẻ không cho phép tạo phiếu mới.");
  if(!adminUnlock&&vn.transport.backend.issuance.CardPinStatusService.locked(db,handle))throw new IssuanceFailure(409,"CARD_LOCKED","Thẻ đã bị khóa do nhập sai PIN. Cần ADMIN mở khóa thẻ.");
  if(!db.queryForList("SELECT id FROM travel_intents WHERE card_handle=? AND status IN ('PENDING','UNKNOWN') FOR UPDATE",String.class,handle).isEmpty())throw fail(409,"Thẻ có phiếu vé chưa đối chiếu.");
 }
 private String digest(Request r){return TerminalBootstrap.hash(r.id()+"|"+r.cardHandle()+"|"+r.expectedCounter()+"|"+r.balanceBefore()+"|"+r.kind()+"|"+r.route()+"|"+r.station()+"|"+r.date()+"|"+r.allowWallet()+"|"+r.feeConfirmed()+(r.scheduled()?"|SCHEDULED":"")+(r.requestedStart()==null?"":"|START:"+r.requestedStart())+(r.pricing()==null?"":"|PRICE:"+quoteJson(r.pricing())));}
 /** Entry point for new self-service requests. Existing immutable intents remain reconcilable. */
 @Transactional public Intent reserveSelfService(Request r,String actor,String terminal,boolean admin){
  validateRequest(r);
  if(r.kind().equals("RENEW")&&(!r.allowWallet()||r.feeConfirmed())){
   try{owned(r.id(),actor,terminal,admin);}catch(IssuanceFailure e){if(e.status==404)throw fail(400,"Vé tháng chỉ thanh toán bằng số dư ví.");throw e;}
  }
  return reserve(r,actor,terminal,admin,true,false);
 }
 @Transactional public Intent reserveCounter(Request r,String actor,String terminal,boolean admin){
  validateRequest(r);if(!r.kind().equals("RENEW")||r.pricing()==null||!r.scheduled())throw fail(400,"Đăng ký vé tháng cần bảng giá và phương thức thanh toán đã xác nhận.");
  return reserve(r,actor,terminal,admin,true,true);
 }
 private void validateRequest(Request r){
  if(r==null||r.id()==null||r.id().equals(new UUID(0,0))||r.cardHandle()==null||!r.cardHandle().matches("[a-f0-9]{32}")||r.expectedCounter()==null||r.expectedCounter()<0||r.expectedCounter()>=32767||r.balanceBefore()==null||r.balanceBefore()<0||r.balanceBefore()>10000000||r.route()==null||r.station()==null||r.allowWallet()==null||r.feeConfirmed()==null||!Set.of("TRIP","RENEW").contains(Objects.toString(r.kind(),"")))throw fail(400,"Phiếu vé không hợp lệ.");
  if(r.kind().equals("RENEW")?(r.station()!=0||r.allowWallet().booleanValue()==r.feeConfirmed().booleanValue()):(r.station()<1||r.station()>3||r.feeConfirmed()))throw fail(400,"Thông tin thanh toán vé không hợp lệ.");
  if(r.requestedStart()!=null&&(!r.scheduled()||!r.kind().equals("RENEW")))throw fail(400,"Ngày bắt đầu chỉ dùng khi đăng ký gói vé theo lịch.");
  if(r.pricing()!=null&&!r.scheduled())throw fail(400,"Bảng giá mới cần giao thức lịch vé.");
 }
 @Transactional public Intent reserve(Request r,String actor,String terminal,boolean admin){
  return reserve(r,actor,terminal,admin,false,false);
 }
 private Intent reserve(Request r,String actor,String terminal,boolean admin,boolean automaticStart,boolean counterAuthorized){
  validateRequest(r);
  role(terminal,r.kind(),r.route());wallets.scope(r.cardHandle(),actor,admin);lock(r.cardHandle());
  vn.transport.backend.issuance.CardAttempts.requireNew(db,"travel-intents",r.id());
  vn.transport.backend.issuance.CardPinPolicy.requireChanged(db,r.cardHandle());
  if(counterAuthorized&&db.queryForObject("SELECT credit_key_version FROM card_issuances WHERE card_handle=?",Integer.class,r.cardHandle())!=1)throw fail(409,"Thẻ chưa được cấp quyền giao dịch của quầy.");
  if(storage.enabled()){
   var access=db.queryForList("SELECT card_handle,created_by,terminal_id FROM travel_intents WHERE id=? FOR UPDATE",r.id().toString());
   if(!access.isEmpty()){
    var previous=access.getFirst();
    if(!actor.equals(previous.get("created_by"))||!terminal.equals(previous.get("terminal_id")))throw fail(403,"Phiếu thuộc nhân viên/thiết bị khác.");
    if(!r.cardHandle().equals(previous.get("card_handle")))throw fail(409,"UUID đã gắn nội dung khác.");
   }
  }
  var old=db.query("SELECT * FROM travel_intents WHERE id=? FOR UPDATE",this::map,r.id().toString());
  if(!old.isEmpty()){var o=old.getFirst();if(!o.createdBy().equals(actor)||!o.terminalId().equals(terminal))throw fail(403,"Phiếu thuộc nhân viên/thiết bị khác.");if(!o.digest().equals(digest(r)))throw fail(409,"UUID đã gắn nội dung khác.");if(!Objects.equals(db.queryForObject("SELECT authorization_mode FROM travel_intents WHERE id=?",String.class,r.id().toString()),counterAuthorized?"COUNTER":"PIN"))throw fail(409,"Không được đổi phương thức xác thực giao dịch.");return o;}
  activeAndNoTravel(db,r.cardHandle());
  for(String table:List.of("top_up_intents","card_operations"))if(!db.queryForList("SELECT id FROM "+table+" WHERE card_handle=? AND status IN ('PENDING','UNKNOWN') FOR UPDATE",String.class,r.cardHandle()).isEmpty())throw fail(409,"Thẻ có phiếu chưa đối chiếu.");
  var wallet=db.queryForList("SELECT * FROM card_wallets WHERE card_handle=? FOR UPDATE",r.cardHandle());
  int counter=wallet.isEmpty()?0:((Number)wallet.getFirst().get("counter")).intValue();long balance=wallet.isEmpty()?0:storage.readLong("card_wallets",r.cardHandle(),"balance",wallet.getFirst().get("balance"));
  if(counter!=r.expectedCounter()||balance!=r.balanceBefore())throw fail(409,"Snapshot ví đã thay đổi.");
  TravelPolicy.Pass pass=wallet.isEmpty()?TravelPolicy.Pass.empty():db.queryForObject("SELECT * FROM card_wallets WHERE card_handle=? FOR UPDATE",(rs,n)->new TravelPolicy.Pass(Optional.ofNullable(storage.integer(rs,"card_wallets",r.cardHandle(),"pass_scope")).orElse(0),storage.date(rs,"card_wallets",r.cardHandle(),"pass_start"),storage.date(rs,"card_wallets",r.cardHandle(),"pass_end")),r.cardHandle());
  int priority=db.queryForObject("SELECT priority_code FROM card_profiles WHERE card_handle=? FOR UPDATE",(rs,n)->storage.readInt("card_profiles",r.cardHandle(),"priority_code",rs.getObject(1)),r.cardHandle());
  var expectedQuote=PricingService.quote(pricing.locked(),r.kind(),r.route(),priority);
  if(r.pricing()!=null&&!expectedQuote.equals(r.pricing()))throw fail(409,"Bảng giá hoặc đối tượng đã thay đổi. Làm mới và kiểm tra số tiền trước khi thanh toán.");
  long legacy=r.kind().equals("RENEW")?TravelPolicy.fee(r.route()):priority==3?0:(r.route()==1?8000:15000)/(priority==0?1:2);
  if(r.pricing()==null&&r.kind().equals("RENEW")&&expectedQuote.payable()!=legacy)throw fail(409,"Cần cập nhật JavaFX và CAP để áp dụng bảng giá, ưu đãi mới.");
  var calendar=wallet.isEmpty()?null:bookings(storage.readText("card_wallets",r.cardHandle(),"pass_bookings",wallet.getFirst().get("pass_bookings")));
  if(!r.scheduled()&&calendar!=null)throw fail(409,"Cần ứng dụng hỗ trợ lịch vé để giữ nguyên các gói đã đăng ký.");
  if(calendar==null)calendar=pass.scope()==0?List.of():List.of(pass);
  if(automaticStart&&r.kind().equals("RENEW")&&r.requestedStart()!=null&&!r.requestedStart().equals(PassCalendar.next(calendar,r.route(),r.date()).start()))throw fail(400,"Ngày bắt đầu được tính tự động theo kỳ vé.");
  var p=r.scheduled()?PassCalendar.evaluate(r.kind(),r.route(),r.date(),r.allowWallet(),priority,balance,calendar,r.requestedStart(),r.pricing()==null?null:expectedQuote.payable()):TravelPolicy.evaluate(r.kind(),r.route(),r.date(),r.allowWallet(),priority,balance,pass);
  if(r.pricing()==null&&r.kind().equals("TRIP")){var actual=PassCalendar.evaluate(r.kind(),r.route(),r.date(),r.allowWallet(),priority,balance,calendar,null,expectedQuote.payable());if(p.charge()!=actual.charge()||p.balanceAfter()!=actual.balanceAfter()||!p.result().equals(actual.result())||!p.reason().equals(actual.reason()))throw fail(409,"Cần cập nhật JavaFX và CAP để áp dụng giá vé lượt mới.");}
  if(!db.queryForList("SELECT id FROM top_up_intents WHERE id=? FOR UPDATE",String.class,r.id().toString()).isEmpty())throw fail(409,"UUID thuộc giao dịch tiền.");
  try{db.update("INSERT INTO travel_intents(id,card_handle,expected_counter,balance_before,kind,route,station,request_date,allow_wallet,fee_confirmed,fee,digest,created_by,terminal_id,predicted_charge,predicted_balance,predicted_result,predicted_reason,predicted_pass_scope,predicted_pass_start,predicted_pass_end) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",r.id().toString(),r.cardHandle(),counter,storage.write("travel_intents",r.id().toString(),"balance_before",balance),r.kind(),r.route(),r.station(),r.date(),r.allowWallet(),r.feeConfirmed(),storage.write("travel_intents",r.id().toString(),"fee",r.kind().equals("RENEW")?TravelPolicy.fee(r.route()):0),digest(r),actor,terminal,storage.write("travel_intents",r.id().toString(),"predicted_charge",p.charge()),storage.write("travel_intents",r.id().toString(),"predicted_balance",p.balanceAfter()),p.result(),storage.write("travel_intents",r.id().toString(),"predicted_reason",p.reason()),storage.write("travel_intents",r.id().toString(),"predicted_pass_scope",p.pass().scope()),storage.write("travel_intents",r.id().toString(),"predicted_pass_start",p.pass().start()),storage.write("travel_intents",r.id().toString(),"predicted_pass_end",p.pass().end()));}catch(org.springframework.dao.DuplicateKeyException ex){throw fail(409,"UUID đã được sử dụng.");}
  if(r.scheduled())db.update("UPDATE travel_intents SET scheduled=TRUE,predicted_pass_bookings=?,requested_start=? WHERE id=?",storage.write("travel_intents",r.id().toString(),"predicted_pass_bookings",bookingsJson(p.passes())),storage.write("travel_intents",r.id().toString(),"requested_start",r.requestedStart()),r.id().toString());
  if(r.pricing()!=null)db.update("UPDATE travel_intents SET pricing_quote=?,fee=? WHERE id=?",storage.write("travel_intents",r.id().toString(),"pricing_quote",quoteJson(r.pricing())),storage.write("travel_intents",r.id().toString(),"fee",r.kind().equals("RENEW")?expectedQuote.payable():0),r.id().toString());
  if(counterAuthorized)db.update("UPDATE travel_intents SET authorization_mode='COUNTER' WHERE id=?",r.id().toString());
  audit(actor,"TRAVEL_RESERVED","SUCCESS");return byId(r.id(),false);
 }
 private void audit(String actor,String action,String result){db.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,?,?)",actor,action,result);}
 @Transactional public Intent confirm(UUID id,Receipt r,String actor,String terminal,boolean admin){
  return confirm(id,r,actor,terminal,admin,false);
 }
 @Transactional public Intent confirmCounter(UUID id,Receipt r,String actor,String terminal,boolean admin){return confirm(id,r,actor,terminal,admin,true);}
 private Intent confirm(UUID id,Receipt r,String actor,String terminal,boolean admin,boolean counter){
  var first=owned(id,actor,terminal,admin);lock(first.cardHandle());var o=byId(id,true);
  if(!Objects.equals(db.queryForObject("SELECT authorization_mode FROM travel_intents WHERE id=?",String.class,id.toString()),counter?"COUNTER":"PIN"))throw fail(409,"Giao dịch cần biên nhận được thẻ xác thực đúng phương thức.");
  var p=db.queryForMap("SELECT * FROM travel_intents WHERE id=? FOR UPDATE",id.toString());
  if(r!=null&&!Objects.equals(o.pricing(),r.pricing()))throw fail(409,"Receipt không khớp báo giá đã chốt.");
  if(storage.enabled())decodePrediction(id.toString(),p);
  var expectedPasses=bookings(Objects.toString(p.get("predicted_pass_bookings"),null));
  if(r!=null&&(!Objects.equals(expectedPasses,r.passes())||o.scheduled()!=(r.passes()!=null)||!Objects.equals(o.requestedStart(),r.requestedStart())))throw fail(409,"Lịch vé hoặc ngày bắt đầu trong receipt không khớp giao dịch đã đặt.");
  if(r==null||!Objects.equals(r.id(),id)||!Objects.equals(r.cardHandle(),o.cardHandle())||!Objects.equals(r.counter(),o.expectedCounter()+1)||!Objects.equals(r.kind(),o.kind())||!Objects.equals(r.route(),o.route())||!Objects.equals(r.station(),o.station())||!Objects.equals(r.date(),o.date())||!Objects.equals(r.allowWallet(),o.allowWallet())||!Objects.equals(r.balanceBefore(),o.balanceBefore())||!Objects.equals(r.charge(),((Number)p.get("predicted_charge")).longValue())||!Objects.equals(r.balanceAfter(),((Number)p.get("predicted_balance")).longValue())||!Objects.equals(r.result(),p.get("predicted_result"))||!Objects.equals(r.reason(),p.get("predicted_reason"))||!Objects.equals(r.passScope(),p.get("predicted_pass_scope"))||!Objects.equals(r.passStart(),toDate(p.get("predicted_pass_start")))||!Objects.equals(r.passEnd(),toDate(p.get("predicted_pass_end"))))throw fail(409,"Receipt không khớp quyết định nghiệp vụ đã reserve.");
  if(Set.of("SUCCESS","REJECTED").contains(o.status()))return o;
  var s=db.queryForList("SELECT counter,balance FROM card_wallets WHERE card_handle=? FOR UPDATE",o.cardHandle());
  if(s.isEmpty()?(o.expectedCounter()!=0||o.balanceBefore()!=0):(((Number)s.getFirst().get("counter")).intValue()!=o.expectedCounter()||storage.readLong("card_wallets",o.cardHandle(),"balance",s.getFirst().get("balance"))!=o.balanceBefore()))throw fail(409,"Snapshot ví đã thay đổi.");
  if(s.isEmpty())db.update("INSERT INTO card_wallets(card_handle,counter,balance,pass_scope,pass_start,pass_end) VALUES(?,?,?,?,?,?)",o.cardHandle(),r.counter(),storage.write("card_wallets",o.cardHandle(),"balance",r.balanceAfter()),storage.write("card_wallets",o.cardHandle(),"pass_scope",r.passScope()),storage.write("card_wallets",o.cardHandle(),"pass_start",r.passStart()),storage.write("card_wallets",o.cardHandle(),"pass_end",r.passEnd()));
  else db.update("UPDATE card_wallets SET counter=?,balance=?,pass_scope=?,pass_start=?,pass_end=?,observed_at=CURRENT_TIMESTAMP(6) WHERE card_handle=?",r.counter(),storage.write("card_wallets",o.cardHandle(),"balance",r.balanceAfter()),storage.write("card_wallets",o.cardHandle(),"pass_scope",r.passScope()),storage.write("card_wallets",o.cardHandle(),"pass_start",r.passStart()),storage.write("card_wallets",o.cardHandle(),"pass_end",r.passEnd()),o.cardHandle());
  if(o.scheduled())db.update("UPDATE card_wallets SET pass_bookings=? WHERE card_handle=?",storage.write("card_wallets",o.cardHandle(),"pass_bookings",bookingsJson(r.passes())),o.cardHandle());
  db.update("UPDATE travel_intents SET status=?,counter=?,balance_after=?,charge=?,result=?,reason=?,pass_scope=?,pass_start=?,pass_end=?,pass_bookings=?,confirmed_at=CURRENT_TIMESTAMP(6) WHERE id=?",r.result(),r.counter(),storage.write("travel_intents",id.toString(),"balance_after",r.balanceAfter()),storage.write("travel_intents",id.toString(),"charge",r.charge()),r.result(),storage.write("travel_intents",id.toString(),"reason",r.reason()),storage.write("travel_intents",id.toString(),"pass_scope",r.passScope()),storage.write("travel_intents",id.toString(),"pass_start",r.passStart()),storage.write("travel_intents",id.toString(),"pass_end",r.passEnd()),storage.write("travel_intents",id.toString(),"pass_bookings",bookingsJson(r.passes())),id.toString());
  vn.transport.backend.notifications.CardUsageEvents.record(db,storage,o.cardHandle(),r.counter(),o.kind(),id,r.result(),o.kind().equals("RENEW")?o.fee():r.charge(),r.balanceAfter(),r.route(),r.station(),o.kind().equals("TRIP")?"CARD":o.feeConfirmed()?"CASH":"WALLET",r.reason());
  audit(actor,"TRAVEL_CONFIRMED",r.result());return byId(id,false);
 }
 private void decodePrediction(String id,Map<String,Object> row){
  for(String col:List.of("predicted_charge","predicted_balance"))row.put(col,storage.readLong("travel_intents",id,col,row.get(col)));
  row.put("predicted_pass_scope",storage.readInt("travel_intents",id,"predicted_pass_scope",row.get("predicted_pass_scope")));
  for(String col:List.of("predicted_pass_start","predicted_pass_end"))row.put(col,storage.readDate("travel_intents",id,col,row.get(col)));
  for(String col:List.of("predicted_pass_bookings","predicted_reason"))row.put(col,storage.readText("travel_intents",id,col,row.get(col)));
 }
 private LocalDate toDate(Object d){return d==null?null:d instanceof java.sql.Date dt?dt.toLocalDate():(LocalDate)d;}
 @Transactional public Intent uncertain(UUID id,String actor,String terminal,boolean admin){var first=owned(id,actor,terminal,admin);lock(first.cardHandle());var o=byId(id,true);if(o.status().equals("PENDING")){db.update("UPDATE travel_intents SET status='UNKNOWN' WHERE id=?",id.toString());audit(actor,"TRAVEL_UNCERTAIN","UNKNOWN");}return byId(id,false);}
}
