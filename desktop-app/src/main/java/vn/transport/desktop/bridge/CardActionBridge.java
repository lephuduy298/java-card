package vn.transport.desktop.bridge;

import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Scoped web requests reuse the counter services and their durable write journal. */
final class CardActionBridge {
 record Request(UUID requestId,String grant,String reader,String cardHandle,String mode,UUID previewId,char[] pin,char[] newPin){Request{if(pin==null)pin=new char[0];if(newPin==null)newPin=new char[0];}}
 record Preview(String actor,String handle,TravelService.Readback card,Instant expires,LocalDate day,boolean counterAuthorized){}
 static final class Failure extends Exception {final boolean safeToSubmit;Failure(String message,boolean safe){super(message);safeToSubmit=safe;}}
 private final CardClient card;private final String backend;private final BackendClient.TerminalCredential credential;private final Path journalFile;
 private final Map<UUID,Preview> previews=new ConcurrentHashMap<>();
 CardActionBridge(CardClient card,String backend,BackendClient.TerminalCredential credential,Path journalFile){this.card=card;this.backend=backend;this.credential=credential;this.journalFile=journalFile;}
 static void validate(Request r){
  if(r.requestId()==null||r.requestId().equals(new UUID(0,0))||r.grant()==null||!r.grant().matches("[a-f0-9]{64}")||r.cardHandle()==null||!r.cardHandle().matches("[a-f0-9]{32}")||r.reader()==null||r.reader().length()>256||!Set.of("PREVIEW","SUBMIT","RECOVER").contains(Objects.toString(r.mode(),""))||r.pin()==null||r.newPin()==null)throw new IllegalArgumentException("Yêu cầu thao tác thẻ không hợp lệ.");
  if(r.pin().length!=0)MaintenanceService.pin(r.pin());if(r.newPin().length!=0)MaintenanceService.pin(r.newPin());
 }
 private void connect(Request r)throws Exception {
  if(!card.readers().contains(r.reader()))throw new IllegalStateException("Chọn đúng đầu đọc đang có thẻ.");
  card.connect(r.reader());sameCard(r.cardHandle());
 }
 private void sameCard(String handle)throws Exception{if(!card.identity().cardHandle().equals(handle))throw new IllegalStateException("Không đúng thẻ đang xem; chưa gửi PIN hoặc ghi thẻ.");}
 Object execute(Request r)throws Exception {
  BackendClient api=new BackendClient(backend,credential);BackendClient.CardActionAuthorization auth;
  try{auth=api.authorizeCardAction(r.grant(),r.requestId());if(!r.cardHandle().equals(auth.cardHandle()))throw new IllegalStateException("Quyền thao tác không khớp thẻ.");}
  catch(Exception e){throw new Failure(e.getMessage(),!r.mode().equals("RECOVER"));}
  var action=auth.action();boolean preview=r.mode().equals("PREVIEW");
  if(action.kind().equals("READ_CARD")){
   if(!preview||r.pin().length!=0||r.newPin().length!=0)throw new Failure("Đọc thẻ không nhận PIN hoặc yêu cầu ghi.",true);
   try{
    connect(r);var identity=card.identity();if(!identity.cardHandle().equals(r.cardHandle()))throw new IllegalStateException("Thẻ đã thay đổi trong lúc đọc. Đặt đúng thẻ đang mở rồi đọc lại.");
    return Map.of("id",r.requestId(),"status","READ","cardHandle",identity.cardHandle(),"issuanceId",identity.issuanceId(),"message","Đã đọc đúng thẻ đang mở. Giữ thẻ trên đầu đọc đến khi hoàn tất.");
   }catch(Exception e){throw new Failure(e.getMessage(),true);}
  }
  if(preview!=action.kind().equals("READ_PASS")||!Set.of("READ_PASS","PASS","PIN","RESET_PIN","UNLOCK_PIN","PROFILE","PHOTO").contains(action.kind()))throw new Failure("Quyền không đúng chức năng.",true);
  try(var journal=new IssuanceJournal(journalFile)){
   journal.retireUnwrittenWebIssuance();
   journal.prepareFor(r.requestId(),api.base(),api.actor(),api.terminalId());
   try{
    var pending=journal.pending();
    if(pending!=null&&(!pending.requestId().equals(r.requestId())||!pending.actor().equals(api.actor())||!pending.server().equals(api.base())||!Objects.equals(pending.terminalId(),api.terminalId())))throw new IllegalStateException("Có thao tác khác đang chờ. Dùng đúng quầy và tài khoản để đối chiếu.");
    if(preview){
     connect(r);boolean counter=r.pin().length==0;var read=counter?new CounterPassService(card,api,journal).read(r.requestId(),r.cardHandle()):new TravelService(card,api,journal).read(r.pin().clone());sameCard(r.cardHandle());
     if(read.pricing()==null||!read.pricing().cardSupportsPricing())throw new IllegalStateException(TravelService.PRICING_UPGRADE_REQUIRED);
     previews.entrySet().removeIf(e->!Instant.now().isBefore(e.getValue().expires()));if(previews.size()>=256)throw new IllegalStateException("Có quá nhiều báo giá. Thử lại sau.");
     UUID id=UUID.randomUUID();var day=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));previews.put(id,new Preview(api.actor(),r.cardHandle(),read,Instant.now().plusSeconds(300),day,counter));
     return Map.of("id",r.requestId(),"previewId",id,"status","PREVIEW","balance",read.wallet().balance(),"passes",read.pass().periods(),"bookingDate",day,"quotes",List.of(read.pricing().quote("RENEW",1),read.pricing().quote("RENEW",2),read.pricing().quote("RENEW",3)),"message","Đã đọc thẻ. Kiểm tra gói vé và số tiền trước khi xác nhận.");
    }
    if(action.kind().equals("PASS")){
     if(pending==null){try{var old=api.travel(r.requestId());if(Set.of("SUCCESS","REJECTED").contains(old.status()))return passResult(old);}catch(BackendClient.Failure e){if(e.status()!=404)throw e;}}
     var service=new TravelService(card,api,journal);
     if(pending!=null){
      if(pending.digest().equals("COUNTER_PASS:"+r.requestId())){if(journal.counterPassProof(r.requestId())==null)connect(r);return passResult(new CounterPassService(card,api,journal).recover(r.requestId()));}
      var local=journal.travel(r.requestId());if(local==null||!pending.digest().startsWith("TRAVEL:"))throw new IllegalStateException("Journal không phải giao dịch vé.");
      if(local.receipt()==null&&r.pin().length==0)throw new IllegalStateException("Giao dịch PIN cũ cần đối chiếu tại quầy theo luồng ban đầu.");
      if(local.receipt()==null)connect(r);
      return passResult(service.recover(r.pin().clone()));
     }
     if(r.mode().equals("RECOVER"))throw new IllegalStateException("Chưa có journal hoặc kết quả đã lưu; không tự mua lại vé.");
     var expected=r.previewId()==null?null:previews.get(r.previewId());
     if(expected==null||!Instant.now().isBefore(expected.expires())||!expected.actor().equals(api.actor())||!expected.handle().equals(r.cardHandle()))throw new IllegalStateException("Báo giá hết hạn. Đọc lại thẻ và kiểm tra số tiền.");
     if(action.scope()==null||action.expectedFee()==null||expected.card().pricing().quote("RENEW",action.scope()).payable()!=action.expectedFee())throw new IllegalStateException("Giá vé không khớp xác nhận trên web.");
     var today=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));if(!today.equals(expected.day())||!Objects.equals(action.start(),vn.transport.desktop.model.PassCalendar.next(expected.card().pass().periods(),action.scope(),today).start()))throw new IllegalStateException("Ngày bắt đầu được tính tự động. Đọc lại thẻ và xác nhận kỳ vé.");
     if(expected.counterAuthorized()!=(r.pin().length==0))throw new IllegalStateException("Đọc lại thẻ bằng luồng xác thực hiện tại.");
     if(Boolean.TRUE.equals(action.feeConfirmed())&&!expected.counterAuthorized())throw new IllegalStateException("Thanh toán tiền mặt trên web cần quyền của quầy và CAP hỗ trợ.");
     connect(r);
     var result=expected.counterAuthorized()?new CounterPassService(card,api,journal).buy(r.requestId(),expected.card(),action.scope(),action.start(),Boolean.TRUE.equals(action.feeConfirmed())):service.buyPass(r.requestId(),expected.card(),action.scope(),LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")),Boolean.TRUE.equals(action.feeConfirmed()),r.pin().clone(),action.start());
     previews.remove(r.previewId());return passResult(result);
    }
    CardOperation prepared=Set.of("PROFILE","PHOTO").contains(action.kind())?api.claimOperation(r.requestId()):null;
    if(prepared!=null&&prepared.status().equals("CONFIRMED")&&pending==null)return maintenanceResult(prepared);
    if(Set.of("RESET_PIN","UNLOCK_PIN").contains(action.kind())||prepared!=null&&"COUNTER".equals(prepared.authorizationMode())){
     if(r.pin().length!=0||r.newPin().length!=0)throw new IllegalArgumentException("Thao tác quản trị không nhận PIN khách hàng.");
     if(pending==null||journal.maintenanceProof(r.requestId())==null)connect(r);
     var operation=new CounterMaintenanceService(card,api,journal).execute(r.requestId(),r.cardHandle(),action.kind(),r.mode().equals("RECOVER"));
     if(operation.kind().equals("UNLOCK_PIN"))return Map.of("id",operation.id(),"status",operation.status(),"message","Đã mở khóa thẻ. Khách tiếp tục sử dụng PIN cũ.");
     if(operation.kind().equals("RESET_PIN"))return Map.of("id",operation.id(),"status",operation.status(),"message","Đã mở khóa thẻ và reset PIN về 111111. Khách cần đổi PIN ở lần sử dụng tiếp theo.");
     return maintenanceResult(operation);
    }
    if(Set.of("PROFILE","PHOTO").contains(action.kind())){
     var operation=api.claimOperation(r.requestId());
     if(!operation.cardHandle().equals(r.cardHandle())||!operation.kind().equals(action.kind()))throw new IllegalStateException("Nội dung cập nhật không khớp quyền được cấp.");
     if(operation.status().equals("CONFIRMED")&&pending==null)return maintenanceResult(operation);
     connect(r);var service=new MaintenanceService(card,api,journal);
     if(r.mode().equals("RECOVER")){
      if(pending==null){
       var metadata=card.metadata();var receipt=card.receipt();
       if(metadata.revision()==operation.expectedRevision()&&!receipt.operationId().equals(r.requestId()))throw new Failure("Thẻ chưa được cập nhật. Nhập PIN và bấm Tiếp tục cập nhật.",true);
       if(!receipt.operationId().equals(r.requestId())||receipt.revision()!=operation.expectedRevision()+1||metadata.revision()!=receipt.revision())throw new IllegalStateException("Chưa xác định được kết quả cập nhật. Giữ thẻ để đối chiếu.");
       journal.start(r.requestId(),"MAINT:WEB:"+r.requestId(),api.base(),api.actor(),api.terminalId());journal.state(r.requestId(),"RESERVED");journal.state(r.requestId(),"WRITE_STARTED");
      }
      return maintenanceResult(service.recover(r.pin().clone()));
     }
     if(pending!=null&&pending.state().equals("WRITE_STARTED"))throw new IllegalStateException("Cập nhật chưa rõ kết quả. Bấm Đối chiếu cập nhật trước khi tiếp tục.");
     return maintenanceResult(service.submit(action.kind(),null,null,0,r.pin().clone(),new char[0],null,r.requestId()));
    }
    if(pending==null){try{var old=api.operation(r.requestId());if(old.status().equals("CONFIRMED"))return pinResult(old);}catch(BackendClient.Failure e){if(e.status()!=404)throw e;}}
    connect(r);var service=new MaintenanceService(card,api,journal);
    if(r.mode().equals("RECOVER")){if(pending==null)throw new IllegalStateException("Không có phiếu đổi PIN để đối chiếu.");return pinResult(service.recover(new char[0]));}
    if(pending!=null&&pending.state().equals("WRITE_STARTED"))throw new IllegalStateException("Kết quả đổi PIN chưa rõ; đối chiếu trước khi thử lại.");
    MaintenanceService.validatePinChange(r.pin(),r.newPin());
    var verified=service.verifyPinForChange(r.pin().clone());sameCard(r.cardHandle());
    return pinResult(service.changePin(verified,r.pin().clone(),r.newPin().clone(),r.requestId()));
   }catch(Exception e){
    if(e instanceof Failure failure)throw failure;
    if(!preview)FailedCardAttempt.discard(card,api,journal,action.kind().equals("PASS")?"travel-intents":"card-operations",r.requestId());
    var p=journal.pending();boolean safe=p==null||p.requestId().equals(r.requestId())&&!p.state().equals("WRITE_STARTED");
    // A committed server result may exist even after the local slot was completed.
    if(p==null&&!preview){try{if(action.kind().equals("PASS")){api.travel(r.requestId());safe=false;}else{var operation=api.operation(r.requestId());safe=Set.of("PROFILE","PHOTO").contains(action.kind())&&r.mode().equals("SUBMIT")&&!operation.status().equals("CONFIRMED");}}catch(BackendClient.Failure lookup){safe=lookup.status()==404;}catch(Exception lookup){safe=false;}}
    throw new Failure(e.getMessage(),safe);
   }
  }
 }
 private Object passResult(TravelIntent result){return Map.of("id",result.id(),"status",result.status(),"balanceAfter",result.balanceAfter(),"reason",Objects.toString(result.reason(),""),"message",result.status().equals("SUCCESS")?(result.feeConfirmed()?"Đã đăng ký vé tháng bằng tiền mặt. Số dư ví được giữ nguyên.":"Đã đăng ký vé tháng và đồng bộ kết quả."):"INSUFFICIENT".equals(result.reason())?"Số dư không đủ":"Không đăng ký được vé: "+result.reason());}
 private Object pinResult(CardOperation result){return Map.of("id",result.id(),"status",result.status(),"message","Đã đổi PIN thẻ và xác nhận với máy chủ.");}
 private Object maintenanceResult(CardOperation result){return Map.of("id",result.id(),"status",result.status(),"message",result.kind().equals("PHOTO")?"Đã cập nhật ảnh lên thẻ và đồng bộ kết quả.":"Đã cập nhật thông tin lên thẻ và đồng bộ kết quả.");}
}
