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
 public static final String PRICING_UPGRADE_REQUIRED="Thẻ đang dùng phiên bản cũ, chưa hỗ trợ mua vé theo bảng giá và ưu đãi mới. Giá bên dưới chỉ để tham khảo. Cần cập nhật thẻ mô phỏng trước khi thanh toán.";
 private final CardClient card;private final BackendClient backend;private final IssuanceJournal journal;
 private final ObjectMapper json=new ObjectMapper().registerModule(new JavaTimeModule()).disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
 public record Readback(String cardHandle,WalletState wallet,PassState pass,FareView pricing) {public Readback(String h,WalletState w,PassState p){this(h,w,p,null);}}
 public TravelService(CardClient card,BackendClient backend,IssuanceJournal journal){this.card=card;this.backend=backend;this.journal=journal;}
 private void capable()throws Exception{var s=card.getStatus();if(s.lifecycle()!=1||(s.capabilities()&8)==0)throw new IllegalStateException("Cần thẻ thử với applet hỗ trợ vé (capability15). Không cài lại thẻ đang chờ đối chiếu.");}
 private void walletRenewalCapable()throws Exception{if((card.getStatus().capabilities()&64)==0)throw new IllegalStateException("Applet chưa hỗ trợ mua vé tháng bằng ví thẻ. Cần bản CAP mới trên thẻ thử.");}
 private void scheduledCapable()throws Exception{if((card.getStatus().capabilities()&128)==0)throw new IllegalStateException("Cần CAP mới hỗ trợ nhiều gói và đăng ký trước kỳ tiếp theo trên thẻ thử.");}
 private void customStartCapable()throws Exception{if(!card.supportsCustomPassStart())throw new IllegalStateException("Cần CAP mới hỗ trợ chọn ngày bắt đầu trên thẻ thử.");}
 private void pricingCapable()throws Exception{if(!card.supportsDynamicPricing())throw new IllegalStateException("Cần CAP mới hỗ trợ bảng giá và ưu đãi theo đối tượng.");}
 private FareView readPricing(String handle,char[] secret,boolean stationAccess)throws Exception{
  if(!card.supportsScheduledPasses())return null;
  if(card.supportsDynamicPricing())return new FareView(backend.pricing(),card.pricingPriority());
  if(stationAccess)return null;
  var profile=AuthenticatedCardRead.read(card,handle,secret,card::readProfile);
  return new FareView(backend.pricing(),profile.priorityCode(),false);
 }
 private void sameCard(String handle)throws Exception{if(!card.identity().cardHandle().equals(handle))throw new IllegalStateException("Không đúng thẻ; chưa gửi PIN hoặc ghi vé.");}
 private void end(){try{card.endSession();}catch(Exception ignored){}}
 public Readback read(char[] secret)throws Exception{
  try{MaintenanceService.pin(secret);String handle=card.identity().cardHandle();capable();card.verifyPin(secret.clone());return new Readback(handle,AuthenticatedCardRead.read(card,handle,secret,card::wallet),AuthenticatedCardRead.read(card,handle,secret,card::pass),readPricing(handle,secret,false));}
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
  try{stationRole(0);stationCapable();String handle=card.identity().cardHandle();if(backend.requiresPinChange(handle))throw new IllegalStateException("Thẻ mới cần đổi PIN mặc định tại quầy dịch vụ trước khi sử dụng.");var state=card.stationState();sameCard(handle);return new Readback(handle,state.wallet(),state.pass(),readPricing(handle,new char[0],true));}
  finally{end();}
 }
 void sameIntent(TravelRequest r,TravelIntent o){
  if(o!=null&&!Objects.equals(r.pricing(),o.pricing()))throw new IllegalStateException("Intent không khớp bảng giá và ưu đãi đã chọn.");
  if(o!=null&&!Objects.equals(r.requestedStart(),o.requestedStart()))throw new IllegalStateException("Intent không khớp ngày bắt đầu đã chọn.");
  if(o==null||!r.id().equals(o.id())||!r.cardHandle().equals(o.cardHandle())||r.expectedCounter()!=o.expectedCounter()||r.balanceBefore()!=o.balanceBefore()||!r.kind().equals(o.kind())||r.route()!=o.route()||r.station()!=o.station()||!r.date().equals(o.date())||r.allowWallet()!=o.allowWallet()||r.feeConfirmed()!=o.feeConfirmed()||r.scheduled()!=o.scheduled()||!backend.actor().equals(o.createdBy())||!backend.terminalId().equals(o.terminalId())||o.fee()!=(r.kind().equals("RENEW")?(r.pricing()==null?fee(r.route()):r.pricing().payable()):0))throw new IllegalStateException("Intent vé không khớp journal/nhân viên/quầy.");
 }
 public static int fee(int scope){return switch(scope){case 1->200000;case 2->300000;case 3->450000;default->throw new IllegalArgumentException("Gói vé không hợp lệ.");};}
 void sameReceipt(TravelRequest r,TravelReceipt v){
  if(v!=null&&!Objects.equals(r.pricing(),v.pricing()))throw new IllegalStateException("Receipt không khớp báo giá hoặc đối tượng. Không gửi lại APDU.");
  if(v!=null&&!Objects.equals(r.requestedStart(),v.requestedStart()))throw new IllegalStateException("Receipt không khớp ngày bắt đầu đã chọn. Không gửi lại APDU.");
  if(v!=null&&r.requestedStart()!=null&&v.result().equals("SUCCESS")&&(v.passes()==null||v.passes().stream().noneMatch(p->p.scope()==r.route()&&!p.start().isAfter(r.requestedStart())&&!p.end().isBefore(r.requestedStart().plusDays(29)))))throw new IllegalStateException("Receipt thiếu kỳ vé đã chọn. Không gửi lại APDU.");
  if(v!=null){if(r.scheduled()!=(v.passes()!=null))throw new IllegalStateException("Receipt sai phiên bản lịch vé.");if(v.passes()!=null){PassCalendar.checked(v.passes());var first=PassState.scheduled(v.passes());if(first.passScope()!=v.passScope()||!Objects.equals(first.passStart(),v.passStart())||!Objects.equals(first.passEnd(),v.passEnd()))throw new IllegalStateException("Receipt không khớp danh sách vé.");}}
  if(v==null||!r.id().equals(v.id())||v.counter()!=r.expectedCounter()+1||!r.kind().equals(v.kind())||r.route()!=v.route()||r.station()!=v.station()||!r.date().equals(v.date())||r.allowWallet()!=v.allowWallet()||r.balanceBefore()!=v.balanceBefore()
    ||!Set.of("SUCCESS","REJECTED").contains(v.result())||v.balanceAfter()<0||v.balanceAfter()>10000000||v.charge()<0||v.charge()>(r.pricing()!=null?10000000:r.kind().equals("RENEW")?fee(r.route()):15000)
    ||(v.result().equals("SUCCESS")?!v.reason().equals("OK"):v.reason().equals("OK"))
    ||(v.result().equals("REJECTED")&&v.balanceAfter()!=v.balanceBefore())||(r.kind().equals("RENEW")&&!r.allowWallet()&&v.charge()!=0)
    ||(v.result().equals("SUCCESS")&&v.balanceAfter()!=v.balanceBefore()-v.charge())
    ||v.passScope()<0||v.passScope()>3||(v.passScope()==0?(v.passStart()!=null||v.passEnd()!=null):(v.passStart()==null||v.passEnd()==null||v.passEnd().isBefore(v.passStart()))))throw new IllegalStateException("Receipt vé không khớp hoặc không nhất quán. Không gửi lại APDU.");
  if(r.kind().equals("RENEW")){
   int amount=r.pricing()==null?fee(r.route()):r.pricing().payable();boolean success=v.result().equals("SUCCESS");
   boolean refused=v.reason().equals("SCOPE_CHANGE_ACTIVE")||r.scheduled()&&v.reason().equals("SCHEDULE_FULL");
   boolean valid=!r.allowWallet()?v.charge()==0&&(success||refused):success?v.charge()==amount:v.reason().equals("INSUFFICIENT")?v.charge()==amount&&v.balanceBefore()<amount:refused&&v.charge()==0;
   if(!valid||success&&(r.scheduled()?v.passes().stream().noneMatch(p->p.scope()==r.route()):v.passScope()!=r.route()))throw new IllegalStateException("Receipt thanh toán vé tháng không hợp lệ. Không gửi lại APDU.");
  }
 }
 private TravelIntent settle(TravelRequest request,TravelReceipt receipt)throws Exception {
  sameReceipt(request,receipt);journal.saveTravelReceipt(request.id(),json.writeValueAsString(receipt));TravelIntent ack=backend.confirmTravel(request.cardHandle(),receipt);sameIntent(request,ack);
  if(!receipt.result().equals(ack.status())||!receipt.result().equals(ack.result())||!receipt.reason().equals(ack.reason())||!Objects.equals(ack.counter(),receipt.counter())||!Objects.equals(ack.balanceAfter(),receipt.balanceAfter())||!Objects.equals(ack.charge(),receipt.charge())||!Objects.equals(ack.passScope(),receipt.passScope())||!Objects.equals(ack.passStart(),receipt.passStart())||!Objects.equals(ack.passEnd(),receipt.passEnd())||!Objects.equals(ack.passes(),receipt.passes()))throw new IllegalStateException("Chưa có ACK vé khớp receipt; outbox được giữ.");
  journal.complete(request.id());return ack;
 }
 private void failed(UUID id,Exception error)throws Exception {
  if(id==null)return;var pending=journal.pending();
  if(error instanceof BackendClient.Failure refusal&&Set.of(400,403,404,409).contains(refusal.status())&&pending!=null&&pending.requestId().equals(id)&&pending.state().equals("PREPARING")){
   boolean missing=false;try{backend.travel(id);}catch(BackendClient.Failure lookup){missing=lookup.status()==404;}catch(Exception ignored){}if(missing){journal.cancelPreparing(id);return;}
  }backend.uncertainTravel(id);
 }
 private TravelReceipt write(TravelRequest r,boolean stationAccess)throws Exception{
  if(r.pricing()!=null)return r.kind().equals("RENEW")?card.bookPassPriced(r.id(),r.expectedCounter(),r.route(),r.date(),r.allowWallet(),r.requestedStart(),r.pricing()):card.pricedTrip(r.id(),r.expectedCounter(),r.route(),r.station(),r.date(),r.allowWallet(),stationAccess,r.pricing());
  if(r.requestedStart()!=null)return card.bookPassAt(r.id(),r.expectedCounter(),r.route(),r.date(),r.allowWallet(),r.requestedStart());
  if(r.scheduled())return r.kind().equals("RENEW")?card.bookPass(r.id(),r.expectedCounter(),r.route(),r.date(),r.allowWallet()):card.scheduledTrip(r.id(),r.expectedCounter(),r.route(),r.station(),r.date(),r.allowWallet(),stationAccess);
  return stationAccess?card.stationTrip(r.id(),r.expectedCounter(),r.route(),r.station(),r.date(),r.allowWallet()):r.kind().equals("TRIP")?card.trip(r.id(),r.expectedCounter(),r.route(),r.station(),r.date(),r.allowWallet()):card.renewPass(r.id(),r.expectedCounter(),r.route(),r.date(),r.allowWallet());
 }
 private void validate(TravelRequest r){
  if(r.pricing()!=null&&!r.scheduled())throw new IllegalArgumentException("Bảng giá mới cần giao thức lịch vé.");
  if(r.requestedStart()!=null&&(!r.scheduled()||!r.kind().equals("RENEW")||r.date()==null||r.requestedStart().isBefore(r.date())||r.requestedStart().getYear()>2099))throw new IllegalArgumentException("Ngày bắt đầu gói vé không hợp lệ.");
  if(r.cardHandle()==null||!r.cardHandle().matches("[a-f0-9]{32}")||!Set.of("TRIP","RENEW").contains(r.kind())||r.route()<1||r.route()>(r.kind().equals("TRIP")?2:3)||r.date()==null||r.date().getYear()<2000||r.date().getYear()>2099||r.expectedCounter()<0||r.expectedCounter()>=32767
    ||(r.kind().equals("TRIP")?(r.station()<1||r.station()>3||r.feeConfirmed()):(r.station()!=0||r.allowWallet()==r.feeConfirmed())))throw new IllegalArgumentException("Thông tin thanh toán vé không hợp lệ.");
 }
 public TravelIntent submit(String handle,String kind,int route,int station,LocalDate date,boolean allowWallet,boolean feeConfirmed,char[] secret)throws Exception {
  return submit(handle,kind,route,station,date,allowWallet,feeConfirmed,secret,false);
 }
 public TravelIntent submitTrip(String handle,int route,int station,LocalDate date,boolean allowWallet)throws Exception{
  return submit(handle,"TRIP",route,station,date,allowWallet,false,new char[0],true);
 }
 public TravelIntent submitTrip(Readback expected,int route,int station,LocalDate date,boolean allowWallet)throws Exception{return submit(expected.cardHandle(),"TRIP",route,station,date,allowWallet,false,new char[0],true,expected);}
 public TravelIntent submitTrip(Readback expected,int route,int station,LocalDate date,boolean allowWallet,char[] secret)throws Exception{return submit(expected.cardHandle(),"TRIP",route,station,date,allowWallet,false,secret,false,expected);}
 public TravelIntent buyPass(Readback expected,int scope,LocalDate date,boolean feeConfirmed,char[] secret)throws Exception{return submit(expected.cardHandle(),"RENEW",scope,0,date,!feeConfirmed,feeConfirmed,secret,false,expected);}
 public TravelIntent buyPass(Readback expected,int scope,LocalDate date,boolean feeConfirmed,char[] secret,LocalDate requestedStart)throws Exception{return submit(expected.cardHandle(),"RENEW",scope,0,date,!feeConfirmed,feeConfirmed,secret,false,expected,requestedStart);}
 public TravelIntent buyPass(UUID requestId,Readback expected,int scope,LocalDate date,boolean feeConfirmed,char[] secret,LocalDate requestedStart)throws Exception{return submit(expected.cardHandle(),"RENEW",scope,0,date,!feeConfirmed,feeConfirmed,secret,false,expected,requestedStart,requestId);}
 private TravelIntent submit(String handle,String kind,int route,int station,LocalDate date,boolean allowWallet,boolean feeConfirmed,char[] secret,boolean stationAccess)throws Exception {
  return submit(handle,kind,route,station,date,allowWallet,feeConfirmed,secret,stationAccess,null);
 }
 private TravelIntent submit(String handle,String kind,int route,int station,LocalDate date,boolean allowWallet,boolean feeConfirmed,char[] secret,boolean stationAccess,Readback expected)throws Exception {
  return submit(handle,kind,route,station,date,allowWallet,feeConfirmed,secret,stationAccess,expected,null);
 }
 private TravelIntent submit(String handle,String kind,int route,int station,LocalDate date,boolean allowWallet,boolean feeConfirmed,char[] secret,boolean stationAccess,Readback expected,LocalDate requestedStart)throws Exception {
  return submit(handle,kind,route,station,date,allowWallet,feeConfirmed,secret,stationAccess,expected,requestedStart,null);
 }
 private TravelIntent submit(String handle,String kind,int route,int station,LocalDate date,boolean allowWallet,boolean feeConfirmed,char[] secret,boolean stationAccess,Readback expected,LocalDate requestedStart,UUID requestId)throws Exception {
  UUID id=null;boolean touched=false;
  try{
   if(kind.equals("RENEW")&&(!allowWallet||feeConfirmed))throw new IllegalArgumentException("Vé tháng chỉ thanh toán bằng số dư ví.");
   if(expected!=null&&expected.pricing()!=null&&!expected.pricing().cardSupportsPricing())throw new IllegalStateException(PRICING_UPGRADE_REQUIRED);
   if(stationAccess)stationRole(route);else{MaintenanceService.pin(secret);if(kind.equals("RENEW")&&allowWallet)walletRenewalCapable();}
   if(journal.pending()!=null)throw new IllegalStateException("Đang có thao tác chờ; đối chiếu trước.");sameCard(handle);touched=true;
   if(requestedStart!=null)customStartCapable();
   WalletState wallet;PassState observed=null;if(stationAccess){stationCapable();var state=card.stationState();wallet=state.wallet();observed=state.pass();}else{capable();card.verifyPin(secret.clone());wallet=AuthenticatedCardRead.read(card,handle,secret,card::wallet);}
   if(expected!=null&&(wallet.counter()!=expected.wallet().counter()||wallet.balance()!=expected.wallet().balance()||!(stationAccess?observed:AuthenticatedCardRead.read(card,handle,secret,card::pass)).periods().equals(expected.pass().periods())))throw new IllegalStateException("Lịch vé hoặc số dư đã thay đổi. Chọn Làm mới rồi kiểm tra lại kỳ vé trước khi mua.");
   FareQuote quote=null;if(expected!=null&&expected.pricing()!=null){pricingCapable();var current=backend.pricing();if(!current.equals(expected.pricing().policy())||card.pricingPriority()!=expected.pricing().priorityCode())throw new IllegalStateException("Bảng giá hoặc đối tượng đã thay đổi. Chọn Làm mới và kiểm tra số tiền trước khi thanh toán.");quote=expected.pricing().quote(kind,route);}
   if(requestedStart!=null&&expected!=null){var period=PassCalendar.at(expected.pass().periods(),route,date,requestedStart);PassCalendar.add(expected.pass().periods(),period,date);}
   var r=new TravelRequest(requestId==null?UUID.randomUUID():requestId,handle,wallet.counter(),wallet.balance(),kind,route,station,date,allowWallet,feeConfirmed,card.supportsScheduledPasses(),requestedStart,quote);validate(r);
   id=r.id();journal.startTravel(id,json.writeValueAsString(r),backend.base(),backend.actor(),backend.terminalId());sameIntent(r,backend.reserveTravel(r));journal.state(id,"RESERVED");backend.beginCardWrite("travel-intents",id);journal.state(id,"WRITE_STARTED");sameCard(handle);return settle(r,write(r,stationAccess));
  }catch(Exception ex){if(!FailedCardAttempt.discard(card,backend,journal,"travel-intents",id))failed(id,ex);throw ex;}finally{Arrays.fill(secret,'\0');if(touched)end();}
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
   if(!p.state().equals("WRITE_STARTED")&&r.kind().equals("RENEW")&&(!r.allowWallet()||r.feeConfirmed()))throw new IllegalStateException("Giao dịch vé cũ cần đối chiếu; không tiếp tục thanh toán ngoài ví.");
   if(!p.state().equals("WRITE_STARTED")&&r.kind().equals("RENEW")&&r.allowWallet())walletRenewalCapable();
   if(!p.state().equals("WRITE_STARTED")&&r.scheduled())scheduledCapable();
   if(!p.state().equals("WRITE_STARTED")&&r.requestedStart()!=null)customStartCapable();
   if(!p.state().equals("WRITE_STARTED")&&r.pricing()!=null)pricingCapable();
   TravelIntent remote=p.state().equals("PREPARING")?backend.reserveTravel(r):backend.travel(id);sameIntent(r,remote);if(p.state().equals("PREPARING"))journal.state(id,"RESERVED");
   if(!stationAccess)MaintenanceService.pin(secret);sameCard(r.cardHandle());touched=true;
   if(stationAccess)stationCapable();else{capable();card.verifyPin(secret.clone());}TravelReceipt receipt;
   if(!p.state().equals("WRITE_STARTED")&&Set.of("PENDING","UNKNOWN").contains(remote.status())){
    if(r.pricing()!=null&&card.pricingPriority()!=r.pricing().priorityCode())throw new IllegalStateException("Đối tượng trên thẻ đã thay đổi. Giữ giao dịch để đối chiếu.");
    var wallet=stationAccess?card.stationState().wallet():AuthenticatedCardRead.read(card,r.cardHandle(),secret,card::wallet);if(wallet.counter()!=r.expectedCounter()||wallet.balance()!=r.balanceBefore())throw new IllegalStateException("Ví đã thay đổi, không ghi lại vé.");backend.beginCardWrite("travel-intents",id);journal.state(id,"WRITE_STARTED");sameCard(r.cardHandle());receipt=write(r,stationAccess);
   }else{receipt=stationAccess?card.latestStationTrip():card.latestTravel();if(!p.state().equals("WRITE_STARTED"))journal.state(id,"WRITE_STARTED");}
   return settle(r,receipt);
  }catch(Exception ex){failed(id,ex);throw ex;}finally{Arrays.fill(secret,'\0');if(touched)end();}
 }
}
