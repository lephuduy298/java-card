package vn.transport.backend.issuance;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
public class CardAttemptController {
 private final CardAttempts attempts;
 public CardAttemptController(CardAttempts attempts){this.attempts=attempts;}
 @GetMapping("/api/v1/card-attempts/by-card/{handle}") public Object pending(@PathVariable String handle,Authentication a){if(a==null||a.getAuthorities().stream().noneMatch(r->r.getAuthority().equals("ROLE_ADMIN")))throw new IssuanceFailure(403,"STAFF_REQUIRED","Cần phiên web được cấp quyền.");return attempts.pending(handle,a.getName(),true);}
 @PostMapping("/api/v1/terminal/{kind:top-ups|travel-intents|card-operations}/{id}/begin-write") public Object begin(@PathVariable String kind,@PathVariable UUID id,Authentication a,@RequestAttribute("terminalId")String terminal){return attempts.begin(kind,id,a.getName(),terminal);}
 @PostMapping("/api/v1/terminal/{kind:top-ups|travel-intents|card-operations}/{id}/discard") public Object discard(@PathVariable String kind,@PathVariable UUID id,Authentication a,@RequestAttribute("terminalId")String terminal){return attempts.discard(kind,id,a.getName(),terminal);}
 @PostMapping("/api/v1/card-attempts/{kind:top-ups|travel-intents|card-operations}/{id}/discard") public Object discardWeb(@PathVariable String kind,@PathVariable UUID id,Authentication a){if(a==null||a.getAuthorities().stream().noneMatch(r->r.getAuthority().equals("ROLE_ADMIN")))throw new IssuanceFailure(403,"STAFF_REQUIRED","Cần phiên web được cấp quyền.");return attempts.discard(kind,id,a.getName(),null);}
}
