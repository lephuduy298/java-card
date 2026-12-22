package vn.transport.desktop.application;
import java.time.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.*;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.model.*;
import vn.transport.desktop.persistence.IssuanceJournal;

public final class MaintenanceService {
 private final CardClient card;private final BackendClient backend;private final IssuanceJournal journal;
 public MaintenanceService(CardClient c,BackendClient b,IssuanceJournal j) {card=c;backend=b;journal=j;}
 public record Readback(Profile profile,CardMetadata metadata,byte[] photo) { }
 public record PinChangeContext(String cardHandle,int revision) { }
 public PinChangeContext verifyPinForChange(char[] secret) throws Exception {
  try {
   pin(secret);var identity=card.identity();var metadata=card.metadata();card.verifyPin(secret.clone());
   return new PinChangeContext(identity.cardHandle(),metadata.revision());
  }finally {Arrays.fill(secret,'\0');try{card.endSession();}catch(CardError ignored){}}
 }
 public CardOperation changePin(PinChangeContext verified,char[] oldPin,char[] newPin) throws Exception {
  try {
   if(verified==null)throw new IllegalStateException("Xác thực PIN cũ trước khi đổi PIN.");
   validatePinChange(oldPin,newPin);
   if(!verified.cardHandle().equals(card.identity().cardHandle())||verified.revision()!=card.metadata().revision())throw new IllegalStateException("Thẻ hoặc hồ sơ đã đổi. Xác thực lại PIN cũ.");
   return submit("PIN",null,null,0,oldPin,newPin,null,null);
  }finally {Arrays.fill(oldPin,'\0');Arrays.fill(newPin,'\0');}
 }
 public static void pin(char[] p) {if(p.length!=6)throw new IllegalArgumentException("PIN phải có 6 chữ số.");for(char c:p)if(c<'0'||c>'9')throw new IllegalArgumentException("PIN phải có 6 chữ số.");}
 public static void validatePinChange(char[] oldPin,char[] newPin){pin(oldPin);pin(newPin);if(Arrays.equals(oldPin,newPin))throw new IllegalArgumentException("PIN mới phải khác PIN cũ.");}
 public static String hash(byte[] b) throws Exception {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 private void owner(IssuanceJournal.Pending p)throws Exception {
  if(!p.digest().startsWith("MAINT:")||!p.actor().equals(backend.actor())||!p.server().equals(backend.base()))throw new IllegalStateException("Có phiếu khác. Dùng đúng chức năng, nhân viên và backend để đối chiếu.");
  if(p.terminalId()==null){var original=backend.operation(p.requestId());journal.bindLegacyTerminal(p.requestId(),original.terminalId());}journal.requireTerminal(backend.terminalId());
 }
 private void identity(CardOperation o) throws Exception {if(!card.identity().cardHandle().equals(o.cardHandle()))throw new IllegalStateException("Không phải thẻ của phiếu. Không gửi PIN.");}
 public Readback read(char[] secret) throws Exception {
  try {pin(secret);card.metadata();card.verifyPin(secret.clone());return new Readback(card.readProfile(),card.metadata(),card.readPhoto());}
  finally {Arrays.fill(secret,'\0');try{card.endSession();}catch(CardError ignored){}}
 }
 public CardOperation submit(String kind,String name,LocalDate birth,int priority,char[] oldPin,char[] newPin,byte[] photo,UUID webId) throws Exception {
  byte[] downloaded=null;
  try {
   pin(oldPin);if(kind.equals("PIN"))validatePinChange(oldPin,newPin);
   if(kind.equals("PROFILE")&&webId==null) {name=Normalizer.normalize(name.trim(),Normalizer.Form.NFC);if(name.isBlank()||name.getBytes(StandardCharsets.UTF_8).length>120||name.codePoints().anyMatch(Character::isISOControl)||birth==null||birth.isBefore(LocalDate.of(1900,1,1))||birth.isAfter(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")))||priority<0||priority>3)throw new IllegalArgumentException("Kiểm tra tên, ngày sinh và đối tượng.");}
   if(webId==null&&kind.equals("PHOTO")&&(photo==null||photo.length<1||photo.length>2048))throw new IllegalArgumentException("Chọn ảnh trước khi ghi.");
   var id=card.identity();var metadata=card.metadata();var pending=journal.pending();CardOperation operation;
   if(webId!=null) {
    if(pending==null)pending=journal.start(webId,"MAINT:WEB:"+webId,backend.base(),backend.actor(),backend.terminalId());
    owner(pending);if(!pending.requestId().equals(webId)||pending.state().equals("WRITE_STARTED"))throw new IllegalStateException("Có thao tác chưa rõ kết quả. Dùng Đối chiếu cập nhật.");
    operation=backend.claimOperation(webId);
    if(!Set.of("PROFILE","PHOTO").contains(operation.kind()))throw new IllegalArgumentException("Phiếu web phải là hồ sơ hoặc ảnh.");
    if(operation.kind().equals("PHOTO")&&!operation.status().equals("CONFIRMED")) {
     downloaded=backend.operationPhoto(operation.id());photo=downloaded;
     if(photo.length!=operation.photoLength()||!hash(photo).equals(operation.photoDigest()))throw new IllegalStateException("Ảnh tạm không khớp phiếu; không ghi thẻ.");
    }
   } else {
    String digest="MAINT:"+hash((id.cardHandle()+"\n"+kind+"\n"+(kind.equals("PROFILE")?name+"\n"+birth+"\n"+priority:kind.equals("PHOTO")?hash(photo):"PIN_CHANGE")).getBytes(StandardCharsets.UTF_8));
    if(pending==null)pending=journal.start(UUID.randomUUID(),digest,backend.base(),backend.actor(),backend.terminalId());
    owner(pending);if(!pending.digest().equals(digest)||pending.state().equals("WRITE_STARTED"))throw new IllegalStateException("Có thao tác khác hoặc kết quả chưa rõ. Dùng Đối chiếu cập nhật.");
    Map<String,Object> request=new HashMap<>();request.put("id",pending.requestId());request.put("cardHandle",id.cardHandle());request.put("kind",kind);request.put("expectedRevision",metadata.revision());
    if(kind.equals("PROFILE")){request.put("fullName",name);request.put("birthDate",birth);request.put("priorityCode",priority);}
    if(kind.equals("PHOTO")){request.put("photoLength",photo.length);request.put("photoDigest",hash(photo));}
    operation=kind.equals("PHOTO")?backend.reservePhoto(pending.requestId(),id.cardHandle(),metadata.revision(),photo):backend.reserveOperation(request);
   }
   if(operation.status().equals("CONFIRMED")) {journal.complete(pending.requestId());return operation;}
   journal.state(pending.requestId(),"RESERVED");identity(operation);
   if(metadata.revision()!=operation.expectedRevision())throw new IllegalStateException("Phiên bản thẻ khác phiếu. Cần đối chiếu.");
   card.verifyPin(oldPin.clone());journal.state(pending.requestId(),"WRITE_STARTED");
   switch(operation.kind()) {
    case "PROFILE" -> card.updateProfile(operation.id(),operation.expectedRevision(),operation.fullName(),operation.birthDate(),operation.priorityCode());
    case "PHOTO" -> card.writePhoto(operation.id(),operation.expectedRevision(),photo);
    case "PIN" -> card.changePin(operation.id(),operation.expectedRevision(),newPin.clone());
    default -> throw new IllegalArgumentException("Nghiệp vụ không hỗ trợ.");
   }
   return confirm(operation,oldPin);
  }catch(BackendClient.Failure ex) {
   var pending=journal.pending();
   if(pending!=null&&pending.digest().startsWith("MAINT:")&&pending.server().equals(backend.base())&&pending.actor().equals(backend.actor())&&Set.of(400,403,404,409).contains(ex.status()))journal.cancelPreparing(pending.requestId());
   throw ex;
  }finally {Arrays.fill(oldPin,'\0');Arrays.fill(newPin,'\0');if(downloaded!=null)Arrays.fill(downloaded,(byte)0);try{card.endSession();}catch(CardError ignored){}}
 }
 public CardOperation recover(char[] secret) throws Exception {
  try {
   var p=journal.pending();if(p==null)throw new IllegalStateException("Không có phiếu chờ.");owner(p);
   CardOperation o=p.digest().startsWith("MAINT:WEB:")?backend.claimOperation(p.requestId()):backend.operation(p.requestId());
   identity(o);
   if(o.status().equals("CONFIRMED")){journal.complete(p.requestId());return o;}
   var receipt=card.receipt();
   if(!receipt.operationId().equals(o.id()))throw new IllegalStateException(p.state().equals("WRITE_STARTED")?"Chưa có kết quả commit của phiếu trên thẻ. Giữ journal; không tự ghi lại. Ảnh dở dang/hủy cần đối chiếu thủ công.":"Chưa ghi thẻ. Nhập lại cùng nội dung và bấm thao tác ban đầu để tiếp tục.");
   return confirm(o,secret);
  }finally {Arrays.fill(secret,'\0');try{card.endSession();}catch(CardError ignored){}}
 }
 private CardOperation confirm(CardOperation o,char[] secret) throws Exception {
  identity(o);var r=card.receipt();var m=card.metadata();int kind=o.kind().equals("PROFILE")?1:o.kind().equals("PHOTO")?2:3;
  if(!r.operationId().equals(o.id())||r.kind()!=kind||r.revision()!=o.expectedRevision()+1||m.revision()!=r.revision())throw new IllegalStateException("Kết quả không khớp phiếu. Không xác nhận.");
  Map<String,Object> observed=new HashMap<>();observed.put("operationId",o.id());observed.put("cardHandle",o.cardHandle());observed.put("kind",o.kind());observed.put("revision",r.revision());observed.put("photoLength",m.photoLength());
  if(!o.kind().equals("PIN")) {
   pin(secret);card.verifyPin(secret.clone());
   if(o.kind().equals("PROFILE")){var p=card.readProfile();if(!p.name().equals(o.fullName())||!p.birthDate().equals(o.birthDate())||p.priorityCode()!=o.priorityCode())throw new IllegalStateException("Hồ sơ đọc lại không khớp.");observed.put("fullName",p.name());observed.put("birthDate",p.birthDate());observed.put("priorityCode",p.priorityCode());}
   else {String digest=hash(card.readPhoto());if(!digest.equals(o.photoDigest()))throw new IllegalStateException("Ảnh đọc lại không khớp.");observed.put("photoDigest",digest);}
  }
  CardOperation ack=backend.confirmOperation(o.id(),observed);if(!ack.status().equals("CONFIRMED"))throw new IllegalStateException("Chưa có ACK xác nhận.");journal.complete(o.id());return ack;
 }
}
