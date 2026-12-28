package vn.transport.backend.maintenance;
import java.util.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import vn.transport.backend.issuance.IssuanceFailure;
@RestController @RequestMapping("/api/v1")
public class MaintenanceController {
 private final MaintenanceService service;
 public MaintenanceController(MaintenanceService s) { service=s; }
 private boolean has(Authentication a,String role) { return a.getAuthorities().stream().anyMatch(r->r.getAuthority().equals("ROLE_"+role)); }
 private void writer(Authentication a) { if(!has(a,"ADMIN"))throw new IssuanceFailure(403,"ACCESS_DENIED","Cần quyền quầy."); }
 @GetMapping("/cards/by-handle/{handle}/maintenance") public Map<String,Object> read(@PathVariable String handle,Authentication a) {
  writer(a);service.scope(handle,a.getName(),true);
  return Map.of("snapshot",service.snapshot(handle),"operations",service.list(handle),"evidenceLevel","TERMINAL_REPORTED");
 }
 @PostMapping("/card-operations") public MaintenanceService.Operation web(@RequestBody MaintenanceService.Request r,Authentication a) {writer(a);if(!"PROFILE".equals(r.kind()))throw new IssuanceFailure(400,"INVALID_REQUEST","Dùng chức năng tải ảnh để tạo phiếu ảnh.");return service.reserve(r,a.getName(),null,has(a,"ADMIN"),true);}
 @PostMapping("/card-photo-requests") public MaintenanceService.Operation photo(@RequestBody MaintenanceService.PhotoRequest r,Authentication a) {writer(a);return service.preparePhoto(r,a.getName(),has(a,"ADMIN"));}
 @GetMapping("/terminal/card-operations/{id}/photo") public Map<String,Object> payload(@PathVariable UUID id,Authentication a,@RequestAttribute("terminalId") String t) {
  return Map.of("photoBase64",Base64.getEncoder().encodeToString(service.requestPhoto(id,a.getName(),t)));
 }
 @GetMapping("/terminal/card-operation-requests") public List<MaintenanceService.Operation> queue(Authentication a,@RequestAttribute("terminalId") String t) {return service.queue(a.getName(),t);}
 @PostMapping("/terminal/card-operations") public MaintenanceService.Operation reserve(@RequestBody MaintenanceService.Request r,Authentication a,@RequestAttribute("terminalId") String t,@RequestAttribute(value="bridgeGrant",required=false)vn.transport.backend.bridge.BridgeGrants.Grant grant) {vn.transport.backend.bridge.BridgeGrants.bindPin(grant,r.id(),r.cardHandle(),r.kind());return service.reserve(r,a.getName(),t,has(a,"ADMIN")||vn.transport.backend.issuance.TerminalCredentialFilter.isDevice(a),false);}
 @PostMapping("/terminal/card-photo-requests") public MaintenanceService.Operation terminalPhoto(@RequestBody MaintenanceService.PhotoRequest r,Authentication a,@RequestAttribute("terminalId")String t){if(!vn.transport.backend.issuance.TerminalCredentialFilter.isDevice(a))writer(a);return service.prepareTerminalPhoto(r,a.getName(),t,has(a,"ADMIN")||vn.transport.backend.issuance.TerminalCredentialFilter.isDevice(a));}
 @PostMapping("/terminal/card-operations/{id}/claim") public MaintenanceService.Operation claim(@PathVariable UUID id,Authentication a,@RequestAttribute("terminalId") String t) {return service.claim(id,a.getName(),t,has(a,"ADMIN"));}
 @GetMapping("/terminal/card-operations/{id}") public MaintenanceService.Operation lookup(@PathVariable UUID id,Authentication a,@RequestAttribute("terminalId") String t) {return service.owned(id,a.getName(),t);}
 @PostMapping("/terminal/card-operations/{id}/confirm") public MaintenanceService.Operation confirm(@PathVariable UUID id,@RequestBody MaintenanceService.Observation v,Authentication a,@RequestAttribute("terminalId") String t) {return service.confirm(id,v,a.getName(),t);}
}
