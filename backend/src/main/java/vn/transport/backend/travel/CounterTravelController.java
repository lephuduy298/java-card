package vn.transport.backend.travel;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import vn.transport.backend.bridge.BridgeGrants;
import vn.transport.backend.issuance.IssuanceFailure;
import vn.transport.backend.wallet.CounterTravelAuthority;

@RestController @RequestMapping("/api/v1/terminal")
public class CounterTravelController {
 private final CounterTravelAuthority authority;private final TravelService travel;
 public CounterTravelController(CounterTravelAuthority authority,TravelService travel){this.authority=authority;this.travel=travel;}
 private boolean admin(Authentication a){return a.getAuthorities().stream().anyMatch(r->r.getAuthority().equals("ROLE_ADMIN"));}
 private void staff(Authentication a){if(a==null||a.getAuthorities().stream().noneMatch(r->r.getAuthority().equals("ROLE_ADMIN")))throw new IssuanceFailure(403,"STAFF_REQUIRED","Cần phiên web được cấp quyền.");}
 public record Context(String contextHex){}
 @PostMapping("/bridge/pass-read-authorizations/{id}") public Object read(@PathVariable UUID id,@RequestBody Context r,Authentication a,@RequestAttribute("terminalId")String terminal,@RequestAttribute("bridgeGrant")BridgeGrants.Grant grant){
  staff(a);if(grant.action()==null||!grant.action().kind().equals("READ_PASS")||!grant.clientRequest().equals(id))throw new IssuanceFailure(403,"INVALID_GRANT","Quyền đọc vé không hợp lệ.");return authority.readAuthorization(id,grant.cardHandle(),r.contextHex(),a.getName(),terminal,admin(a));
 }
 @PostMapping("/travel-intents/counter") public Object reserve(@RequestBody TravelService.Request r,Authentication a,@RequestAttribute("terminalId")String terminal,@RequestAttribute(value="bridgeGrant",required=false)BridgeGrants.Grant grant){staff(a);BridgeGrants.bindPass(grant,r);return travel.reserveCounter(r,a.getName(),terminal,admin(a));}
 @PostMapping("/travel-intents/{id}/authorize") public Object authorize(@PathVariable UUID id,@RequestBody Context r,Authentication a,@RequestAttribute("terminalId")String terminal){staff(a);return authority.authorize(id,r.contextHex(),a.getName(),terminal,admin(a));}
 public record Proof(String proofHex){}
 @PostMapping("/travel-intents/{id}/counter-confirm") public Object confirm(@PathVariable UUID id,@RequestBody Proof r,Authentication a,@RequestAttribute("terminalId")String terminal){staff(a);return authority.confirm(id,r.proofHex(),a.getName(),terminal,admin(a));}
}
