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
 @PostMapping("/grants") public BridgeGrants.Issued mint(@RequestBody Request r,Authentication a,HttpSession session){
  if(a.getAuthorities().stream().noneMatch(x->x.getAuthority().equals("ROLE_ADMIN")||x.getAuthority().equals("ROLE_OPERATOR")))throw new IssuanceFailure(403,"ACCESS_DENIED","Cần quyền phát hành.");
  return grants.mint(r.issuanceId(),r.terminalId(),a.getName(),session);
 }
}
