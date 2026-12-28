package vn.transport.backend.management;

import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.security.SecureRandom;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.Authentication;
import vn.transport.backend.issuance.IssuanceFailure;
import vn.transport.backend.issuance.TerminalBootstrap;
import vn.transport.backend.identity.UserStore;

@Service
public class W2Service {
 @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();
 private final JdbcTemplate db; private final PasswordEncoder encoder; private final UserStore users;
 public W2Service(JdbcTemplate db,PasswordEncoder encoder,UserStore users){this.db=db;this.encoder=encoder;this.users=users;}
 public static boolean has(Authentication a,String r){return a.getAuthorities().stream().anyMatch(x->x.getAuthority().equals("ROLE_"+r));}
 private static boolean masked(Authentication a){return false;}
 private static void require(boolean ok,int status,String code,String msg){if(!ok)throw new IssuanceFailure(status,code,msg);}
 private static void writer(Authentication a){require(has(a,"ADMIN"),403,"ACCESS_DENIED","Chỉ nhân viên có quyền thay đổi.");}
 private static void admin(Authentication a){require(has(a,"ADMIN"),403,"ACCESS_DENIED","Cần quyền quản trị.");}
 public static void page(int p,int s){require(p>=0&&p<=100000&&s>=1&&s<=100,400,"INVALID_PAGE","Phân trang không hợp lệ.");}
 private static String text(String s,int max){require(s!=null&&!s.isBlank()&&s.length()<=max,400,"INVALID_INPUT","Dữ liệu bắt buộc không hợp lệ.");return s.trim();}
 private static final String TX="SELECT id,card_handle, 'TOP_UP' kind,status,amount,0 fee,balance_before,balance_after,counter,terminal_id,created_by,created_at,confirmed_at FROM top_up_intents UNION ALL SELECT id,card_handle,kind,status,charge amount,fee,balance_before,balance_after,counter,terminal_id,created_by,created_at,confirmed_at FROM travel_intents";
 private static final String PENDING="SELECT id,card_handle,'ISSUANCE' kind,status,terminal_id,created_by,created_at FROM card_issuances WHERE status IN ('ISSUING','UNKNOWN') UNION ALL SELECT id,card_handle,kind,status,terminal_id,created_by,created_at FROM card_operations WHERE status IN ('PENDING','UNKNOWN') UNION ALL SELECT id,card_handle,'TOP_UP' kind,status,terminal_id,created_by,created_at FROM top_up_intents WHERE status IN ('PENDING','UNKNOWN') UNION ALL SELECT id,card_handle,kind,status,terminal_id,created_by,created_at FROM travel_intents WHERE status IN ('PENDING','UNKNOWN')";
 private record Where(String sql,List<Object> args){}
 private void cardScope(StringBuilder sql,List<Object> args,Authentication auth){
  if(has(auth,"ADMIN"))return;
  if(has(auth,"USER")){
   sql.append(" AND c.status='CONFIRMED' AND EXISTS (SELECT 1 FROM user_cards uc JOIN users u ON u.id=uc.user_id WHERE uc.card_handle=c.card_handle AND u.id=? AND u.enabled=1)");
   args.add(UserStore.accountId(auth,db));
  }else{sql.append(" AND c.created_by=?");args.add(auth.getName());}
 }
 private Where filters(Map<String,String> f,Authentication a){var s=new StringBuilder(" WHERE 1=1");var args=new ArrayList<Object>();cardScope(s,args,a);for(String k:List.of("kind","status","terminal")){String v=f.get(k);if(v!=null&&!v.isBlank()){s.append(" AND t.").append(k.equals("terminal")?"terminal_id":k).append("=?");args.add(text(v,64));}}String q=f.get("q");if(q!=null&&!q.isBlank()){require(q.length()<=120,400,"INVALID_FILTER","Tìm kiếm quá dài.");s.append(" AND (CONVERT(t.id USING utf8mb4) COLLATE utf8mb4_0900_ai_ci LIKE ? OR CONVERT(c.card_code USING utf8mb4) COLLATE utf8mb4_0900_ai_ci LIKE ? OR CONVERT(c.card_handle USING utf8mb4) COLLATE utf8mb4_0900_ai_ci LIKE ?)");for(int i=0;i<3;i++)args.add("%"+q+"%");}dates(s,args,"t.created_at",f.get("from"),f.get("to"));return new Where(s.toString(),args);}
 private static void dates(StringBuilder sql,List<Object> args,String col,String from,String to){try{LocalDate a=from==null||from.isBlank()?null:LocalDate.parse(from),b=to==null||to.isBlank()?null:LocalDate.parse(to);require(a==null||b==null||!a.isAfter(b),400,"INVALID_DATE","Khoảng ngày không hợp lệ.");ZoneId zone=ZoneId.of("Asia/Ho_Chi_Minh");if(a!=null){sql.append(" AND ").append(col).append(">=?");args.add(Timestamp.from(a.atStartOfDay(zone).toInstant()));}if(b!=null){sql.append(" AND ").append(col).append("<?");args.add(Timestamp.from(b.plusDays(1).atStartOfDay(zone).toInstant()));}}catch(DateTimeException e){throw new IssuanceFailure(400,"INVALID_DATE","Ngày không hợp lệ.");}}
 private List<Map<String,Object>> rows(String sql,List<Object> args){return db.query(sql,(r,n)->{var m=new LinkedHashMap<String,Object>();var meta=r.getMetaData();for(int i=1;i<=meta.getColumnCount();i++){Object v=r.getObject(i);if(v instanceof Timestamp t)v=t.toInstant();m.put(meta.getColumnLabel(i),v);}if(storage.enabled()&&sql.contains("FROM reconciliation_requests ")&&m.containsKey("reason"))m.put("reason",storage.readText("reconciliation_requests",m.get("id").toString(),"reason",m.get("reason")));return m;},args.toArray());}
 private Map<String,Object> paged(String select,String source,Where w,int p,int s){page(p,s);long total=db.queryForObject("SELECT COUNT(*) "+source+w.sql,Long.class,w.args.toArray());var args=new ArrayList<>(w.args);args.add(s);args.add(p*s);return Map.of("items",rows(select+source+w.sql+" ORDER BY t.created_at DESC,t.id LIMIT ? OFFSET ?",args),"total",total,"page",p,"size",s);}
 private static final String TX_COLUMNS="SELECT t.id,t.card_handle AS cardHandle,c.card_code AS cardCode,t.kind,t.status,t.amount,t.fee,t.balance_before AS balanceBefore,t.balance_after AS balanceAfter,t.counter,t.terminal_id AS terminalId,t.created_by AS createdBy,t.created_at AS createdAt,t.confirmed_at AS confirmedAt,'TERMINAL_REPORTED' AS evidenceLevel,CASE WHEN t.confirmed_at IS NULL THEN 'QUEUED' ELSE 'ACKED' END AS deliveryStatus ";
 private List<Map<String,Object>> encryptedTransactions(Map<String,String> filters,Authentication auth){
  var scoped=new HashMap<>(filters);String q=scoped.remove("q");var where=filters(scoped,auth);
  require(q==null||q.length()<=120,400,"INVALID_FILTER","Tìm kiếm quá dài.");
  String select=TX_COLUMNS.replace("c.card_code AS cardCode","c.card_code_value AS cardCode");
  var all=rows(select+"FROM ("+TX+") t JOIN card_issuances c ON c.card_handle=t.card_handle"+where.sql+" ORDER BY t.created_at DESC,t.id",where.args);
  var result=new ArrayList<Map<String,Object>>();
  for(var row:all){
   String id=(String)row.get("id"),handle=(String)row.get("cardHandle"),kind=(String)row.get("kind");String table=kind.equals("TOP_UP")?"top_up_intents":"travel_intents";
   row.put("cardCode",storage.readText("card_issuances",handle,"card_code_value",row.get("cardCode")));
   row.put("amount",storage.readLong(table,id,kind.equals("TOP_UP")?"amount":"charge",row.get("amount")));
   if(!kind.equals("TOP_UP"))row.put("fee",storage.readLong(table,id,"fee",row.get("fee")));
   row.put("balanceBefore",storage.readLong(table,id,"balance_before",row.get("balanceBefore")));row.put("balanceAfter",storage.readLong(table,id,"balance_after",row.get("balanceAfter")));
   if(q==null||q.isBlank()||List.of(id,handle,Objects.toString(row.get("cardCode"),"")).stream().anyMatch(v->v.toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT))))result.add(row);
  }
  mask(result,auth);return result;
 }
 private Map<String,Object> encryptedSummary(Map<String,String> f,Authentication auth){
  var all=encryptedTransactions(Map.of("from",f.getOrDefault("from",""),"to",f.getOrDefault("to","")),auth);
  long top=0,trips=0,fees=0,count=0,pending=0;
  for(var r:all){String kind=(String)r.get("kind"),status=(String)r.get("status");
   if(Set.of("PENDING","UNKNOWN").contains(status))pending++;
   if(!status.equals("SUCCESS"))continue;
   if(kind.equals("TOP_UP"))top=Math.addExact(top,((Number)r.get("amount")).longValue());
   if(kind.equals("TRIP")){count++;trips=Math.addExact(trips,((Number)r.get("amount")).longValue());}
   if(kind.equals("RENEW"))fees=Math.addExact(fees,((Number)r.get("fee")).longValue());
  }
  var sql=new StringBuilder("SELECT COUNT(*) FROM card_issuances c WHERE c.status='CONFIRMED'");var args=new ArrayList<Object>();
  cardScope(sql,args,auth);dates(sql,args,"c.confirmed_at",f.get("from"),f.get("to"));
  return Map.of("topUpTotal",top,"tripFareTotal",trips,"passFeeTotal",fees,"tripCount",count,"pendingCount",pending,"confirmedCards",db.queryForObject(sql.toString(),Long.class,args.toArray()),"evidenceLevel","TERMINAL_REPORTED");
 }
 private void mask(List<Map<String,Object>> rows,Authentication a){if(has(a,"USER")&&!has(a,"ADMIN"))for(var r:rows){r.remove("terminalId");r.remove("createdBy");}if(masked(a))for(var r:rows){r.put("cardHandle","***");r.put("cardCode","***");}}
 @SuppressWarnings("unchecked") public Map<String,Object> transactions(Map<String,String> f,int p,int s,Authentication a){if(storage.enabled()){page(p,s);var all=encryptedTransactions(f,a);return Map.of("items",all.stream().skip((long)p*s).limit(s).toList(),"total",all.size(),"page",p,"size",s);}
 var result=paged(TX_COLUMNS,"FROM ("+TX+") t JOIN card_issuances c ON c.card_handle=t.card_handle",filters(f,a),p,s);mask((List<Map<String,Object>>)result.get("items"),a);return result;}
 @Transactional public String export(Map<String,String> f,Authentication a){var w=filters(f,a);var rs=storage.enabled()?encryptedTransactions(f,a):rows(TX_COLUMNS+"FROM ("+TX+") t JOIN card_issuances c ON c.card_handle=t.card_handle"+w.sql+" ORDER BY t.created_at DESC,t.id LIMIT 10001",w.args);require(rs.size()<=10000,400,"EXPORT_LIMIT","Tối đa 10000 dòng; thu hẹp bộ lọc.");mask(rs,a);String[] keys={"id","cardHandle","cardCode","kind","status","amount","fee","balanceBefore","balanceAfter","counter","terminalId","createdBy","createdAt","confirmedAt","evidenceLevel","deliveryStatus"};var out=new StringBuilder(String.join(",",keys)).append("\r\n");for(var r:rs){for(int i=0;i<keys.length;i++){if(i>0)out.append(',');out.append(csv(r.get(keys[i])));}out.append("\r\n");}audit(a,"TRANSACTIONS_EXPORT","TRANSACTIONS",null,"rows="+rs.size());return out.toString();}
 static String csv(Object value){String s=value==null?"":value.toString();String stripped=s.stripLeading();if(!stripped.isEmpty()&&"=+-@\t\r\n".indexOf(stripped.charAt(0))>=0||s.startsWith("\t")||s.startsWith("\r")||s.startsWith("\n"))s="'"+s;return "\""+s.replace("\"","\"\"")+"\"";}
 public Map<String,Object> summary(Map<String,String> f,Authentication a){if(storage.enabled())return encryptedSummary(f,a);var w=filters(Map.of("from",f.getOrDefault("from",""),"to",f.getOrDefault("to","")),a);var m=rows("SELECT COALESCE(SUM(CASE WHEN t.kind='TOP_UP' AND t.status='SUCCESS' THEN t.amount ELSE 0 END),0) AS topUpTotal,COALESCE(SUM(CASE WHEN t.kind='TRIP' AND t.status='SUCCESS' THEN t.amount ELSE 0 END),0) AS tripFareTotal,COALESCE(SUM(CASE WHEN t.kind='RENEW' AND t.status='SUCCESS' THEN t.fee ELSE 0 END),0) AS passFeeTotal,COALESCE(SUM(t.kind='TRIP' AND t.status='SUCCESS'),0) AS tripCount,COALESCE(SUM(t.status IN ('PENDING','UNKNOWN')),0) AS pendingCount FROM ("+TX+") t JOIN card_issuances c ON c.card_handle=t.card_handle"+w.sql,w.args).getFirst();var sql=new StringBuilder("SELECT COUNT(*) FROM card_issuances c WHERE c.status='CONFIRMED'");var args=new ArrayList<Object>();cardScope(sql,args,a);dates(sql,args,"c.confirmed_at",f.get("from"),f.get("to"));m.put("confirmedCards",db.queryForObject(sql.toString(),Long.class,args.toArray()));m.put("evidenceLevel","TERMINAL_REPORTED");return m;}
 public Map<String,Object> reconciliation(Map<String,String> f,int p,int s,Authentication a){
  if(storage.enabled()){
   page(p,s);var filter=new HashMap<>(f);String q=filter.remove("q");var w=filters(filter,a);
   var all=rows("SELECT t.id,t.kind,t.card_handle AS cardHandle,c.card_code_value AS cardCode,t.terminal_id AS terminalId,t.created_by AS createdBy,t.status,t.created_at AS createdAt,r.status AS requestStatus FROM ("+PENDING+") t JOIN card_issuances c ON c.card_handle=t.card_handle LEFT JOIN reconciliation_requests r ON r.kind=t.kind AND r.operation_id=t.id"+w.sql+" ORDER BY t.created_at DESC,t.id",w.args);
   for(var row:all)row.put("cardCode",storage.readText("card_issuances",(String)row.get("cardHandle"),"card_code_value",row.get("cardCode")));
   var matches=all.stream().filter(row->q==null||q.isBlank()||List.of(row.get("id").toString(),row.get("cardHandle").toString(),row.get("cardCode").toString()).stream().anyMatch(v->v.toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT)))).toList();
   return Map.of("items",matches.stream().skip((long)p*s).limit(s).toList(),"total",matches.size(),"page",p,"size",s);
  }
  var result=paged("SELECT t.id,t.kind,t.card_handle AS cardHandle,c.card_code AS cardCode,t.terminal_id AS terminalId,t.created_by AS createdBy,t.status,t.created_at AS createdAt,r.status AS requestStatus ","FROM ("+PENDING+") t JOIN card_issuances c ON c.card_handle=t.card_handle LEFT JOIN reconciliation_requests r ON r.kind=t.kind AND r.operation_id=t.id",filters(f,a),p,s);@SuppressWarnings("unchecked")var list=(List<Map<String,Object>>)result.get("items");mask(list,a);return result;
 }
 public record ReconRequest(String kind,UUID id,String reason){}
 @Transactional public Map<String,Object> request(ReconRequest r,Authentication a){writer(a);require(r.id!=null&&Set.of("ISSUANCE","PROFILE","PHOTO","PIN","TOP_UP","TRIP","RENEW").contains(r.kind==null?"":r.kind),400,"INVALID_INPUT","Loại giao dịch không hợp lệ.");String reason=text(r.reason,500);var existing=db.queryForList("SELECT id,card_handle FROM reconciliation_requests WHERE kind=? AND operation_id=?",r.kind,r.id.toString());if(!existing.isEmpty()){var item=existing.getFirst();scopeHandle((String)item.get("card_handle"),a);return reconView(r.kind,r.id.toString());}var list=rows("SELECT t.* FROM ("+PENDING+") t JOIN card_issuances c ON c.card_handle=t.card_handle WHERE t.kind=? AND t.id=?"+(has(a,"ADMIN")?"":" AND c.created_by=?"),has(a,"ADMIN")?List.of(r.kind,r.id.toString()):List.of(r.kind,r.id.toString(),a.getName()));require(!list.isEmpty(),404,"NOT_FOUND","Không có giao dịch cần đối chiếu trong phạm vi.");var op=list.getFirst();String reconciliationId=UUID.randomUUID().toString();db.update("INSERT INTO reconciliation_requests(id,kind,operation_id,card_handle,terminal_id,created_by,requested_by,reason) VALUES(?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id=id",reconciliationId,r.kind,r.id.toString(),op.get("card_handle"),op.get("terminal_id"),op.get("created_by"),a.getName(),storage.write("reconciliation_requests",reconciliationId,"reason",reason));audit(a,"RECONCILIATION_REQUEST","TRANSACTION",r.id.toString(),reason);return reconView(r.kind,r.id.toString());}
 private static final String RECON_COLUMNS="SELECT id,kind,operation_id AS operationId,card_handle AS cardHandle,terminal_id AS terminalId,created_by AS createdBy,requested_by AS requestedBy,reason,status,created_at AS createdAt FROM reconciliation_requests ";
 private Map<String,Object> reconView(String kind,String id){return rows(RECON_COLUMNS+"WHERE kind=? AND operation_id=?",List.of(kind,id)).getFirst();}
 public List<Map<String,Object>> terminalRequests(String terminal,Authentication a){writer(a);return rows(RECON_COLUMNS+"WHERE terminal_id=? AND created_by=? ORDER BY created_at,id",List.of(terminal,a.getName()));}
 public Map<String,Object> audits(Map<String,String> f,int p,int s,Authentication a){page(p,s);var sql=new StringBuilder(" WHERE 1=1");var args=new ArrayList<Object>();if(!has(a,"ADMIN")){sql.append(" AND t.actor=?");args.add(a.getName());}for(String key:List.of("actor","action"))if(f.containsKey(key)&&!f.get(key).isBlank()){sql.append(" AND t.").append(key).append("=?");args.add(storage.enabled()&&key.equals("actor")?users.internal(text(f.get(key),64)):text(f.get(key),64));}dates(sql,args,"t.occurred_at",f.get("from"),f.get("to"));var w=new Where(sql.toString(),args);long total=db.queryForObject("SELECT COUNT(*) FROM audit_logs t"+w.sql,Long.class,args.toArray());args.add(s);args.add(p*s);var list=rows("SELECT t.id,t.actor,t.action,t.outcome,t.target_type AS targetType,t.target_id AS targetId,t.reason,t.occurred_at AS createdAt FROM audit_logs t"+w.sql+" ORDER BY t.occurred_at DESC,t.id DESC LIMIT ? OFFSET ?",args);if(storage.enabled())for(var r:list)r.put("reason",storage.readText("audit_logs",r.get("id").toString(),"reason",r.get("reason")));if(masked(a))for(var r:list){r.put("reason",null);r.put("targetId",null);}return Map.of("items",list,"total",total,"page",p,"size",s);}
 private void scopeHandle(String handle,Authentication a){var list=db.queryForList("SELECT created_by FROM card_issuances WHERE card_handle=?",String.class,handle);require(!list.isEmpty(),404,"NOT_FOUND","Không tìm thấy thẻ.");require(has(a,"ADMIN")||a.getName().equals(list.getFirst()),403,"ACCESS_DENIED","Thẻ ngoài phạm vi.");}
 private String handle(UUID id,Authentication a){var list=db.queryForList("SELECT card_handle FROM card_issuances WHERE id=?",String.class,id.toString());require(!list.isEmpty(),404,"NOT_FOUND","Không tìm thấy thẻ.");scopeHandle(list.getFirst(),a);return list.getFirst();}
 public Map<String,Object> management(UUID id,Authentication a){String h=handle(id,a);var list=rows("SELECT status,version,reason FROM card_management WHERE card_handle=?",List.of(h));var result=list.isEmpty()?new LinkedHashMap<String,Object>(Map.of("status","ACTIVE","version",0)):list.getFirst();if(!list.isEmpty())result.put("reason",storage.readText("card_management",h,"reason",result.get("reason")));if(masked(a))result.put("reason",null);result.put("reissuePending",db.queryForObject("SELECT COUNT(*) FROM lost_card_reissues r JOIN card_issuances c ON c.id=r.new_issuance_id WHERE c.card_handle=? AND r.status='PENDING'",Integer.class,h)>0);return vn.transport.backend.issuance.CardPinStatusService.management(db,h,result);}
 public record Management(String status,Integer expectedVersion,String reason){}
 @Transactional public Map<String,Object> management(UUID id,Management r,Authentication a){writer(a);String h=handle(id,a);require(!"ACTIVE".equals(r.status)||!vn.transport.backend.issuance.CardPinStatusService.locked(db,h),409,"CARD_LOCKED","Dùng thao tác mở khóa thẻ có xác nhận trên thẻ của ADMIN.");require(r.status!=null&&Set.of("ACTIVE","SUSPENDED","LOST","RETIRED").contains(r.status)&&r.expectedVersion!=null&&r.expectedVersion>=0,400,"INVALID_INPUT","Trạng thái hoặc phiên bản không hợp lệ.");String reason=text(r.reason,500);db.queryForObject("SELECT card_handle FROM card_profiles WHERE card_handle=? FOR UPDATE",String.class,h);require(db.queryForList("SELECT r.id FROM lost_card_reissues r JOIN card_issuances c ON c.id=r.new_issuance_id WHERE r.old_card_handle=? OR (c.card_handle=? AND r.status='PENDING') FOR UPDATE",String.class,h,h).isEmpty(),409,"REISSUE_MANAGED","Thẻ thuộc yêu cầu cấp lại. Hoàn tất hoặc đối chiếu yêu cầu cấp lại; không đổi trạng thái thủ công.");db.update("INSERT IGNORE INTO card_management(card_handle) VALUES(?)",h);require(db.update("UPDATE card_management SET status=?,version=version+1,reason=?,updated_at=CURRENT_TIMESTAMP(6) WHERE card_handle=? AND version=?",r.status,storage.write("card_management",h,"reason",reason),h,r.expectedVersion)==1,409,"VERSION_CONFLICT","Trạng thái đã thay đổi; tải lại trước khi sửa.");audit(a,"CARD_MANAGEMENT","CARD",id.toString(),reason);return management(id,a);}
 private void audit(Authentication a,String action,String type,String id,String reason){storage.audit(db,a.getName(),action,type,id,reason);}
 public Map<String,Object> terminals(int p,int s,Authentication a){admin(a);page(p,s);return Map.of("items",rows("SELECT terminal_id AS terminalId,name,role,enabled FROM terminals ORDER BY terminal_id LIMIT ? OFFSET ?",List.of(s,p*s)),"total",db.queryForObject("SELECT COUNT(*) FROM terminals",Long.class),"page",p,"size",s);}
 public record Terminal(String terminalId,String name,String role,Boolean enabled){}
 private static void terminalRole(String role){require(role!=null&&Set.of("QUAY_DICH_VU","TRAM_XE_BUYT","TRAM_TAU_DIEN").contains(role),400,"INVALID_INPUT","Vai trò thiết bị không hợp lệ.");}
 @Transactional public Map<String,Object> createTerminal(Terminal r,Authentication a){admin(a);String id=text(r.terminalId,64);require(id.matches("[A-Z0-9_-]{3,64}"),400,"INVALID_INPUT","Mã thiết bị không hợp lệ.");String name=text(r.name,120);terminalRole(r.role);require(db.queryForObject("SELECT COUNT(*) FROM terminals WHERE terminal_id=?",Long.class,id)==0,409,"DUPLICATE_TERMINAL","Mã thiết bị đã tồn tại.");String key=HexFormat.of().formatHex(new SecureRandom().generateSeed(32));db.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,?,?,?)",id,name,r.role,TerminalBootstrap.hash(key));audit(a,"TERMINAL_CREATE","TERMINAL",id,null);var m=terminal(id);m.put("key",key);return m;}
 private Map<String,Object> terminal(String id){var list=rows("SELECT terminal_id AS terminalId,name,role,enabled FROM terminals WHERE terminal_id=?",List.of(id));require(!list.isEmpty(),404,"NOT_FOUND","Không tìm thấy thiết bị.");return list.getFirst();}
 @Transactional public Map<String,Object> patchTerminal(String id,Terminal r,Authentication a){admin(a);var old=terminal(id);String name=r.name==null?(String)old.get("name"):text(r.name,120),role=r.role==null?(String)old.get("role"):r.role;terminalRole(role);db.update("UPDATE terminals SET name=?,role=?,enabled=? WHERE terminal_id=?",name,role,r.enabled==null?old.get("enabled"):r.enabled,id);audit(a,"TERMINAL_UPDATE","TERMINAL",id,null);return terminal(id);}
 public record NewUser(String username,String displayName,String password,List<String> roles){}
 public record EditUser(String displayName,Boolean enabled,List<String> roles){}
 private static List<String> roles(List<String> roles){require(roles!=null&&roles.size()==1&&roles.stream().allMatch(x->"ADMIN".equals(x)||"USER".equals(x)),400,"INVALID_INPUT","Chọn một vai trò: ADMIN hoặc USER.");return List.copyOf(roles);}
 @Transactional public UserStore.UserView createUser(NewUser r,Authentication a){
  admin(a);String username=text(r.username,64);require(username.matches("[A-Za-z0-9_.-]{3,64}"),400,"INVALID_INPUT","Tên tài khoản không hợp lệ.");
  String name=text(r.displayName,120);require(r.password!=null&&r.password.length()>=8&&r.password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=72,400,"INVALID_PASSWORD","Mật khẩu cần 8 ký tự trở lên, tối đa 72 byte.");var roles=roles(r.roles);
  boolean phone=username.matches("0[35789][0-9]{8}");
  if(phone){
   db.update("INSERT IGNORE INTO account_phone_claims(phone_number) VALUES(?)",storage.lookup("phone",username));
   var claim=db.queryForMap("SELECT user_id,request_id FROM account_phone_claims WHERE phone_number=? FOR UPDATE",storage.lookup("phone",username));
   require(claim.get("user_id")==null&&claim.get("request_id")==null,409,"PHONE_IN_USE","Số điện thoại đã được sử dụng.");
  }
  require(db.queryForObject("SELECT COUNT(*) FROM users WHERE username=?",Long.class,users.loginToken(username))==0,409,"DUPLICATE_USER","Tài khoản đã tồn tại.");
  long id=users.create(username,name,encoder.encode(r.password),phone&&roles.equals(List.of("USER"))?username:null,false);for(String role:roles)db.update("INSERT INTO user_roles(user_id,role_name) VALUES(?,?)",id,role);
  if(phone)db.update("UPDATE account_phone_claims SET user_id=? WHERE phone_number=?",id,storage.lookup("phone",username));
  audit(a,"USER_CREATE","USER",Long.toString(id),null);return users.view(username);
 }
 @Transactional public UserStore.UserView patchUser(long id,EditUser r,Authentication a){
  admin(a);db.queryForList("SELECT id FROM users ORDER BY id FOR UPDATE",Long.class);
  var found=db.queryForList("SELECT username FROM users WHERE id=?",String.class,id);
  require(!found.isEmpty(),404,"NOT_FOUND","Không tìm thấy tài khoản.");
  String username=found.getFirst();var old=users.view(username);var next=r.roles==null?old.roles():roles(r.roles);
  require(next.size()==1,400,"INVALID_INPUT","Chọn một vai trò: ADMIN hoặc USER.");
  require(!next.contains("ADMIN")||old.card()==null,409,"CARD_LINK_EXISTS","Hủy liên kết thẻ trước khi chuyển tài khoản thành quản trị viên.");
  boolean enabled=r.enabled==null?old.enabled():r.enabled;
  boolean removal=old.roles().contains("ADMIN")&&(!next.contains("ADMIN")||!enabled);
  require(!username.equals(a.getName())||(enabled&&next.contains("ADMIN")),409,"SELF_ADMIN_GUARD","Không thể vô hiệu hóa hoặc bỏ quyền quản trị của chính mình.");
  if(removal){long others=db.queryForObject("SELECT COUNT(*) FROM users u JOIN user_roles r ON r.user_id=u.id WHERE u.enabled=1 AND r.role_name='ADMIN' AND u.id<>?",Long.class,id);require(others>0,409,"LAST_ADMIN_GUARD","Phải giữ ít nhất một quản trị viên hoạt động.");}
  boolean revoke=enabled!=old.enabled()||!next.equals(old.roles());
  db.update("UPDATE users SET display_name=?,enabled=?,auth_version=auth_version+? WHERE id=?",storage.write("users",Long.toString(id),"display_name",r.displayName==null?old.displayName():text(r.displayName,120)),enabled,revoke?1:0,id);
  db.update("DELETE FROM user_roles WHERE user_id=?",id);for(String role:next)db.update("INSERT INTO user_roles(user_id,role_name) VALUES(?,?)",id,role);
  audit(a,"USER_UPDATE","USER",Long.toString(id),null);return users.view(username);
 }
}
