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
    @org.springframework.beans.factory.annotation.Autowired
    private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();

 private final RequestPhotoStore photos;
 @org.springframework.beans.factory.annotation.Autowired private org.springframework.beans.factory.ObjectProvider<vn.transport.backend.identity.PhoneChanges> phoneChanges;
 public MaintenanceService(JdbcTemplate db,RequestPhotoStore photos) {this.db=db;this.photos=photos;}
 public record Snapshot(String cardHandle,int revision,String fullName,LocalDate birthDate,int priorityCode,int photoLength,Instant observedAt,String phoneNumber) {
  public Snapshot(String cardHandle,int revision,String fullName,LocalDate birthDate,int priorityCode,int photoLength,Instant observedAt){this(cardHandle,revision,fullName,birthDate,priorityCode,photoLength,observedAt,null);}
 }
 public record Operation(UUID id,String cardHandle,String kind,int expectedRevision,String fullName,LocalDate birthDate,Integer priorityCode,int photoLength,String photoDigest,String createdBy,String terminalId,String status,Instant createdAt,Instant confirmedAt,String authorizationMode,String phoneNumber) {
  public Operation(UUID id,String cardHandle,String kind,int expectedRevision,String fullName,LocalDate birthDate,Integer priorityCode,int photoLength,String photoDigest,String createdBy,String terminalId,String status,Instant createdAt,Instant confirmedAt,String authorizationMode){this(id,cardHandle,kind,expectedRevision,fullName,birthDate,priorityCode,photoLength,photoDigest,createdBy,terminalId,status,createdAt,confirmedAt,authorizationMode,null);}
 }
 public record Request(UUID id,String cardHandle,String kind,Integer expectedRevision,String fullName,LocalDate birthDate,Integer priorityCode,Integer photoLength,String photoDigest,String phoneNumber) {
  public Request(UUID id,String cardHandle,String kind,Integer expectedRevision,String fullName,LocalDate birthDate,Integer priorityCode,Integer photoLength,String photoDigest){this(id,cardHandle,kind,expectedRevision,fullName,birthDate,priorityCode,photoLength,photoDigest,null);}
 }
 public record Observation(UUID operationId,String cardHandle,String kind,Integer revision,Integer photoLength,String fullName,LocalDate birthDate,Integer priorityCode,String photoDigest,String phoneNumber) {
  public Observation(UUID operationId,String cardHandle,String kind,Integer revision,Integer photoLength,String fullName,LocalDate birthDate,Integer priorityCode,String photoDigest){this(operationId,cardHandle,kind,revision,photoLength,fullName,birthDate,priorityCode,photoDigest,null);}
 }
 private IssuanceFailure fail(int status,String message) { return new IssuanceFailure(status,"MAINTENANCE_REJECTED",message); }
 private Operation map(ResultSet r,int row) throws java.sql.SQLException {
  String id=r.getString("id");var d=storage.date(r,"card_operations",id,"birth_date");var c=r.getTimestamp("confirmed_at");
  return new Operation(UUID.fromString(r.getString("id")),r.getString("card_handle"),r.getString("kind"),r.getInt("expected_revision"),storage.text(r,"card_operations",id,"full_name"),d,storage.integer(r,"card_operations",id,"priority_code"),r.getInt("photo_length"),r.getString("photo_digest"),r.getString("created_by"),r.getString("terminal_id"),r.getString("status"),r.getTimestamp("created_at").toInstant(),c==null?null:c.toInstant(),r.getString("authorization_mode"),storage.text(r,"card_operations",id,"phone_number"));
 }
 public void scope(String handle,String actor,boolean admin) {
  var rows=db.queryForList("SELECT created_by,status FROM card_issuances WHERE card_handle=?",handle);
  if(rows.isEmpty()) throw fail(404,"Không tìm thấy thẻ.");
  if(!admin&&!actor.equals(rows.getFirst().get("created_by"))) throw fail(403,"Thẻ không thuộc phạm vi nhân viên này.");
  if(!"CONFIRMED".equals(rows.getFirst().get("status"))) throw fail(409,"Thẻ chưa được xác nhận phát hành.");
 }
 public Snapshot snapshot(String handle) {return snapshot(handle,true);}
 public Snapshot readSnapshot(String handle) {return snapshot(handle,false);}
 private Snapshot snapshot(String handle,boolean lock) {
  var rows=db.query("SELECT * FROM card_profiles WHERE card_handle=?"+(lock?" FOR UPDATE":""),(r,n)->new Snapshot(handle,r.getInt("revision"),storage.text(r,"card_profiles",handle,"full_name"),storage.date(r,"card_profiles",handle,"birth_date"),storage.integer(r,"card_profiles",handle,"priority_code"),r.getInt("photo_length"),r.getTimestamp("observed_at").toInstant(),storage.text(r,"card_profiles",handle,"phone_number")),handle);
  if(rows.isEmpty()) throw fail(409,"Chưa có snapshot thẻ đã xác nhận.");return rows.getFirst();
 }
 private Operation byId(UUID id,boolean lock) {
  var rows=db.query("SELECT * FROM card_operations WHERE id=?"+(lock?" FOR UPDATE":""),this::map,id.toString());
  if(rows.isEmpty()) throw fail(404,"Không tìm thấy phiếu cập nhật.");return rows.getFirst();
 }
 public Operation owned(UUID id,String actor,String terminal) {
  var access=storage.enabled()?db.queryForList("SELECT created_by,terminal_id FROM card_operations WHERE id=?",id.toString()):java.util.List.<java.util.Map<String,Object>>of();
  if(!access.isEmpty()&&(!actor.equals(access.getFirst().get("created_by"))||!Objects.equals(terminal,access.getFirst().get("terminal_id"))))throw fail(403,"Phiếu không thuộc nhân viên/thiết bị này.");
  Operation o=byId(id,false);
  if(!o.createdBy().equals(actor)||!Objects.equals(o.terminalId(),terminal)) throw fail(403,"Phiếu không thuộc nhân viên/thiết bị này.");return o;
 }
 public List<Operation> list(String handle) { return db.query("SELECT * FROM card_operations WHERE card_handle=? ORDER BY created_at DESC LIMIT 100",this::map,handle); }
 private void lockCard(String h) { db.queryForObject("SELECT revision FROM card_profiles WHERE card_handle=? FOR UPDATE",Integer.class,h); }
 @Transactional public Operation reserve(Request r,String actor,String terminal,boolean admin,boolean browser) {
  return reserve(r,actor,terminal,admin,browser,false);
 }
 @Transactional public Operation reserveCounter(Request r,String actor,String terminal,boolean admin){return reserve(r,actor,terminal,admin,true,true);}
 private Operation reserve(Request r,String actor,String terminal,boolean admin,boolean browser,boolean counter) {
  if(r.id()==null||r.id().equals(new UUID(0,0))||r.cardHandle()==null||!r.cardHandle().matches("[a-f0-9]{32}")||r.expectedRevision()==null||r.expectedRevision()<1||r.expectedRevision()>=32767||!(counter?Set.of("PROFILE","PHOTO","RESET_PIN","UNLOCK_PIN"):Set.of("PROFILE","PHOTO","PIN")).contains(Objects.toString(r.kind(),""))) throw fail(400,"Phiếu không hợp lệ.");
  if(browser&&!counter&&!Set.of("PROFILE","PHOTO").contains(r.kind())) throw fail(400,"Web chỉ tạo phiếu sửa hồ sơ.");
  String name=null;LocalDate birth=null;Integer priority=null;int length=0;String digest=null;
  if(r.kind().equals("PROFILE")) {name=IssuanceService.name(r.fullName());birth=r.birthDate();priority=r.priorityCode();if(priority==null)throw fail(400,"Thiếu đối tượng.");IssuanceService.validate(birth,priority);}
  else if(r.fullName()!=null||r.birthDate()!=null||r.priorityCode()!=null) throw fail(400,"Phiếu này không nhận hồ sơ.");
  if(r.kind().equals("PHOTO")) {length=r.photoLength()==null?0:r.photoLength();digest=r.photoDigest();if(length<1||length>2048||digest==null||!digest.matches("[a-f0-9]{64}"))throw fail(400,"Ảnh tối đa 2048 byte, cần SHA-256.");}
  else if((r.photoLength()!=null&&r.photoLength()!=0)||r.photoDigest()!=null)throw fail(400,"Phiếu không nhận thông tin ảnh.");
  scope(r.cardHandle(),actor,admin);lockCard(r.cardHandle());
  if(counter&&Set.of("RESET_PIN","UNLOCK_PIN").contains(r.kind())&&!admin)throw fail(403,"Chỉ ADMIN được mở khóa thẻ.");
  var profile=snapshot(r.cardHandle());
  String phone=r.kind().equals("PROFILE")?(r.phoneNumber()==null?profile.phoneNumber():vn.transport.backend.identity.PhoneNumbers.optional(r.phoneNumber())):null;
  var changing=db.queryForList("SELECT id FROM account_phone_changes WHERE card_handle=? AND status='PENDING'",String.class,r.cardHandle());
  if(!changing.isEmpty()&&!r.id().toString().equals(changing.getFirst()))throw fail(409,"Thẻ đang đổi số điện thoại. Đối chiếu trước.");
  if(r.kind().equals("PROFILE")&&!Objects.equals(profile.phoneNumber(),phone)&&(changing.isEmpty()||db.queryForObject("SELECT COUNT(*) FROM account_phone_changes WHERE id=? AND "+(storage.enabled()?"new_phone_lookup":"new_phone")+"=?",Integer.class,r.id().toString(),storage.lookup("phone",phone))!=1||!admin||!browser))throw fail(403,"Dùng chức năng Đổi số điện thoại trên web.");
  CardAttempts.requireNew(db,"card-operations",r.id());
  if(counter){if(db.queryForObject("SELECT credit_key_version FROM card_issuances WHERE card_handle=?",Integer.class,r.cardHandle())!=1)throw fail(409,"Thẻ chưa được cấp quyền quản trị của quầy.");}
  else if(!r.kind().equals("PIN"))CardPinPolicy.requireChanged(db,r.cardHandle());
  if(storage.enabled()){
   var access=db.queryForList("SELECT card_handle,created_by,terminal_id FROM card_operations WHERE id=? FOR UPDATE",r.id().toString());
   if(!access.isEmpty()){
    var previous=access.getFirst();
    if(!actor.equals(previous.get("created_by"))||(!browser||terminal!=null)&&!Objects.equals(terminal,previous.get("terminal_id")))throw fail(403,"Phiếu thuộc nhân viên/thiết bị khác.");
    if(!r.cardHandle().equals(previous.get("card_handle")))throw fail(409,"Mã thao tác đã gắn với nội dung khác.");
   }
  }
  var old=db.query("SELECT * FROM card_operations WHERE id=? FOR UPDATE",this::map,r.id().toString());
  if(!old.isEmpty()) {
   Operation o=old.getFirst();
   if(!Objects.equals(o.authorizationMode(),counter?"COUNTER":"PIN"))throw fail(409,"Không được đổi phương thức xác thực của giao dịch.");
   if(o.status().equals("FAILED"))throw fail(409,"Lần cập nhật này đã kết thúc.");
   if(!o.createdBy().equals(actor)||(!browser||terminal!=null)&&!Objects.equals(o.terminalId(),terminal))throw fail(403,"Phiếu thuộc nhân viên/thiết bị khác.");
   if(!o.cardHandle().equals(r.cardHandle())||!o.kind().equals(r.kind())||o.expectedRevision()!=r.expectedRevision()||!Objects.equals(o.fullName(),name)||!Objects.equals(o.birthDate(),birth)||!Objects.equals(o.priorityCode(),priority)||o.photoLength()!=length||!Objects.equals(o.photoDigest(),digest)||!Objects.equals(o.phoneNumber(),phone))throw fail(409,"Mã thao tác đã gắn với nội dung khác.");return o;
  }
  vn.transport.backend.travel.TravelService.activeAndNoTravel(db,r.cardHandle(),counter&&admin&&Set.of("RESET_PIN","UNLOCK_PIN").contains(r.kind()));
  Snapshot current=snapshot(r.cardHandle());
  if(current.revision()!=r.expectedRevision())throw fail(409,"Phiên bản đã thay đổi; làm mới và đối chiếu.");
  if(!browser&&r.kind().equals("PROFILE")&&priority.intValue()!=current.priorityCode())throw fail(403,"Không được thay đổi đối tượng tại quầy dịch vụ.");
  if(db.queryForObject("SELECT COUNT(*) FROM card_operations WHERE card_handle=? AND status NOT IN ('CONFIRMED','FAILED') FOR UPDATE",Long.class,r.cardHandle())!=0)throw fail(409,"Thẻ đang có phiếu chờ. Cần hoàn tất phiếu trước.");
  if(!db.queryForList("SELECT id FROM top_up_intents WHERE card_handle=? AND status IN ('PENDING','UNKNOWN') FOR UPDATE",String.class,r.cardHandle()).isEmpty())throw fail(409,"Thẻ đang có giao dịch tiền chưa đối chiếu.");
  db.update("INSERT INTO card_operations(id,card_handle,kind,expected_revision,full_name,birth_date,priority_code,photo_length,photo_digest,created_by,terminal_id,authorization_mode,phone_number) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)",r.id().toString(),r.cardHandle(),r.kind(),r.expectedRevision(),storage.write("card_operations",r.id().toString(),"full_name",name),storage.write("card_operations",r.id().toString(),"birth_date",birth),storage.write("card_operations",r.id().toString(),"priority_code",priority),length,digest,actor,terminal,counter?"COUNTER":"PIN",storage.write("card_operations",r.id().toString(),"phone_number",phone));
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
  return preparePhoto(r,actor,admin,false);
 }
 @Transactional public Operation prepareCounterPhoto(PhotoRequest r,String actor,boolean admin){return preparePhoto(r,actor,admin,true);}
 private Operation preparePhoto(PhotoRequest r,String actor,boolean admin,boolean counter) {
  var p=photos.prepare(r.photoBase64());
  var o=reserve(new Request(r.id(),r.cardHandle(),"PHOTO",r.expectedRevision(),null,null,null,p.content().length,p.digest()),actor,null,admin,true,counter);
  if(!o.status().equals("CONFIRMED")) {
   Integer count=db.queryForObject("SELECT COUNT(*) FROM operation_request_photos WHERE operation_id=?",Integer.class,o.id().toString());
   if(count==0)photos.saveOperation(o.id(),p.content());
  }return o;
 }
 public byte[] requestPhoto(UUID id,String actor,String terminal) {
  var o=owned(id,actor,terminal);if(!o.kind().equals("PHOTO")||o.status().equals("CONFIRMED"))throw fail(409,"Phiếu không còn ảnh chờ thực hiện.");return photos.operation(id);
 }
 public List<Operation> queue(String actor,String terminal) {return db.query("SELECT * FROM card_operations WHERE created_by=? AND (terminal_id IS NULL OR terminal_id=?) AND status NOT IN ('CONFIRMED','FAILED') AND kind IN ('PROFILE','PHOTO') ORDER BY created_at LIMIT 100",this::map,actor,terminal);}
 @Transactional public Operation claim(UUID id,String actor,String terminal,boolean admin) {
  if(storage.enabled()){
   var access=db.queryForList("SELECT card_handle,created_by,terminal_id FROM card_operations WHERE id=?",id.toString());
   if(access.isEmpty())throw fail(404,"Không tìm thấy phiếu cập nhật.");
   var row=access.getFirst();scope((String)row.get("card_handle"),actor,admin);
   if(!actor.equals(row.get("created_by"))||row.get("terminal_id")!=null&&!terminal.equals(row.get("terminal_id")))throw fail(403,"Chỉ nhân viên tạo phiếu được nhận tại quầy.");
  }
  Operation first=byId(id,false);scope(first.cardHandle(),actor,admin);lockCard(first.cardHandle());Operation o=byId(id,true);
  if(o.status().equals("FAILED"))throw fail(409,"Lần cập nhật này đã kết thúc.");
  if(!actor.equals(o.createdBy())||o.terminalId()!=null&&!terminal.equals(o.terminalId()))throw fail(403,"Chỉ nhân viên tạo phiếu được nhận tại quầy.");
  if(o.terminalId()==null)db.update("UPDATE card_operations SET terminal_id=? WHERE id=?",terminal,id.toString());return owned(id,actor,terminal);
 }
 @Transactional public Operation confirm(UUID id,Observation v,String actor,String terminal) {
  return confirm(id,v,actor,terminal,false);
 }
 @Transactional public Operation confirmCounter(UUID id,Observation v,String actor,String terminal){return confirm(id,v,actor,terminal,true);}
 private Operation confirm(UUID id,Observation v,String actor,String terminal,boolean counter) {
  Operation first=owned(id,actor,terminal);lockCard(first.cardHandle());Operation o=byId(id,true);
  if(!Objects.equals(o.authorizationMode(),counter?"COUNTER":"PIN"))throw fail(409,"Giao dịch cần biên nhận thẻ được xác thực đúng phương thức.");
  if(o.status().equals("FAILED"))throw fail(409,"Lần cập nhật này đã kết thúc.");
  if(!Objects.equals(v.operationId(),id)||!o.cardHandle().equals(v.cardHandle())||!o.kind().equals(v.kind())||v.revision()==null||v.revision()!=o.expectedRevision()+1||v.photoLength()==null)throw fail(409,"Kết quả thẻ không khớp phiếu.");
  if(o.status().equals("CONFIRMED")) {
   if(o.kind().equals("PROFILE")&&(!Objects.equals(o.fullName(),v.fullName())||!Objects.equals(o.birthDate(),v.birthDate())||!Objects.equals(o.priorityCode(),v.priorityCode())||!Objects.equals(o.phoneNumber(),v.phoneNumber())))throw fail(409,"Hồ sơ đọc lại không khớp.");
   if(o.kind().equals("PHOTO")&&(v.photoLength()!=o.photoLength()||!Objects.equals(o.photoDigest(),v.photoDigest())))throw fail(409,"Ảnh đọc lại không khớp.");
   return o;
  }
  Snapshot s=snapshot(o.cardHandle());
  String name=o.kind().equals("PROFILE")?o.fullName():s.fullName();LocalDate birth=o.kind().equals("PROFILE")?o.birthDate():s.birthDate();int priority=o.kind().equals("PROFILE")?o.priorityCode():s.priorityCode();int length=o.kind().equals("PHOTO")?o.photoLength():s.photoLength();
  if(o.kind().equals("PROFILE")&&(!Objects.equals(name,v.fullName())||!Objects.equals(birth,v.birthDate())||!Objects.equals(priority,v.priorityCode())||!Objects.equals(o.phoneNumber(),v.phoneNumber())))throw fail(409,"Hồ sơ đọc lại không khớp.");
  if(v.photoLength()!=length||!Objects.equals(v.photoDigest(),o.photoDigest()))throw fail(409,"Ảnh đọc lại không khớp.");
  if(!o.status().equals("CONFIRMED")) {
   if(s.revision()!=o.expectedRevision())throw fail(409,"Snapshot đã thay đổi; cần đối chiếu.");
   db.update("UPDATE card_profiles SET revision=?,full_name=?,birth_date=?,priority_code=?,photo_length=?,phone_number=?,observed_at=CURRENT_TIMESTAMP(6) WHERE card_handle=?",v.revision(),storage.write("card_profiles",o.cardHandle(),"full_name",name),storage.write("card_profiles",o.cardHandle(),"birth_date",birth),storage.write("card_profiles",o.cardHandle(),"priority_code",priority),length,storage.write("card_profiles",o.cardHandle(),"phone_number",o.kind().equals("PROFILE")?o.phoneNumber():s.phoneNumber()),o.cardHandle());
   if(storage.enabled())db.update("UPDATE card_profiles SET phone_lookup=? WHERE card_handle=?",storage.lookup("phone",o.kind().equals("PROFILE")?o.phoneNumber():s.phoneNumber()),o.cardHandle());
   db.update("UPDATE card_operations SET status='CONFIRMED',confirmed_at=CURRENT_TIMESTAMP(6) WHERE id=?",id.toString());
   if(o.kind().equals("PIN"))db.update("UPDATE card_issuances SET pin_change_required=FALSE WHERE card_handle=?",o.cardHandle());
   if(o.kind().equals("RESET_PIN"))db.update("UPDATE card_issuances SET pin_change_required=TRUE WHERE card_handle=?",o.cardHandle());
   if(counter&&Set.of("RESET_PIN","UNLOCK_PIN").contains(o.kind()))db.update("DELETE FROM card_pin_status WHERE card_handle=?",o.cardHandle());
   db.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,'CARD_OPERATION_CONFIRMED','SUCCESS')",actor);
   if(o.kind().equals("PROFILE"))phoneChanges.getObject().confirmed(o);
   if(o.kind().equals("PHOTO"))photos.confirmOperation(id,o.cardHandle());
  }
  photos.deleteOperation(id);return owned(id,actor,terminal);
 }
}
