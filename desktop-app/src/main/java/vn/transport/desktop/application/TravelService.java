package vn.transport.desktop.application;
import java.time.LocalDate;
import java.util.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.model.*;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Travel shares the durable write slot with issuance, maintenance and top-ups. */
public final class TravelService {
 private final CardClient card;private final BackendClient backend;private final IssuanceJournal journal;
 private final ObjectMapper json=new ObjectMapper().registerModule(new JavaTimeModule()).disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
 public record Readback(String cardHandle,WalletState wallet,PassState pass) { }
 public TravelService(CardClient card,BackendClient backend,IssuanceJournal journal){this.card=card;this.backend=backend;this.journal=journal;}
 private void capable()throws Exception{var s=card.getStatus();if(s.lifecycle()!=1||(s.capabilities()&8)==0)throw new IllegalStateException("Cần thẻ thử với applet hỗ trợ vé (capability15). Không cài lại thẻ đang chờ đối chiếu.");}
 private void sameCard(String handle)throws Exception{if(!card.identity().cardHandle().equals(handle))throw new IllegalStateException("Không đúng thẻ; chưa gửi PIN hoặc ghi vé.");}
 private void end(){try{card.endSession();}catch(Exception ignored){}}
 public Readback read(char[] secret)throws Exception{
  try{MaintenanceService.pin(secret);String handle=card.identity().cardHandle();capable();card.verifyPin(secret.clone());return new Readback(handle,card.wallet(),card.pass());}
  finally{Arrays.fill(secret,'\0');end();}
 }
 private void stationRole(int route)throws Exception{
  var context=backend.terminalContext();String role=context.path("role").asText();
  if(!backend.terminalId().equals(context.path("terminalId").asText())||!backend.actor().equals(context.path("actor").asText())
    ||!(route==0?Set.of("TRAM_XE_BUYT","TRAM_TAU_DIEN").contains(role):(route==1?"TRAM_XE_BUYT":"TRAM_TAU_DIEN").equals(role)))
   throw new IllegalStateException("Thiết bị không có quyền cho trạm/tuyến này.");
 }
 private void stationCapable()throws Exception{
  var status=card.getStatus();if(status.lifecycle()!=1||(status.capabilities()&24)!=24)throw new IllegalStateException("Applet hoặc trạng thái thẻ chưa hỗ trợ trạm không PIN. Cần thẻ hoạt động với bản applet mới trên thẻ thử.");
 }
 public Readback readStation()throws Exception{
  try{stationRole(0);stationCapable();String handle=card.identity().cardHandle();var state=card.stationState();sameCard(handle);return new Readback(handle,state.wallet(),state.pass());}
  finally{end();}
 }
 private void sameIntent(TravelRequest r,TravelIntent o){
  if(o==null||!r.id().equals(o.id())||!r.cardHandle().equals(o.cardHandle())||r.expectedCounter()!=o.expectedCounter()||r.balanceBefore()!=o.balanceBefore()||!r.kind().equals(o.kind())||r.route()!=o.route()||r.station()!=o.station()||!r.date().equals(o.date())||r.allowWallet()!=o.allowWallet()||r.feeConfirmed()!=o.feeConfirmed()||!backend.actor().equals(o.createdBy())||!backend.terminalId().equals(o.terminalId())||o.fee()!=(r.kind().equals("RENEW")?fee(r.route()):0))throw new IllegalStateException("Intent vé không khớp journal/nhân viên/quầy.");
 }
 public static int fee(int scope){return switch(scope){case 1->200000;case 2->300000;case 3->450000;default->throw new IllegalArgumentException("Gói vé không hợp lệ.");};}
 private void sameReceipt(TravelRequest r,TravelReceipt v){
  if(v==null||!r.id().equals(v.id())||v.counter()!=r.expectedCounter()+1||!r.kind().equals(v.kind())||r.route()!=v.route()||r.station()!=v.station()||!r.date().equals(v.date())||r.allowWallet()!=v.allowWallet()||r.balanceBefore()!=v.balanceBefore()
    ||!Set.of("SUCCESS","REJECTED").contains(v.result())||v.balanceAfter()<0||v.balanceAfter()>10000000||v.charge()<0||v.charge()>15000
    ||(v.result().equals("SUCCESS")?!v.reason().equals("OK"):v.reason().equals("OK"))
    ||(v.result().equals("REJECTED")&&v.balanceAfter()!=v.balanceBefore())||(r.kind().equals("RENEW")&&(v.charge()!=0||v.balanceAfter()!=v.balanceBefore()))
    ||(r.kind().equals("TRIP")&&v.result().equals("SUCCESS")&&v.balanceAfter()!=v.balanceBefore()-v.charge())
    ||v.passScope()<0||v.passScope()>3||(v.passScope()==0?(v.passStart()!=null||v.passEnd()!=null):(v.passStart()==null||v.passEnd()==null||v.passEnd().isBefore(v.passStart()))))throw new IllegalStateException("Receipt vé không khớp hoặc không nhất quán. Không gửi lại APDU.");
 }
 private TravelIntent settle(TravelRequest request,TravelReceipt receipt)throws Exception {
  sameReceipt(request,receipt);journal.saveTravelReceipt(request.id(),json.writeValueAsString(receipt));TravelIntent ack=backend.confirmTravel(request.cardHandle(),receipt);sameIntent(request,ack);
  if(!receipt.result().equals(ack.status())||!receipt.result().equals(ack.result())||!receipt.reason().equals(ack.reason())||!Objects.equals(ack.counter(),receipt.counter())||!Objects.equals(ack.balanceAfter(),receipt.balanceAfter())||!Objects.equals(ack.charge(),receipt.charge())||!Objects.equals(ack.passScope(),receipt.passScope())||!Objects.equals(ack.passStart(),receipt.passStart())||!Objects.equals(ack.passEnd(),receipt.passEnd()))throw new IllegalStateException("Chưa có ACK vé khớp receipt; outbox được giữ.");
  journal.complete(request.id());return ack;
 }
 private void failed(UUID id,Exception error)throws Exception {
  if(id==null)return;var pending=journal.pending();
  if(error instanceof BackendClient.Failure refusal&&Set.of(400,403,404,409).contains(refusal.status())&&pending!=null&&pending.requestId().equals(id)&&pending.state().equals("PREPARING")){
   boolean missing=false;try{backend.travel(id);}catch(BackendClient.Failure lookup){missing=lookup.status()==404;}catch(Exception ignored){}if(missing){journal.cancelPreparing(id);return;}
  }backend.uncertainTravel(id);
 }
 private TravelReceipt write(TravelRequest r,boolean stationAccess)throws Exception{return stationAccess?card.stationTrip(r.id(),r.expectedCounter(),r.route(),r.station(),r.date(),r.allowWallet()):r.kind().equals("TRIP")?card.trip(r.id(),r.expectedCounter(),r.route(),r.station(),r.date(),r.allowWallet()):card.renewPass(r.id(),r.expectedCounter(),r.route(),r.date());}
 private void validate(TravelRequest r){
  if(r.cardHandle()==null||!r.cardHandle().matches("[a-f0-9]{32}")||!Set.of("TRIP","RENEW").contains(r.kind())||r.route()<1||r.route()>(r.kind().equals("TRIP")?2:3)||r.date()==null||r.date().getYear()<2000||r.date().getYear()>2099||r.expectedCounter()<0||r.expectedCounter()>=32767
    ||(r.kind().equals("TRIP")?(r.station()<1||r.station()>3||r.feeConfirmed()):(r.station()!=0||r.allowWallet()||!r.feeConfirmed())))throw new IllegalArgumentException("Kiểm tra tuyến/trạm/ngày và xác nhận thu phí mô phỏng khi gia hạn.");
 }
 public TravelIntent submit(String handle,String kind,int route,int station,LocalDate date,boolean allowWallet,boolean feeConfirmed,char[] secret)throws Exception {
  return submit(handle,kind,route,station,date,allowWallet,feeConfirmed,secret,false);
 }
 public TravelIntent submitTrip(String handle,int route,int station,LocalDate date,boolean allowWallet)throws Exception{
  return submit(handle,"TRIP",route,station,date,allowWallet,false,new char[0],true);
 }
 private TravelIntent submit(String handle,String kind,int route,int station,LocalDate date,boolean allowWallet,boolean feeConfirmed,char[] secret,boolean stationAccess)throws Exception {
  UUID id=null;boolean touched=false;
  try{
   if(stationAccess)stationRole(route);else MaintenanceService.pin(secret);
   if(journal.pending()!=null)throw new IllegalStateException("Đang có thao tác chờ; đối chiếu trước.");sameCard(handle);touched=true;
   WalletState wallet;if(stationAccess){stationCapable();wallet=card.stationState().wallet();}else{capable();card.verifyPin(secret.clone());wallet=card.wallet();}
   var r=new TravelRequest(UUID.randomUUID(),handle,wallet.counter(),wallet.balance(),kind,route,station,date,allowWallet,feeConfirmed);validate(r);
   id=r.id();journal.startTravel(id,json.writeValueAsString(r),backend.base(),backend.actor(),backend.terminalId());sameIntent(r,backend.reserveTravel(r));journal.state(id,"RESERVED");journal.state(id,"WRITE_STARTED");sameCard(handle);return settle(r,write(r,stationAccess));
  }catch(Exception ex){failed(id,ex);throw ex;}finally{Arrays.fill(secret,'\0');if(touched)end();}
 }
 public TravelIntent recover(char[] secret)throws Exception {
  return recover(secret,false);
 }
 public TravelIntent recoverTrip()throws Exception{return recover(new char[0],true);}
 private TravelIntent recover(char[] secret,boolean stationAccess)throws Exception {
  UUID id=null;boolean touched=false;
  try{
   var p=journal.pending();if(p==null||!p.digest().startsWith("TRAVEL:")||!p.server().equals(backend.base())||!p.actor().equals(backend.actor()))throw new IllegalStateException("Dùng đúng chức năng vé, nhân viên và backend của journal đang chờ.");
   id=p.requestId();var local=journal.travel(id);if(local==null)throw new IllegalStateException("Thiếu chi tiết journal vé, không ghi lại.");var r=json.readValue(local.request(),TravelRequest.class);validate(r);if(!id.equals(r.id()))throw new IllegalStateException("Mã journal không khớp yêu cầu.");
   if(stationAccess){if(!r.kind().equals("TRIP"))throw new IllegalStateException("Trạm chỉ đối chiếu giao dịch lượt đi.");stationRole(r.route());}
   if(p.terminalId()==null){var original=backend.travel(id);sameIntent(r,original);journal.bindLegacyTerminal(id,original.terminalId());}journal.requireTerminal(backend.terminalId());
   if(local.receipt()!=null){sameIntent(r,backend.travel(id));return settle(r,json.readValue(local.receipt(),TravelReceipt.class));}
   TravelIntent remote=p.state().equals("PREPARING")?backend.reserveTravel(r):backend.travel(id);sameIntent(r,remote);if(p.state().equals("PREPARING"))journal.state(id,"RESERVED");
   if(!stationAccess)MaintenanceService.pin(secret);sameCard(r.cardHandle());touched=true;
   if(stationAccess)stationCapable();else{capable();card.verifyPin(secret.clone());}TravelReceipt receipt;
   if(!p.state().equals("WRITE_STARTED")&&Set.of("PENDING","UNKNOWN").contains(remote.status())){
    var wallet=stationAccess?card.stationState().wallet():card.wallet();if(wallet.counter()!=r.expectedCounter()||wallet.balance()!=r.balanceBefore())throw new IllegalStateException("Ví đã thay đổi, không ghi lại vé.");journal.state(id,"WRITE_STARTED");sameCard(r.cardHandle());receipt=write(r,stationAccess);
   }else{receipt=stationAccess?card.latestStationTrip():card.latestTravel();if(!p.state().equals("WRITE_STARTED"))journal.state(id,"WRITE_STARTED");}
   return settle(r,receipt);
  }catch(Exception ex){failed(id,ex);throw ex;}finally{Arrays.fill(secret,'\0');if(touched)end();}
 }
}
