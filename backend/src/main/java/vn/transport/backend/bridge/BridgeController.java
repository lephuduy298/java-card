package vn.transport.backend.bridge;
import java.util.UUID;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import vn.transport.backend.issuance.IssuanceFailure;
@RestController @RequestMapping("/api/v1/bridge")
public class BridgeController {
 private final BridgeGrants grants;
 public BridgeController(BridgeGrants grants){this.grants=grants;}
 public record Request(UUID issuanceId,String terminalId) { }
 public record TopUpRequest(UUID requestId,String terminalId,String cardHandle,Long amount) { }
 public record ActionRequest(UUID requestId,String terminalId,String cardHandle,BridgeGrants.ActionSpec action) { }
 @PostMapping("/action-grants") public BridgeGrants.Issued mintAction(@RequestBody ActionRequest r,Authentication a,HttpSession session){
  if(a.getAuthorities().stream().noneMatch(x->x.getAuthority().equals("ROLE_ADMIN")))throw new IssuanceFailure(403,"ACCESS_DENIED","Cần quyền thao tác thẻ.");
  return grants.mintAction(r.requestId(),r.terminalId(),r.cardHandle(),r.action(),a.getName(),session);
 }
 @PostMapping("/top-up-grants") public BridgeGrants.Issued mintTopUp(@RequestBody TopUpRequest r,Authentication a,HttpSession session){
  if(a.getAuthorities().stream().noneMatch(x->x.getAuthority().equals("ROLE_ADMIN")))throw new IssuanceFailure(403,"ACCESS_DENIED","Cần quyền nạp tiền.");
  return grants.mintTopUp(r.requestId(),r.terminalId(),r.cardHandle(),r.amount(),a.getName(),session);
 }
 @PostMapping("/grants") public BridgeGrants.Issued mint(@RequestBody Request r,Authentication a,HttpSession session){
  if(a.getAuthorities().stream().noneMatch(x->x.getAuthority().equals("ROLE_ADMIN")))throw new IssuanceFailure(403,"ACCESS_DENIED","Cần quyền phát hành.");
  return grants.mint(r.issuanceId(),r.terminalId(),a.getName(),session);
 }
}
