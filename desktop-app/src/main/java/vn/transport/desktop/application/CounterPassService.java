package vn.transport.desktop.application;
import java.time.*;
import java.util.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.model.*;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Web purchase through scoped counter authority. Never sends VERIFY_PIN or replays an unknown write. */
public final class CounterPassService {
 private final CardClient card;private final BackendClient api;private final IssuanceJournal journal;private final TravelService verifier;
 private final ObjectMapper json=new ObjectMapper().registerModule(new JavaTimeModule()).disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
 public CounterPassService(CardClient card,BackendClient api,IssuanceJournal journal){this.card=card;this.api=api;this.journal=journal;verifier=new TravelService(card,api,journal);}
 private void sameCard(String handle)throws Exception{if(!handle.equals(card.identity().cardHandle()))throw new IllegalStateException("Không đúng thẻ cần đăng ký vé.");}
 public TravelService.Readback read(UUID id,String handle)throws Exception{
  try{sameCard(handle);card.requireCounterTravel();var context=card.maintenanceContext();var grant=api.authorizePassRead(id,context.contextHex());card.authorizeMaintenance(grant.authorizationHex());var state=card.counterTravelState();return new TravelService.Readback(handle,state.wallet(),state.pass(),new FareView(api.pricing(),state.priority()));}
  finally{try{card.endSession();}catch(Exception ignored){}}
 }
 private TravelIntent settle(TravelRequest r,CardClient.CounterTravelReceipt proof)throws Exception{
  var receipt=proof.receipt();verifier.sameReceipt(r,receipt);journal.saveCounterPassProof(r.id(),json.writeValueAsString(proof));var ack=api.confirmCounterPass(r.id(),proof.proofHex());verifier.sameIntent(r,ack);
  if(!receipt.result().equals(ack.status())||!receipt.result().equals(ack.result())||!receipt.reason().equals(ack.reason())||!Objects.equals(ack.counter(),receipt.counter())||!Objects.equals(ack.balanceAfter(),receipt.balanceAfter())||!Objects.equals(ack.charge(),receipt.charge())||!Objects.equals(ack.passScope(),receipt.passScope())||!Objects.equals(ack.passStart(),receipt.passStart())||!Objects.equals(ack.passEnd(),receipt.passEnd())||!Objects.equals(ack.passes(),receipt.passes()))throw new IllegalStateException("Chưa nhận xác nhận khớp từ máy chủ. Giữ giao dịch để đối chiếu.");journal.complete(r.id());return ack;
 }
 private TravelIntent write(TravelRequest r)throws Exception{
  sameCard(r.cardHandle());card.requireCounterTravel();if(r.feeConfirmed())card.requireCounterCashPass();var context=card.maintenanceContext();var authorization=api.authorizeCounterPass(r.id(),context.contextHex());card.authorizeMaintenance(authorization.authorizationHex());journal.state(r.id(),"WRITE_REQUESTED");api.beginCardWrite("travel-intents",r.id());journal.state(r.id(),"WRITE_STARTED");return settle(r,card.counterBuyPass(authorization.commandHex()));
 }
 public TravelIntent buy(UUID id,TravelService.Readback expected,int scope,LocalDate start)throws Exception{
  return buy(id,expected,scope,start,false);
 }
 public TravelIntent buy(UUID id,TravelService.Readback expected,int scope,LocalDate start,boolean cashConfirmed)throws Exception{
  try{
   FailedCardAttempt.discardPrevious(card,api,journal);
   if(journal.pending()!=null)return recover(id);
   TravelIntent old=null;try{old=api.travel(id);}catch(BackendClient.Failure e){if(e.status()!=404)throw e;}
   if(old!=null){if(!old.cardHandle().equals(expected.cardHandle())||old.route()!=scope||old.feeConfirmed()!=cashConfirmed||old.allowWallet()==cashConfirmed||!Objects.equals(old.requestedStart(),start))throw new IllegalStateException("Giao dịch đã gắn với nội dung khác.");if(Set.of("SUCCESS","REJECTED").contains(old.status()))return old;throw new IllegalStateException("Thiếu nhật ký giao dịch gốc. Cần đối chiếu, không tự đăng ký lại.");}
   sameCard(expected.cardHandle());card.requireCounterTravel();if(cashConfirmed)card.requireCounterCashPass();var today=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));if(!PassCalendar.next(expected.pass().periods(),scope,today).start().equals(start))throw new IllegalStateException("Kỳ vé đã thay đổi. Làm mới thẻ trước khi xác nhận.");
   var r=new TravelRequest(id,expected.cardHandle(),expected.wallet().counter(),expected.wallet().balance(),"RENEW",scope,0,today,!cashConfirmed,cashConfirmed,true,start,expected.pricing().quote("RENEW",scope));
   journal.startTravel(id,json.writeValueAsString(r),api.base(),api.actor(),api.terminalId(),true);verifier.sameIntent(r,api.reserveCounterPass(r));journal.state(id,"RESERVED");return write(r);
  }catch(Exception error){FailedCardAttempt.discard(card,api,journal,"travel-intents",id);throw error;}
  finally{try{card.endSession();}catch(Exception ignored){}}
 }
 public TravelIntent recover(UUID id)throws Exception{
  try{
   var p=journal.pending();if(p==null||!p.requestId().equals(id)||!p.digest().equals("COUNTER_PASS:"+id)||!p.server().equals(api.base())||!p.actor().equals(api.actor()))throw new IllegalStateException("Giao dịch đang chờ thuộc chức năng hoặc phiên khác.");journal.requireTerminal(api.terminalId());var local=journal.travel(id);if(local==null)throw new IllegalStateException("Thiếu nhật ký vé gốc.");var r=json.readValue(local.request(),TravelRequest.class);
   var remote=p.state().equals("PREPARING")?api.reserveCounterPass(r):api.travel(id);verifier.sameIntent(r,remote);String stored=journal.counterPassProof(id);if(stored!=null)return settle(r,json.readValue(stored,CardClient.CounterTravelReceipt.class));
   if(Set.of("SUCCESS","REJECTED").contains(remote.status())){journal.complete(id);return remote;}
   if(p.state().equals("WRITE_STARTED")){sameCard(r.cardHandle());return settle(r,card.latestCounterPass());}
   if(p.state().equals("PREPARING"))journal.state(id,"RESERVED");return write(r);
  }finally{try{card.endSession();}catch(Exception ignored){}}
 }
}
