package vn.transport.backend.maintenance;

import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import vn.transport.backend.issuance.IssuanceFailure;
import vn.transport.backend.bridge.BridgeGrants;
import vn.transport.backend.wallet.CounterMaintenanceAuthority;

@RestController @RequestMapping("/api/v1")
public class CounterMaintenanceController {
 private final MaintenanceService operations;private final CounterMaintenanceAuthority authority;
 public CounterMaintenanceController(MaintenanceService operations,CounterMaintenanceAuthority authority){this.operations=operations;this.authority=authority;}
 private boolean admin(Authentication a){return a.getAuthorities().stream().anyMatch(r->r.getAuthority().equals("ROLE_ADMIN"));}
 private void staff(Authentication a){if(a==null||a.getAuthorities().stream().noneMatch(r->r.getAuthority().equals("ROLE_ADMIN")))throw new IssuanceFailure(403,"STAFF_REQUIRED","Cần phiên quản trị đang đăng nhập.");}
 @PostMapping("/card-operations/counter") public MaintenanceService.Operation prepare(@RequestBody MaintenanceService.Request r,Authentication a){staff(a);if(!"PROFILE".equals(r.kind()))throw new IssuanceFailure(400,"INVALID_KIND","Chỉ cập nhật thông tin thẻ.");return operations.reserveCounter(r,a.getName(),null,admin(a));}
 @PostMapping("/card-photo-requests/counter") public MaintenanceService.Operation photo(@RequestBody MaintenanceService.PhotoRequest r,Authentication a){staff(a);return operations.prepareCounterPhoto(r,a.getName(),admin(a));}
 @PostMapping("/terminal/card-operations/counter") public MaintenanceService.Operation reset(@RequestBody MaintenanceService.Request r,Authentication a,@RequestAttribute("terminalId")String terminal,@RequestAttribute(value="bridgeGrant",required=false)BridgeGrants.Grant grant){
  staff(a);if(!java.util.Set.of("RESET_PIN","UNLOCK_PIN").contains(java.util.Objects.toString(r.kind(),"")))throw new IssuanceFailure(400,"INVALID_KIND","Chỉ mở khóa hoặc mở khóa và đặt lại PIN.");BridgeGrants.bindReset(grant,r.id(),r.cardHandle(),r.kind());return operations.reserveCounter(r,a.getName(),terminal,admin(a));
 }
 public record Context(String contextHex){}
 @PostMapping("/terminal/card-operations/{id}/counter-authorize") public Object authorize(@PathVariable UUID id,@RequestBody Context r,Authentication a,@RequestAttribute("terminalId")String terminal){staff(a);return authority.authorize(id,r.contextHex(),a.getName(),terminal,admin(a));}
 public record Proof(String proofHex){}
 @PostMapping("/terminal/card-operations/{id}/counter-confirm") public Object confirm(@PathVariable UUID id,@RequestBody Proof r,Authentication a,@RequestAttribute("terminalId")String terminal){staff(a);return authority.confirm(id,r.proofHex(),a.getName(),terminal);}
}
