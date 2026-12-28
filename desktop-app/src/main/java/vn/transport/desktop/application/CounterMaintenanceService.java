package vn.transport.desktop.application;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Exact, backend-authorized admin operations; unknown writes are recovered from proof, never replayed. */
public final class CounterMaintenanceService {
 private final CardClient card;private final BackendClient api;private final IssuanceJournal journal;
 public CounterMaintenanceService(CardClient card,BackendClient api,IssuanceJournal journal){this.card=card;this.api=api;this.journal=journal;}
 private void same(CardOperation o,UUID id,String handle,String kind){if(!o.id().equals(id)||!o.cardHandle().equals(handle)||!o.kind().equals(kind)||!api.terminalId().equals(o.terminalId()))throw new IllegalStateException("Thao tác không khớp thẻ, chức năng hoặc quầy.");}
 private CardOperation settle(CardOperation o,String proof)throws Exception{
  byte[] raw=HexFormat.of().parseHex(proof);if(raw.length!=127)throw new IllegalStateException("Biên nhận không hợp lệ.");var b=ByteBuffer.wrap(raw);b.position(22);
  if(!o.id().equals(new UUID(b.getLong(),b.getLong()))||(b.getShort()&65535)!=o.expectedRevision()||!o.cardHandle().equals(HexFormat.of().formatHex(Arrays.copyOfRange(raw,6,22)))||((raw[106]&255)*256+(raw[107]&255))!=o.expectedRevision()+1)throw new IllegalStateException("Biên nhận không khớp thao tác. Giữ nhật ký để đối chiếu.");
  journal.saveMaintenanceProof(o.id(),proof);var ack=api.confirmCounterMaintenance(o.id(),proof);same(ack,o.id(),o.cardHandle(),o.kind());if(!ack.status().equals("CONFIRMED"))throw new IllegalStateException("Chưa nhận xác nhận từ máy chủ.");journal.complete(o.id());return ack;
 }
 public CardOperation execute(UUID id,String handle,String kind,boolean recover)throws Exception{
  if(!Set.of("PROFILE","PHOTO","RESET_PIN","UNLOCK_PIN").contains(kind))throw new IllegalArgumentException("Nghiệp vụ không hỗ trợ.");
  byte[] photo=null;
  try{
   FailedCardAttempt.discardPrevious(card,api,journal);
   var pending=journal.pending();if(pending!=null&&(!pending.requestId().equals(id)||!pending.digest().equals("COUNTER_MAINT:"+id)||!pending.actor().equals(api.actor())||!pending.server().equals(api.base())))throw new IllegalStateException("Có thao tác khác đang chờ. Đối chiếu đúng giao dịch trước.");
   journal.requireTerminal(api.terminalId());CardOperation operation=null;
   try{operation=Set.of("RESET_PIN","UNLOCK_PIN").contains(kind)?api.operation(id):api.claimOperation(id);}catch(BackendClient.Failure e){if(!Set.of("RESET_PIN","UNLOCK_PIN").contains(kind)||e.status()!=404)throw e;}
   if(operation!=null){same(operation,id,handle,kind);if(operation.status().equals("CONFIRMED")){if(pending!=null)journal.complete(id);return operation;}}
   if(pending!=null){String proof=journal.maintenanceProof(id);if(proof!=null){if(operation==null)throw new IllegalStateException("Thiếu thao tác gốc trên máy chủ.");return settle(operation,proof);}}
   if(recover&&pending==null)throw new IllegalStateException("Thiếu nhật ký gốc. Không tự gửi lại lệnh quản trị.");
   if(!handle.equals(card.identity().cardHandle()))throw new IllegalStateException("Không đúng thẻ cần cập nhật.");
   if(pending!=null&&pending.state().equals("WRITE_STARTED")){if(operation==null)throw new IllegalStateException("Thiếu thao tác gốc.");return settle(operation,card.latestMaintenanceProof());}
   if(operation!=null&&operation.phoneNumber()!=null&&!card.supportsPhone())throw new IllegalStateException("Thẻ chưa hỗ trợ SĐT. Cần nâng cấp riêng.");card.requireCounterMaintenance();if(kind.equals("UNLOCK_PIN"))card.requireCounterUnlock();var context=card.maintenanceContext();
   if(operation==null){
    if(pending==null)pending=journal.start(id,"COUNTER_MAINT:"+id,api.base(),api.actor(),api.terminalId());
    operation=kind.equals("UNLOCK_PIN")?api.reserveCounterUnlock(id,handle,context.revision()):api.reserveCounterReset(id,handle,context.revision());same(operation,id,handle,kind);
   }
   if(context.revision()!=operation.expectedRevision())throw new IllegalStateException("Phiên bản thẻ đã đổi. Giữ yêu cầu để đối chiếu.");
   if(pending==null)pending=journal.start(id,"COUNTER_MAINT:"+id,api.base(),api.actor(),api.terminalId());
   if(kind.equals("PHOTO")){photo=api.operationPhoto(id);if(photo.length!=operation.photoLength()||!MaintenanceService.hash(photo).equals(operation.photoDigest()))throw new IllegalStateException("Ảnh không khớp nội dung đã duyệt.");}
   if(pending.state().equals("PREPARING"))journal.state(id,"RESERVED");
   String authorization=api.authorizeMaintenance(id,context.contextHex());card.authorizeMaintenance(authorization);journal.state(id,"WRITE_REQUESTED");api.beginCardWrite("card-operations",id);journal.state(id,"WRITE_STARTED");
   String proof;
   if(kind.equals("PROFILE")){byte[] name=operation.fullName().getBytes(StandardCharsets.UTF_8);byte[] data=ByteBuffer.allocate(name.length+6+(operation.phoneNumber()==null?0:11)).put((byte)name.length).put(name).putShort((short)operation.birthDate().getYear()).put((byte)operation.birthDate().getMonthValue()).put((byte)operation.birthDate().getDayOfMonth()).put((byte)operation.priorityCode().intValue()).array();if(operation.phoneNumber()!=null){var extra=ByteBuffer.wrap(data);extra.position(name.length+6);extra.put((byte)10).put(operation.phoneNumber().getBytes(StandardCharsets.US_ASCII));}proof=card.counterUpdateProfile(data);}
   else proof=kind.equals("PHOTO")?card.counterWritePhoto(photo):kind.equals("UNLOCK_PIN")?card.counterUnlockPin():card.counterResetPin();
   return settle(operation,proof);
  }catch(Exception error){FailedCardAttempt.discard(card,api,journal,"card-operations",id);throw error;}
  finally{if(photo!=null)Arrays.fill(photo,(byte)0);try{card.endSession();}catch(Exception ignored){}}
 }
}
