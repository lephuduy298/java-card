package vn.transport.backend.maintenance;
import java.time.*;
import java.util.*;
import java.sql.ResultSet;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.issuance.*;
@Service
public class MaintenanceService {
 private final JdbcTemplate db;
 private final RequestPhotoStore photos;
 public MaintenanceService(JdbcTemplate db,RequestPhotoStore photos) {this.db=db;this.photos=photos;}
 public record Snapshot(String cardHandle,int revision,String fullName,LocalDate birthDate,int priorityCode,int photoLength,Instant observedAt) { }
 public record Operation(UUID id,String cardHandle,String kind,int expectedRevision,String fullName,LocalDate birthDate,Integer priorityCode,int photoLength,String photoDigest,String createdBy,String terminalId,String status,Instant createdAt,Instant confirmedAt) { }
 public record Request(UUID id,String cardHandle,String kind,Integer expectedRevision,String fullName,LocalDate birthDate,Integer priorityCode,Integer photoLength,String photoDigest) { }
 public record Observation(UUID operationId,String cardHandle,String kind,Integer revision,Integer photoLength,String fullName,LocalDate birthDate,Integer priorityCode,String photoDigest) { }
 private IssuanceFailure fail(int status,String message) { return new IssuanceFailure(status,"MAINTENANCE_REJECTED",message); }
 private Operation map(ResultSet r,int row) throws java.sql.SQLException {
  var d=r.getDate("birth_date");var c=r.getTimestamp("confirmed_at");
  return new Operation(UUID.fromString(r.getString("id")),r.getString("card_handle"),r.getString("kind"),r.getInt("expected_revision"),r.getString("full_name"),d==null?null:d.toLocalDate(),(Integer)r.getObject("priority_code"),r.getInt("photo_length"),r.getString("photo_digest"),r.getString("created_by"),r.getString("terminal_id"),r.getString("status"),r.getTimestamp("created_at").toInstant(),c==null?null:c.toInstant());
 }
 public void scope(String handle,String actor,boolean admin) {
  var rows=db.queryForList("SELECT created_by,status FROM card_issuances WHERE card_handle=?",handle);
  if(rows.isEmpty()) throw fail(404,"Không tìm thấy thẻ.");
  if(!admin&&!actor.equals(rows.getFirst().get("created_by"))) throw fail(403,"Thẻ không thuộc phạm vi nhân viên này.");
  if(!"CONFIRMED".equals(rows.getFirst().get("status"))) throw fail(409,"Thẻ chưa được xác nhận phát hành.");
 }
 public Snapshot snapshot(String handle) {
  var rows=db.query("SELECT * FROM card_profiles WHERE card_handle=? FOR UPDATE",(r,n)->new Snapshot(handle,r.getInt("revision"),r.getString("full_name"),r.getDate("birth_date").toLocalDate(),r.getInt("priority_code"),r.getInt("photo_length"),r.getTimestamp("observed_at").toInstant()),handle);
  if(rows.isEmpty()) throw fail(409,"Chưa có snapshot thẻ đã xác nhận.");return rows.getFirst();
 }
 private Operation byId(UUID id,boolean lock) {
  var rows=db.query("SELECT * FROM card_operations WHERE id=?"+(lock?" FOR UPDATE":""),this::map,id.toString());
  if(rows.isEmpty()) throw fail(404,"Không tìm thấy phiếu cập nhật.");return rows.getFirst();
 }
 public Operation owned(UUID id,String actor,String terminal) {
  Operation o=byId(id,false);
  if(!o.createdBy().equals(actor)||!Objects.equals(o.terminalId(),terminal)) throw fail(403,"Phiếu không thuộc nhân viên/thiết bị này.");return o;
 }
 public List<Operation> list(String handle) { return db.query("SELECT * FROM card_operations WHERE card_handle=? ORDER BY created_at DESC LIMIT 100",this::map,handle); }
 private void lockCard(String h) { db.queryForObject("SELECT revision FROM card_profiles WHERE card_handle=? FOR UPDATE",Integer.class,h); }
 @Transactional public Operation reserve(Request r,String actor,String terminal,boolean admin,boolean browser) {
  if(r.id()==null||r.cardHandle()==null||!r.cardHandle().matches("[a-f0-9]{32}")||r.expectedRevision()==null||r.expectedRevision()<1||r.expectedRevision()>=32767||!Set.of("PROFILE","PHOTO","PIN").contains(Objects.toString(r.kind(),""))) throw fail(400,"Phiếu không hợp lệ.");
  if(browser&&!Set.of("PROFILE","PHOTO").contains(r.kind())) throw fail(400,"Web chỉ tạo phiếu sửa hồ sơ.");
  String name=null;LocalDate birth=null;Integer priority=null;int length=0;String digest=null;
  if(r.kind().equals("PROFILE")) {name=IssuanceService.name(r.fullName());birth=r.birthDate();priority=r.priorityCode();if(priority==null)throw fail(400,"Thiếu đối tượng.");IssuanceService.validate(birth,priority);}
  else if(r.fullName()!=null||r.birthDate()!=null||r.priorityCode()!=null) throw fail(400,"Phiếu này không nhận hồ sơ.");
  if(r.kind().equals("PHOTO")) {length=r.photoLength()==null?0:r.photoLength();digest=r.photoDigest();if(length<1||length>2048||digest==null||!digest.matches("[a-f0-9]{64}"))throw fail(400,"Ảnh tối đa 2048 byte, cần SHA-256.");}
  else if((r.photoLength()!=null&&r.photoLength()!=0)||r.photoDigest()!=null)throw fail(400,"Phiếu không nhận thông tin ảnh.");
  scope(r.cardHandle(),actor,admin);lockCard(r.cardHandle());
  var old=db.query("SELECT * FROM card_operations WHERE id=? FOR UPDATE",this::map,r.id().toString());
  if(!old.isEmpty()) {
   Operation o=old.getFirst();
   if(!o.createdBy().equals(actor)||(!browser||terminal!=null)&&!Objects.equals(o.terminalId(),terminal))throw fail(403,"Phiếu thuộc nhân viên/thiết bị khác.");
   if(!o.cardHandle().equals(r.cardHandle())||!o.kind().equals(r.kind())||o.expectedRevision()!=r.expectedRevision()||!Objects.equals(o.fullName(),name)||!Objects.equals(o.birthDate(),birth)||!Objects.equals(o.priorityCode(),priority)||o.photoLength()!=length||!Objects.equals(o.photoDigest(),digest))throw fail(409,"Mã thao tác đã gắn với nội dung khác.");return o;
  }
  vn.transport.backend.travel.TravelService.activeAndNoTravel(db,r.cardHandle());
  Snapshot current=snapshot(r.cardHandle());
  if(current.revision()!=r.expectedRevision())throw fail(409,"Phiên bản đã thay đổi; làm mới và đối chiếu.");
  if(!browser&&r.kind().equals("PROFILE")&&priority.intValue()!=current.priorityCode())throw fail(403,"Không được thay đổi đối tượng tại quầy dịch vụ.");
  if(db.queryForObject("SELECT COUNT(*) FROM card_operations WHERE card_handle=? AND status<>'CONFIRMED' FOR UPDATE",Long.class,r.cardHandle())!=0)throw fail(409,"Thẻ đang có phiếu chờ. Cần hoàn tất phiếu trước.");
  if(!db.queryForList("SELECT id FROM top_up_intents WHERE card_handle=? AND status IN ('PENDING','UNKNOWN') FOR UPDATE",String.class,r.cardHandle()).isEmpty())throw fail(409,"Thẻ đang có giao dịch tiền chưa đối chiếu.");
  db.update("INSERT INTO card_operations(id,card_handle,kind,expected_revision,full_name,birth_date,priority_code,photo_length,photo_digest,created_by,terminal_id) VALUES(?,?,?,?,?,?,?,?,?,?,?)",r.id().toString(),r.cardHandle(),r.kind(),r.expectedRevision(),name,birth,priority,length,digest,actor,terminal);
  db.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,'CARD_OPERATION_RESERVED','SUCCESS')",actor);return byId(r.id(),false);
 }
 public record PhotoRequest(UUID id,String cardHandle,Integer expectedRevision,String photoBase64) { }
 @Transactional public Operation prepareTerminalPhoto(PhotoRequest r,String actor,String terminal,boolean admin){
  byte[] bytes;String digest;
  try{if(r.photoBase64()==null||r.photoBase64().length()>2800)throw new IllegalArgumentException();bytes=Base64.getDecoder().decode(r.photoBase64());if(bytes.length<1||bytes.length>2048)throw new IllegalArgumentException();
   try(var in=javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(bytes))){var readers=javax.imageio.ImageIO.getImageReaders(in);if(!readers.hasNext())throw new IllegalArgumentException();var reader=readers.next();try{reader.setInput(in);if(!reader.getFormatName().equalsIgnoreCase("JPEG")||reader.getWidth(0)>96||reader.getHeight(0)>96||reader.read(0)==null)throw new IllegalArgumentException();}finally{reader.dispose();}}
   digest=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));}
  catch(Exception e){throw fail(400,"Ảnh đã chuẩn hóa phải hợp lệ và tối đa 2048 byte.");}
  var o=reserve(new Request(r.id(),r.cardHandle(),"PHOTO",r.expectedRevision(),null,null,null,bytes.length,digest),actor,terminal,admin,false);
  if(!o.status().equals("CONFIRMED")&&db.queryForObject("SELECT COUNT(*) FROM operation_request_photos WHERE operation_id=?",Integer.class,o.id().toString())==0)photos.saveOperation(o.id(),bytes);return o;
 }
 @Transactional public Operation preparePhoto(PhotoRequest r,String actor,boolean admin) {
  var p=photos.prepare(r.photoBase64());
  var o=reserve(new Request(r.id(),r.cardHandle(),"PHOTO",r.expectedRevision(),null,null,null,p.content().length,p.digest()),actor,null,admin,true);
  if(!o.status().equals("CONFIRMED")) {
   Integer count=db.queryForObject("SELECT COUNT(*) FROM operation_request_photos WHERE operation_id=?",Integer.class,o.id().toString());
   if(count==0)photos.saveOperation(o.id(),p.content());
  }return o;
 }
 public byte[] requestPhoto(UUID id,String actor,String terminal) {
  var o=owned(id,actor,terminal);if(!o.kind().equals("PHOTO")||o.status().equals("CONFIRMED"))throw fail(409,"Phiếu không còn ảnh chờ thực hiện.");return photos.operation(id);
 }
 public List<Operation> queue(String actor,String terminal) {return db.query("SELECT * FROM card_operations WHERE created_by=? AND (terminal_id IS NULL OR terminal_id=?) AND status<>'CONFIRMED' AND kind IN ('PROFILE','PHOTO') ORDER BY created_at LIMIT 100",this::map,actor,terminal);}
 @Transactional public Operation claim(UUID id,String actor,String terminal,boolean admin) {
  Operation first=byId(id,false);scope(first.cardHandle(),actor,admin);lockCard(first.cardHandle());Operation o=byId(id,true);
  if(!actor.equals(o.createdBy())||o.terminalId()!=null&&!terminal.equals(o.terminalId()))throw fail(403,"Chỉ nhân viên tạo phiếu được nhận tại quầy.");
  if(o.terminalId()==null)db.update("UPDATE card_operations SET terminal_id=? WHERE id=?",terminal,id.toString());return owned(id,actor,terminal);
 }
 @Transactional public Operation confirm(UUID id,Observation v,String actor,String terminal) {
  Operation first=owned(id,actor,terminal);lockCard(first.cardHandle());Operation o=byId(id,true);
  if(!Objects.equals(v.operationId(),id)||!o.cardHandle().equals(v.cardHandle())||!o.kind().equals(v.kind())||v.revision()==null||v.revision()!=o.expectedRevision()+1||v.photoLength()==null)throw fail(409,"Kết quả thẻ không khớp phiếu.");
  if(o.status().equals("CONFIRMED")) {
   if(o.kind().equals("PROFILE")&&(!Objects.equals(o.fullName(),v.fullName())||!Objects.equals(o.birthDate(),v.birthDate())||!Objects.equals(o.priorityCode(),v.priorityCode())))throw fail(409,"Hồ sơ đọc lại không khớp.");
   if(o.kind().equals("PHOTO")&&(v.photoLength()!=o.photoLength()||!Objects.equals(o.photoDigest(),v.photoDigest())))throw fail(409,"Ảnh đọc lại không khớp.");
   return o;
  }
  Snapshot s=snapshot(o.cardHandle());
  String name=o.kind().equals("PROFILE")?o.fullName():s.fullName();LocalDate birth=o.kind().equals("PROFILE")?o.birthDate():s.birthDate();int priority=o.kind().equals("PROFILE")?o.priorityCode():s.priorityCode();int length=o.kind().equals("PHOTO")?o.photoLength():s.photoLength();
  if(o.kind().equals("PROFILE")&&(!Objects.equals(name,v.fullName())||!Objects.equals(birth,v.birthDate())||!Objects.equals(priority,v.priorityCode())))throw fail(409,"Hồ sơ đọc lại không khớp.");
  if(v.photoLength()!=length||!Objects.equals(v.photoDigest(),o.photoDigest()))throw fail(409,"Ảnh đọc lại không khớp.");
  if(!o.status().equals("CONFIRMED")) {
   if(s.revision()!=o.expectedRevision())throw fail(409,"Snapshot đã thay đổi; cần đối chiếu.");
   db.update("UPDATE card_profiles SET revision=?,full_name=?,birth_date=?,priority_code=?,photo_length=?,observed_at=CURRENT_TIMESTAMP(6) WHERE card_handle=?",v.revision(),name,birth,priority,length,o.cardHandle());
   db.update("UPDATE card_operations SET status='CONFIRMED',confirmed_at=CURRENT_TIMESTAMP(6) WHERE id=?",id.toString());
   db.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,'CARD_OPERATION_CONFIRMED','SUCCESS')",actor);
   if(o.kind().equals("PHOTO"))photos.confirmOperation(id,o.cardHandle());
  }
  photos.deleteOperation(id);return owned(id,actor,terminal);
 }
}
