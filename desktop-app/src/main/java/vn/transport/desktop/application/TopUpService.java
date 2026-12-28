package vn.transport.desktop.application;

import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.model.*;
import vn.transport.desktop.persistence.IssuanceJournal;

/** A durable intent precedes each write; recovery after WRITE_STARTED never retransmits it. */
public final class TopUpService {
 private final CardClient card;private final BackendClient backend;private final IssuanceJournal journal;
 private final ObjectMapper json=new ObjectMapper();
 public record Readback(String cardHandle,WalletState wallet) { }
 public TopUpService(CardClient card,BackendClient backend,IssuanceJournal journal){this.card=card;this.backend=backend;this.journal=journal;}
 private void walletCapable() throws Exception {
  var status=card.getStatus();if(status.lifecycle()!=1||(status.capabilities()&4)==0)throw new IllegalStateException("Cần applet hỗ trợ ví đang hoạt động. Không cài lại thẻ đang chờ đối chiếu.");
 }
 private void end(){try{card.endSession();}catch(Exception ignored){}}
 public Readback read(char[] secret) throws Exception {
  try{MaintenanceService.pin(secret);String handle=card.identity().cardHandle();walletCapable();card.verifyPin(secret.clone());return new Readback(handle,AuthenticatedCardRead.read(card,handle,secret,card::wallet));}
  finally{Arrays.fill(secret,'\0');end();}
 }
 private void sameCard(String handle) throws Exception {
  if(!card.identity().cardHandle().equals(handle))throw new IllegalStateException("Không đúng thẻ của yêu cầu. Chưa gửi PIN hoặc nạp tiền.");
 }
 private void sameIntent(IssuanceJournal.TopUp local,TopUpIntent remote) {
  if(remote==null||!local.id().equals(remote.id())||!local.cardHandle().equals(remote.cardHandle())||local.amount()!=remote.amount()
   ||local.expectedCounter()!=remote.expectedCounter()||local.balanceBefore()!=remote.balanceBefore()
   ||!backend.actor().equals(remote.createdBy())||!backend.terminalId().equals(remote.terminalId()))
   throw new IllegalStateException("Intent backend không khớp journal/nhân viên/quầy. Giữ giao dịch để đối chiếu.");
 }
 private void sameReceipt(IssuanceJournal.TopUp local,TopUpReceipt r) {
  if(r==null||!local.id().equals(r.id())||r.counter()!=local.expectedCounter()+1||r.amount()!=local.amount()||r.balanceBefore()!=local.balanceBefore()
   ||r.balanceAfter()<0||r.balanceAfter()>10_000_000||(!"SUCCESS".equals(r.result())&&!"REJECTED".equals(r.result()))
   ||("SUCCESS".equals(r.result())&&r.balanceAfter()!=r.balanceBefore()+r.amount())
   ||("REJECTED".equals(r.result())&&(r.balanceAfter()!=r.balanceBefore()||r.balanceBefore()+r.amount()<=10_000_000)))
   throw new IllegalStateException("Kết quả không khớp giao dịch. Không gửi lại lệnh nạp tiền.");
 }
 private TopUpIntent settle(IssuanceJournal.TopUp local,TopUpReceipt receipt) throws Exception {
  sameReceipt(local,receipt);journal.saveTopUpReceipt(local.id(),json.writeValueAsString(receipt));
  TopUpIntent ack=backend.confirmTopUp(local.cardHandle(),receipt);sameIntent(local,ack);
  if(!receipt.result().equals(ack.status())||!Objects.equals(ack.counter(),receipt.counter())||!Objects.equals(ack.balanceAfter(),receipt.balanceAfter()))
   throw new IllegalStateException("Chưa có ACK khớp kết quả thẻ. Outbox được giữ để gửi lại.");
  journal.complete(local.id());return ack;
 }
 private void failed(UUID id,Exception error) throws Exception {
  if(FailedCardAttempt.discard(card,backend,journal,"top-ups",id))return;
  if(id==null)return;var pending=journal.pending();
  if(error instanceof BackendClient.Failure refusal&&Set.of(400,403,404,409).contains(refusal.status())
   &&pending!=null&&pending.requestId().equals(id)&&pending.state().equals("PREPARING")) {
   boolean missing=false;
   try{backend.topUp(id);}catch(BackendClient.Failure lookup){missing=lookup.status()==404;}catch(Exception ignored){}
   if(missing){journal.cancelPreparing(id);return;}
  }
  backend.uncertainTopUp(id);
 }
 public TopUpIntent submit(String expectedHandle,int amount,char[] secret) throws Exception {
  return submit(UUID.randomUUID(),expectedHandle,amount,secret);
 }
 public TopUpIntent submit(UUID requestId,String expectedHandle,int amount,char[] secret) throws Exception {
  boolean touched=false;UUID id=null;
  try {
   if(requestId==null||requestId.equals(new UUID(0,0)))throw new IllegalArgumentException("Mã nạp tiền không hợp lệ.");
   FailedCardAttempt.discardPrevious(card,backend,journal);var pending=journal.pending();
   if(pending!=null){var local=journal.topUp(requestId);if(!pending.requestId().equals(requestId)||local==null||!local.cardHandle().equals(expectedHandle)||local.amount()!=amount)throw new IllegalStateException("Có thao tác khác đang chờ. Đối chiếu trước.");return recover(secret);}
   TopUpIntent existing=null;try{existing=backend.topUp(requestId);}catch(BackendClient.Failure e){if(e.status()!=404)throw e;}
   if(existing!=null){
    if(!existing.cardHandle().equals(expectedHandle)||existing.amount()!=amount||!existing.createdBy().equals(backend.actor())||!existing.terminalId().equals(backend.terminalId()))throw new IllegalStateException("Mã nạp tiền đã gắn với nội dung khác.");
    if(Set.of("SUCCESS","REJECTED").contains(existing.status()))return existing;
    throw new IllegalStateException("Giao dịch chưa rõ kết quả và thiếu journal. Giữ thẻ gốc để đối chiếu.");
   }
   MaintenanceService.pin(secret);if(amount<1||amount>5_000_000)throw new IllegalArgumentException("Mỗi lần nạp từ 1 đến 5.000.000 đồng.");
   if(journal.pending()!=null)throw new IllegalStateException("Đang có thao tác chờ. Đối chiếu trước khi nạp tiếp.");
   sameCard(expectedHandle);touched=true;walletCapable();card.verifyPin(secret.clone());WalletState wallet=AuthenticatedCardRead.read(card,expectedHandle,secret,card::wallet);
   if(wallet.counter()>=32767)throw new IllegalStateException("Ví đã đạt giới hạn bộ đếm demo.");
   id=requestId;journal.startTopUp(id,expectedHandle,wallet.counter(),wallet.balance(),amount,backend.base(),backend.actor(),backend.terminalId());
   var local=journal.topUp(id);sameIntent(local,backend.reserveTopUp(local));journal.state(id,"RESERVED");backend.beginCardWrite("top-ups",id);journal.state(id,"WRITE_STARTED");
   return settle(local,card.topUp(id,wallet.counter(),amount));
  }catch(Exception e){failed(id,e);throw e;}
  finally{Arrays.fill(secret,'\0');if(touched)end();}
 }
 public TopUpIntent recover(char[] secret) throws Exception {
  boolean touched=false;UUID id=null;
  try {
   var p=journal.pending();if(p==null)throw new IllegalStateException("Không có giao dịch nạp tiền chờ.");
   if(!p.digest().startsWith("TOPUP:")||!p.actor().equals(backend.actor())||!p.server().equals(backend.base()))throw new IllegalStateException("Dùng đúng chức năng, backend và nhân viên đã tạo journal.");
   id=p.requestId();var local=journal.topUp(id);if(local==null)throw new IllegalStateException("Thiếu chi tiết journal; không được nạp lại.");
   if(p.terminalId()==null){var original=backend.topUp(id);sameIntent(local,original);journal.bindLegacyTerminal(id,original.terminalId());}journal.requireTerminal(backend.terminalId());
   if(local.receipt()!=null){sameIntent(local,backend.topUp(id));return settle(local,json.readValue(local.receipt(),TopUpReceipt.class));}
   TopUpIntent remote;
   if(p.state().equals("PREPARING")){remote=backend.reserveTopUp(local);sameIntent(local,remote);journal.state(id,"RESERVED");}
   else {remote=backend.topUp(id);sameIntent(local,remote);}
   MaintenanceService.pin(secret);sameCard(local.cardHandle());touched=true;walletCapable();card.verifyPin(secret.clone());
   TopUpReceipt receipt;
   if(!p.state().equals("WRITE_STARTED")&&Set.of("PENDING","UNKNOWN").contains(remote.status())) {
    WalletState wallet=AuthenticatedCardRead.read(card,local.cardHandle(),secret,card::wallet);if(wallet.counter()!=local.expectedCounter()||wallet.balance()!=local.balanceBefore())throw new IllegalStateException("Ví đã thay đổi, không tự nạp lại.");
    backend.beginCardWrite("top-ups",id);journal.state(id,"WRITE_STARTED");receipt=card.topUp(id,local.expectedCounter(),local.amount());
   }else {
    receipt=card.latestTopUp();if(!p.state().equals("WRITE_STARTED"))journal.state(id,"WRITE_STARTED");
   }
   return settle(local,receipt);
  }catch(Exception e){failed(id,e);throw e;}
  finally{Arrays.fill(secret,'\0');if(touched)end();}
 }
}
