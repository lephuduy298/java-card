package vn.transport.backend.bridge;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.security.SecureRandom;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.core.userdetails.UserDetails;
import vn.transport.backend.identity.UserStore;
import vn.transport.backend.issuance.*;

/** Short-lived, in-memory issuance delegation. No PIN or password is accepted or stored. */
@Service
public class BridgeGrants {
 public record ActionSpec(String kind,Integer scope,LocalDate start,Boolean feeConfirmed,Long expectedFee) { }
 public record Grant(String actor,String terminal,UUID issuance,UUID clientRequest,Instant expires,HttpSession session,String cardHandle,Long amount,boolean admin,ActionSpec action,Long customerId) { }
 public record ActionAuthorization(UUID requestId,String actor,String terminalId,String cardHandle,ActionSpec action) { }
 public record TopUpAuthorization(UUID requestId,String actor,String terminalId,String cardHandle,long amount) { }
 public record Issued(String token,Instant expiresAt,String actor) { }
 @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();
 private final Map<String,Grant> grants=new ConcurrentHashMap<>();private final SecureRandom random=new SecureRandom();
 private final IssuanceService issuance;private final UserStore users;private final JdbcTemplate db;
 public BridgeGrants(IssuanceService issuance,UserStore users,JdbcTemplate db){this.issuance=issuance;this.users=users;this.db=db;}
 public synchronized Issued mint(UUID id,String terminal,String actor,HttpSession session) {
  if(id==null||terminal==null||!terminal.matches("[A-Z0-9_-]{3,64}"))throw denied();
  var user=users.loadInternal(actor);if(!allowed(user))throw denied();
  if(db.queryForObject("SELECT COUNT(*) FROM terminals WHERE terminal_id=? AND enabled=1 AND role='QUAY_DICH_VU'",Integer.class,terminal)!=1)throw denied();
  var card=issuance.preview(id,actor,terminal);
  grants.entrySet().removeIf(e->e.getValue().expires().isBefore(Instant.now()));
  if(grants.size()>=512)throw new IssuanceFailure(429,"BRIDGE_BUSY","Quá nhiều yêu cầu kết nối. Thử lại sau.");
  String token=HexFormat.of().formatHex(random.generateSeed(32));Instant expires=Instant.now().plusSeconds(300);
  grants.put(TerminalBootstrap.hash(token),new Grant(actor,terminal,id,UUID.fromString(card.clientRequestId()),expires,session,null,null,false,null,null));
  return new Issued(token,expires,actor);
 }
 private boolean allowed(UserDetails user){return user.isEnabled()&&user.getAuthorities().stream().anyMatch(r->r.getAuthority().equals("ROLE_ADMIN"));}
 public synchronized Issued mintTopUp(UUID id,String terminal,String handle,Long amount,String actor,HttpSession session){
  if(id==null||id.equals(new UUID(0,0))||terminal==null||!terminal.matches("[A-Z0-9_-]{3,64}")||handle==null||!handle.matches("[a-f0-9]{32}")||amount==null||amount<1||amount>5_000_000)throw denied();
  var user=users.loadInternal(actor);if(!allowed(user))throw denied();
  boolean admin=user.getAuthorities().stream().anyMatch(r->r.getAuthority().equals("ROLE_ADMIN"));
  if(db.queryForObject("SELECT COUNT(*) FROM terminals WHERE terminal_id=? AND enabled=1 AND role='QUAY_DICH_VU'",Integer.class,terminal)!=1)throw denied();
  var cards=db.queryForList("SELECT created_by FROM card_issuances WHERE card_handle=? AND status='CONFIRMED'",String.class,handle);
  if(cards.isEmpty()||(!admin&&!actor.equals(cards.getFirst())))throw denied();
  var old=db.queryForList("SELECT card_handle,amount,created_by,terminal_id FROM top_up_intents WHERE id=?",id.toString());
  if(!old.isEmpty()){var o=old.getFirst();if(!handle.equals(o.get("card_handle"))||amount.longValue()!=storage.readLong("top_up_intents",id.toString(),"amount",o.get("amount"))||!actor.equals(o.get("created_by"))||!terminal.equals(o.get("terminal_id")))throw denied();}
  grants.entrySet().removeIf(e->!Instant.now().isBefore(e.getValue().expires()));
  if(grants.size()>=512)throw new IssuanceFailure(429,"BRIDGE_BUSY","Quá nhiều yêu cầu kết nối. Thử lại sau.");
  String token=HexFormat.of().formatHex(random.generateSeed(32));Instant expires=Instant.now().plusSeconds(300);
  grants.put(TerminalBootstrap.hash(token),new Grant(actor,terminal,null,id,expires,session,handle,amount,admin,null,null));return new Issued(token,expires,actor);
 }
 public synchronized Issued mintAction(UUID id,String terminal,String handle,ActionSpec action,String actor,HttpSession session){
  if(id==null||id.equals(new UUID(0,0))||terminal==null||!terminal.matches("[A-Z0-9_-]{3,64}")||handle==null||!handle.matches("[a-f0-9]{32}")||action==null||!Set.of("READ_CARD","READ_PASS","PASS","PIN","RESET_PIN","UNLOCK_PIN","PROFILE","PHOTO").contains(Objects.toString(action.kind(),"")))throw denied();
  if(action.kind().equals("PASS")){
   if(action.scope()==null||action.scope()<1||action.scope()>3||action.start()==null||action.start().getYear()<2000||action.start().getYear()>2099||action.feeConfirmed()==null||action.expectedFee()==null||action.expectedFee()<0||action.expectedFee()>10000000)throw denied();
  }else if(action.scope()!=null||action.start()!=null||action.feeConfirmed()!=null||action.expectedFee()!=null)throw denied();
  var user=users.loadInternal(actor);if(!allowed(user))throw denied();
  boolean admin=user.getAuthorities().stream().anyMatch(r->r.getAuthority().equals("ROLE_ADMIN"));
  if(db.queryForObject("SELECT COUNT(*) FROM terminals WHERE terminal_id=? AND enabled=1 AND role='QUAY_DICH_VU'",Integer.class,terminal)!=1)throw denied();
  var cards=db.queryForList("SELECT created_by FROM card_issuances WHERE card_handle=? AND status='CONFIRMED'",String.class,handle);
  if(cards.isEmpty()||(!admin&&!actor.equals(cards.getFirst())))throw denied();
  boolean prepared=Set.of("PROFILE","PHOTO").contains(action.kind());
  String table=Set.of("PIN","RESET_PIN","UNLOCK_PIN","PROFILE","PHOTO").contains(action.kind())?"card_operations":"travel_intents";
  var old=db.queryForList("SELECT card_handle,created_by,terminal_id FROM "+table+" WHERE id=?",id.toString());
  if(!old.isEmpty()){var o=old.getFirst();if(!handle.equals(o.get("card_handle"))||!actor.equals(o.get("created_by"))||!(terminal.equals(o.get("terminal_id"))||prepared&&o.get("terminal_id")==null))throw denied();}
  if(prepared&&(old.isEmpty()||db.queryForObject("SELECT COUNT(*) FROM card_operations WHERE id=? AND kind=?",Integer.class,id.toString(),action.kind())!=1))throw denied();
  if(action.kind().equals("PASS")){
   if(old.isEmpty()&&action.start().isBefore(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"))))throw denied();
   if(!old.isEmpty()){
    var previous=db.queryForMap("SELECT kind,route,requested_start,fee_confirmed,fee FROM travel_intents WHERE id=?",id.toString());
    if(!"RENEW".equals(previous.get("kind"))||!Objects.equals(((Number)previous.get("route")).intValue(),action.scope())
      ||!Objects.equals(storage.readDate("travel_intents",id.toString(),"requested_start",previous.get("requested_start")),action.start())
      ||!Objects.equals(previous.get("fee_confirmed"),action.feeConfirmed())
      ||!Objects.equals(storage.readLong("travel_intents",id.toString(),"fee",previous.get("fee")),action.expectedFee()))throw denied();
   }
  }
  if(action.kind().equals("PIN")&&!old.isEmpty()&&db.queryForObject("SELECT COUNT(*) FROM card_operations WHERE id=? AND kind='PIN'",Integer.class,id.toString())!=1)throw denied();
  if(Set.of("RESET_PIN","UNLOCK_PIN").contains(action.kind())&&!old.isEmpty()&&db.queryForObject("SELECT COUNT(*) FROM card_operations WHERE id=? AND kind=? AND authorization_mode='COUNTER'",Integer.class,id.toString(),action.kind())!=1)throw denied();
  grants.entrySet().removeIf(e->!Instant.now().isBefore(e.getValue().expires()));
  if(grants.size()>=512)throw new IssuanceFailure(429,"BRIDGE_BUSY","Quá nhiều yêu cầu kết nối. Thử lại sau.");
  String token=HexFormat.of().formatHex(random.generateSeed(32));Instant expires=Instant.now().plusSeconds(300);
  grants.put(TerminalBootstrap.hash(token),new Grant(actor,terminal,null,id,expires,session,handle,null,admin,action,null));return new Issued(token,expires,actor);
 }
 /** Internal relay only. The customer never receives this delegation or terminal credentials. */
 public synchronized Issued mintCustomer(UUID id,String terminal,String handle,Long amount,ActionSpec action,String actor,long customerId,HttpSession session){
  var user=users.loadInternal(actor);
  if(id==null||id.equals(new UUID(0,0))||!customer(user,customerId)||!linked(customerId,handle)||db.queryForObject("SELECT COUNT(*) FROM terminals WHERE terminal_id=? AND enabled=1 AND role='QUAY_DICH_VU'",Integer.class,terminal)!=1)throw denied();
  if(action==null){if(amount==null||amount<1||amount>5_000_000)throw denied();}
  else if(amount!=null||!(action.kind().equals("READ_PASS")&&action.scope()==null&&action.start()==null&&action.expectedFee()==null&&action.feeConfirmed()==null||action.kind().equals("PASS")&&action.scope()!=null&&action.scope()>=1&&action.scope()<=3&&action.start()!=null&&Boolean.FALSE.equals(action.feeConfirmed())&&action.expectedFee()!=null&&action.expectedFee()>=0&&action.expectedFee()<=10_000_000))throw denied();
  String table=action==null?"top_up_intents":"travel_intents";
  var old=db.queryForList("SELECT card_handle,created_by,terminal_id FROM "+table+" WHERE id=?",id.toString());
  if(!old.isEmpty()&&(!handle.equals(old.getFirst().get("card_handle"))||!actor.equals(old.getFirst().get("created_by"))||!terminal.equals(old.getFirst().get("terminal_id"))))throw denied();
  grants.entrySet().removeIf(e->!Instant.now().isBefore(e.getValue().expires()));if(grants.size()>=512)throw new IssuanceFailure(429,"BRIDGE_BUSY","Đầu đọc đang bận. Thử lại sau.");
  String token=HexFormat.of().formatHex(random.generateSeed(32));Instant expires=Instant.now().plusSeconds(120);
  grants.put(TerminalBootstrap.hash(token),new Grant(actor,terminal,null,id,expires,session,handle,amount,true,action,customerId));return new Issued(token,expires,actor);
 }
 private boolean customer(UserDetails user,long id){return user instanceof UserStore.AccountPrincipal p&&p.accountId()==id&&user.isEnabled()&&user.getAuthorities().size()==1&&user.getAuthorities().stream().anyMatch(r->r.getAuthority().equals("ROLE_USER"));}
 private boolean linked(long id,String handle){return handle!=null&&db.queryForObject("SELECT COUNT(*) FROM user_cards uc JOIN card_issuances c ON c.card_handle=uc.card_handle WHERE uc.user_id=? AND uc.card_handle=? AND c.status='CONFIRMED'",Integer.class,id,handle)==1;}
 public ActionAuthorization actionAuthorization(Grant g,UUID id){if(g==null||g.action()==null||!g.clientRequest().equals(id))throw denied();return new ActionAuthorization(id,g.actor(),g.terminal(),g.cardHandle(),g.action());}
 public static void bindPin(Grant g,UUID id,String handle,String kind){if(g==null)return;if(g.action()==null||!g.action().kind().equals("PIN")||!g.clientRequest().equals(id)||!g.cardHandle().equals(handle)||!"PIN".equals(kind))throw new IssuanceFailure(403,"BRIDGE_GRANT_DENIED","Quyền đổi PIN không khớp phiếu/thẻ.");}
 public static void bindReset(Grant g,UUID id,String handle){bindReset(g,id,handle,"RESET_PIN");}
 public static void bindReset(Grant g,UUID id,String handle,String kind){if(g==null)return;if(g.action()==null||!g.action().kind().equals(kind)||!g.clientRequest().equals(id)||!g.cardHandle().equals(handle))throw new IssuanceFailure(403,"BRIDGE_GRANT_DENIED","Quyền đặt lại PIN không khớp thẻ/thao tác.");}
 public static void bindPass(Grant g,vn.transport.backend.travel.TravelService.Request r){
  if(g==null)return;var a=g.action();
  if(a==null||!a.kind().equals("PASS")||!g.clientRequest().equals(r.id())||!g.cardHandle().equals(r.cardHandle())||!"RENEW".equals(r.kind())||!Objects.equals(a.scope(),r.route())||!Objects.equals(a.start(),r.requestedStart())||!Objects.equals(a.feeConfirmed(),r.feeConfirmed())||r.pricing()==null||a.expectedFee()==null||a.expectedFee()!=r.pricing().payable())throw new IssuanceFailure(403,"BRIDGE_GRANT_DENIED","Quyền mua vé không khớp thẻ/gói/giá/ngày bắt đầu.");
 }
 public TopUpAuthorization authorization(Grant g){if(g==null||g.cardHandle()==null||g.action()!=null)throw denied();return new TopUpAuthorization(g.clientRequest(),g.actor(),g.terminal(),g.cardHandle(),g.amount());}
 public void bindTopUp(Grant g,UUID id,String handle,long amount){if(g==null)return;if(g.cardHandle()==null||g.action()!=null||!g.clientRequest().equals(id)||!g.cardHandle().equals(handle)||g.amount()!=amount)throw denied();}
 public Grant check(String token,String terminal,String method,String path) {
  if(token==null||!token.matches("[a-f0-9]{64}"))throw denied();var g=grants.get(TerminalBootstrap.hash(token));
  if(g==null||!g.terminal().equals(terminal)||!Instant.now().isBefore(g.expires()))throw denied();
  try {
   var context=(SecurityContext)g.session().getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
   if(context==null||context.getAuthentication()==null||!context.getAuthentication().isAuthenticated()||!context.getAuthentication().getName().equals(g.actor()))throw denied();
   var original=context.getAuthentication().getPrincipal();var current=users.loadInternal(g.actor());
   if(g.customerId()==null?!allowed(current):!customer(current,g.customerId())||!linked(g.customerId(),g.cardHandle()))throw denied();
   if(original instanceof UserStore.AccountPrincipal before&&current instanceof UserStore.AccountPrincipal now&&before.version()!=now.version())throw denied();
   if(g.customerId()!=null&&(!(original instanceof UserStore.AccountPrincipal p)||p.accountId()!=g.customerId()))throw denied();
   if(g.customerId()==null&&g.admin()&&current.getAuthorities().stream().noneMatch(r->r.getAuthority().equals("ROLE_ADMIN")))throw denied();
  }catch(IllegalStateException e){throw denied();}
  if(g.customerId()!=null){
   String root="/api/v1/terminal/"+(g.action()==null?"top-ups/":"travel-intents/")+g.clientRequest();
   boolean read=g.action()!=null&&g.action().kind().equals("READ_PASS");
   boolean permitted=read?(method.equals("GET")&&Set.of("/api/v1/terminal/bridge/action-authorizations/"+g.clientRequest(),"/api/v1/terminal/pricing").contains(path)||method.equals("POST")&&path.equals("/api/v1/terminal/bridge/pass-read-authorizations/"+g.clientRequest()))
    :method.equals("GET")&&Set.of(root,"/api/v1/terminal/bridge/"+(g.action()==null?"top-up-authorizations/":"action-authorizations/")+g.clientRequest()).contains(path)
    ||method.equals("POST")&&Set.of("/api/v1/terminal/"+(g.action()==null?"top-ups":"travel-intents")+"/counter",root+"/authorize",root+"/counter-confirm",root+"/uncertain",root+"/begin-write",root+"/discard").contains(path);
   if(!permitted)throw denied();return g;
  }
  if(g.action()!=null){
   String auth="/api/v1/terminal/bridge/action-authorizations/"+g.clientRequest();
   if(g.action().kind().equals("READ_CARD")){if(!method.equals("GET")||!path.equals(auth))throw denied();return g;}
   String kind=g.action().kind();boolean prepared=Set.of("PROFILE","PHOTO").contains(kind);String root="/api/v1/terminal/"+(Set.of("PIN","RESET_PIN","UNLOCK_PIN","PROFILE","PHOTO").contains(kind)?"card-operations/":"travel-intents/")+g.clientRequest();
   boolean permitted=method.equals("GET")&&path.equals(auth)
    ||method.equals("GET")&&Set.of("READ_PASS","PASS").contains(kind)&&path.equals("/api/v1/terminal/pricing")
    ||!kind.equals("READ_PASS")&&(method.equals("GET")&&(path.equals(root)||kind.equals("PHOTO")&&path.equals(root+"/photo"))||method.equals("POST")&&(path.equals(root+"/confirm")||prepared&&path.equals(root+"/claim")||kind.equals("PASS")&&path.equals(root+"/uncertain")||!prepared&&path.equals("/api/v1/terminal/"+(kind.equals("PIN")?"card-operations":"travel-intents"))));
   if((prepared||Set.of("RESET_PIN","UNLOCK_PIN").contains(kind))&&method.equals("POST")&&(path.equals(root+"/counter-authorize")||path.equals(root+"/counter-confirm")||Set.of("RESET_PIN","UNLOCK_PIN").contains(kind)&&path.equals("/api/v1/terminal/card-operations/counter")))permitted=true;
   if(kind.equals("READ_PASS")&&method.equals("POST")&&path.equals("/api/v1/terminal/bridge/pass-read-authorizations/"+g.clientRequest()))permitted=true;
   if(kind.equals("PASS")&&method.equals("POST")&&(path.equals("/api/v1/terminal/travel-intents/counter")||path.equals(root+"/authorize")||path.equals(root+"/counter-confirm")))permitted=true;
   // Reset grants cannot invoke legacy PIN confirmation or unrelated travel APIs.
   if(Set.of("RESET_PIN","UNLOCK_PIN").contains(kind))permitted=method.equals("GET")&&(path.equals(auth)||path.equals(root))||method.equals("POST")&&(path.equals(root+"/counter-authorize")||path.equals(root+"/counter-confirm")||path.equals("/api/v1/terminal/card-operations/counter"));
   if(!kind.equals("READ_PASS")&&method.equals("POST")&&Set.of(root+"/begin-write",root+"/discard").contains(path))permitted=true;
   if(!permitted)throw denied();return g;
  }
  if(g.cardHandle()!=null){
   String root="/api/v1/terminal/top-ups/"+g.clientRequest();
   boolean permitted=method.equals("GET")&&(path.equals(root)||path.equals("/api/v1/terminal/bridge/top-up-authorizations/"+g.clientRequest()))
    ||method.equals("POST")&&Set.of("/api/v1/terminal/top-ups","/api/v1/terminal/top-ups/counter",root+"/authorize",root+"/counter-confirm",root+"/confirm",root+"/uncertain",root+"/begin-write",root+"/discard").contains(path);
   if(!permitted)throw denied();return g;
  }
  String root="/api/v1/terminal/issuances/"+g.issuance();
  boolean permitted=method.equals("GET")&&(path.equals(root+"/request")||path.equals(root+"/credit-authority")||path.equals(root+"/reissue")||path.equals("/api/v1/terminal/issuances/by-client/"+g.clientRequest()))
   ||method.equals("POST")&&Set.of(root+"/claim",root+"/confirm",root+"/uncertain",root+"/credit-enrollment",root+"/discard",root+"/reissue-authorize",root+"/reissue-confirm").contains(path);
  if(!permitted) {
   var ids=db.queryForList("SELECT photo_operation_id FROM card_issuances WHERE id=? AND created_by=? AND terminal_id=?",String.class,g.issuance().toString(),g.actor(),terminal);
   if(!ids.isEmpty()&&ids.getFirst()!=null){String photo="/api/v1/terminal/card-operations/"+ids.getFirst();permitted=method.equals("GET")&&Set.of(photo,photo+"/photo").contains(path)||method.equals("POST")&&Set.of(photo+"/claim",photo+"/confirm",photo+"/begin-write",photo+"/discard").contains(path);}
  }
  if(!permitted)throw denied();return g;
 }
 public void revoke(String token){if(token!=null)grants.remove(TerminalBootstrap.hash(token));}
 private IssuanceFailure denied(){return new IssuanceFailure(403,"BRIDGE_GRANT_DENIED","Quyền kết nối hết hạn, sai phiếu/quầy hoặc phiên web đã kết thúc.");}
}
