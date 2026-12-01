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
 public record Grant(String actor,String terminal,UUID issuance,UUID clientRequest,Instant expires,HttpSession session) { }
 public record Issued(String token,Instant expiresAt,String actor) { }
 private final Map<String,Grant> grants=new ConcurrentHashMap<>();private final SecureRandom random=new SecureRandom();
 private final IssuanceService issuance;private final UserStore users;private final JdbcTemplate db;
 public BridgeGrants(IssuanceService issuance,UserStore users,JdbcTemplate db){this.issuance=issuance;this.users=users;this.db=db;}
 public synchronized Issued mint(UUID id,String terminal,String actor,HttpSession session) {
  if(id==null||terminal==null||!terminal.matches("[A-Z0-9_-]{3,64}"))throw denied();
  var user=users.loadUserByUsername(actor);if(!allowed(user))throw denied();
  if(db.queryForObject("SELECT COUNT(*) FROM terminals WHERE terminal_id=? AND enabled=1 AND role='QUAY_DICH_VU'",Integer.class,terminal)!=1)throw denied();
  var card=issuance.preview(id,actor,terminal);
  grants.entrySet().removeIf(e->e.getValue().expires().isBefore(Instant.now()));
  if(grants.size()>=512)throw new IssuanceFailure(429,"BRIDGE_BUSY","Quá nhiều yêu cầu kết nối. Thử lại sau.");
  String token=HexFormat.of().formatHex(random.generateSeed(32));Instant expires=Instant.now().plusSeconds(300);
  grants.put(TerminalBootstrap.hash(token),new Grant(actor,terminal,id,UUID.fromString(card.clientRequestId()),expires,session));
  return new Issued(token,expires,actor);
 }
 private boolean allowed(UserDetails user){return user.isEnabled()&&user.getAuthorities().stream().anyMatch(r->Set.of("ROLE_ADMIN","ROLE_OPERATOR").contains(r.getAuthority()));}
 public Grant check(String token,String terminal,String method,String path) {
  if(token==null||!token.matches("[a-f0-9]{64}"))throw denied();var g=grants.get(TerminalBootstrap.hash(token));
  if(g==null||!g.terminal().equals(terminal)||!Instant.now().isBefore(g.expires()))throw denied();
  try {
   var context=(SecurityContext)g.session().getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
   if(context==null||context.getAuthentication()==null||!context.getAuthentication().isAuthenticated()||!context.getAuthentication().getName().equals(g.actor())||!allowed(users.loadUserByUsername(g.actor())))throw denied();
  }catch(IllegalStateException e){throw denied();}
  String root="/api/v1/terminal/issuances/"+g.issuance();
  boolean permitted=method.equals("GET")&&(path.equals(root+"/request")||path.equals("/api/v1/terminal/issuances/by-client/"+g.clientRequest()))
   ||method.equals("POST")&&Set.of(root+"/claim",root+"/confirm",root+"/uncertain").contains(path);
  if(!permitted) {
   var ids=db.queryForList("SELECT photo_operation_id FROM card_issuances WHERE id=? AND created_by=? AND terminal_id=?",String.class,g.issuance().toString(),g.actor(),terminal);
   if(!ids.isEmpty()&&ids.getFirst()!=null){String photo="/api/v1/terminal/card-operations/"+ids.getFirst();permitted=method.equals("GET")&&Set.of(photo,photo+"/photo").contains(path)||method.equals("POST")&&Set.of(photo+"/claim",photo+"/confirm").contains(path);}
  }
  if(!permitted)throw denied();return g;
 }
 public void revoke(String token){if(token!=null)grants.remove(TerminalBootstrap.hash(token));}
 private IssuanceFailure denied(){return new IssuanceFailure(403,"BRIDGE_GRANT_DENIED","Quyền kết nối hết hạn, sai phiếu/quầy hoặc phiên web đã kết thúc.");}
}
