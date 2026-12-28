package vn.transport.desktop.application;

import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.card.client.CardClient.CounterCreditReceipt;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Staff-authorized cash credit. No VERIFY_PIN and no write replay after WRITE_STARTED. */
public final class CounterTopUpService {
 private final CardClient card;private final BackendClient backend;private final IssuanceJournal journal;
 private final ObjectMapper json=new ObjectMapper();
 public CounterTopUpService(CardClient card,BackendClient backend,IssuanceJournal journal){this.card=card;this.backend=backend;this.journal=journal;}
 private void sameIntent(IssuanceJournal.TopUp local,TopUpIntent remote){
  if(!local.id().equals(remote.id())||!local.cardHandle().equals(remote.cardHandle())||local.expectedCounter()!=remote.expectedCounter()||local.balanceBefore()!=remote.balanceBefore()||local.amount()!=remote.amount()||!backend.actor().equals(remote.createdBy())||!backend.terminalId().equals(remote.terminalId()))throw new IllegalStateException("Giao dịch không khớp thẻ, số tiền hoặc quầy. Giữ giao dịch để đối chiếu.");
 }
 private void sameCard(String handle)throws Exception{if(!handle.equals(card.identity().cardHandle()))throw new IllegalStateException("Không đúng thẻ cần nạp tiền.");}
 private TopUpIntent settle(IssuanceJournal.TopUp local,CounterCreditReceipt proof)throws Exception{
  var receipt=proof.receipt();if(!local.id().equals(receipt.id())||receipt.counter()!=local.expectedCounter()+1||receipt.amount()!=local.amount()||receipt.balanceBefore()!=local.balanceBefore())throw new IllegalStateException("Biên nhận không khớp giao dịch. Không nạp lại.");
  journal.saveTopUpReceipt(local.id(),json.writeValueAsString(proof));
  var ack=backend.confirmCounterTopUp(local.id(),proof.proofHex());sameIntent(local,ack);
  if(!receipt.result().equals(ack.status())||!Objects.equals(ack.counter(),receipt.counter())||!Objects.equals(ack.balanceAfter(),receipt.balanceAfter()))throw new IllegalStateException("Chưa nhận xác nhận khớp từ máy chủ.");
  journal.complete(local.id());return ack;
 }
 public TopUpIntent submit(UUID id,String handle,int amount)throws Exception{
  if(id==null||id.equals(new UUID(0,0))||handle==null||!handle.matches("[a-f0-9]{32}")||amount<1||amount>5000000)throw new IllegalArgumentException("Thông tin nạp tiền không hợp lệ.");
  boolean touched=false;
  try{
   var p=journal.pending();
   if(p!=null){
    if(!p.requestId().equals(id)||!p.digest().equals("COUNTER_TOPUP:"+id)||!p.actor().equals(backend.actor())||!p.server().equals(backend.base()))throw new IllegalStateException("Có thao tác khác hoặc giao dịch cũ đang chờ. Đối chiếu đúng giao dịch trước.");
    journal.requireTerminal(backend.terminalId());var local=journal.topUp(id);if(local==null||!handle.equals(local.cardHandle())||amount!=local.amount())throw new IllegalStateException("Thông tin khác giao dịch đang chờ.");
    var remote=p.state().equals("PREPARING")?backend.reserveCounterTopUp(local):backend.topUp(id);sameIntent(local,remote);
    if(local.receipt()!=null)return settle(local,json.readValue(local.receipt(),CounterCreditReceipt.class));
    sameCard(handle);touched=true;
    if(p.state().equals("WRITE_STARTED"))return settle(local,card.latestCounterCredit());
    if(p.state().equals("PREPARING"))journal.state(id,"RESERVED");
    return write(local);
   }
   TopUpIntent existing=null;try{existing=backend.topUp(id);}catch(BackendClient.Failure e){if(e.status()!=404)throw e;}
   if(existing!=null){
    if(!handle.equals(existing.cardHandle())||amount!=existing.amount()||!backend.actor().equals(existing.createdBy())||!backend.terminalId().equals(existing.terminalId()))throw new IllegalStateException("Mã giao dịch đã gắn với nội dung khác.");
    if(Set.of("SUCCESS","REJECTED").contains(existing.status()))return existing;
    throw new IllegalStateException("Thiếu nhật ký giao dịch gốc. Cần đối chiếu tại quầy; không tự nạp lại.");
   }
   sameCard(handle);touched=true;var context=card.counterCreditContext();
   journal.startTopUp(id,handle,context.wallet().counter(),context.wallet().balance(),amount,backend.base(),backend.actor(),backend.terminalId(),true);
   var local=journal.topUp(id);sameIntent(local,backend.reserveCounterTopUp(local));journal.state(id,"RESERVED");
   return write(local);
  }catch(Exception e){
   var own=journal.pending();if((own==null||own.digest().equals("COUNTER_TOPUP:"+id))&&FailedCardAttempt.discard(card,backend,journal,"top-ups",id))throw e;
   var pending=journal.pending();if(pending!=null&&pending.requestId().equals(id)){
    if(pending.state().equals("PREPARING")&&e instanceof BackendClient.Failure f&&Set.of(400,403,404,409).contains(f.status())){
     try{backend.topUp(id);}catch(BackendClient.Failure lookup){if(lookup.status()==404)journal.cancelPreparing(id);}catch(Exception ignored){}
    }else backend.uncertainTopUp(id);
   }throw e;
  }finally{if(touched)try{card.endSession();}catch(Exception ignored){}}
 }
 private TopUpIntent write(IssuanceJournal.TopUp local)throws Exception{
  var context=card.counterCreditContext();if(context.wallet().counter()!=local.expectedCounter()||context.wallet().balance()!=local.balanceBefore())throw new IllegalStateException("Ví đã thay đổi. Giữ đúng thẻ để đối chiếu.");
  String authorization=backend.authorizeCounterTopUp(local.id(),context.contextHex());
  journal.state(local.id(),"WRITE_REQUESTED");backend.beginCardWrite("top-ups",local.id());journal.state(local.id(),"WRITE_STARTED");return settle(local,card.counterCredit(authorization));
 }
}
