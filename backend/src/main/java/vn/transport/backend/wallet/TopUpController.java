package vn.transport.backend.wallet;

import java.util.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import vn.transport.backend.issuance.IssuanceFailure;
import vn.transport.backend.bridge.BridgeGrants;

@RestController @RequestMapping("/api/v1")
public class TopUpController {
 private final TopUpService service;private final BridgeGrants grants;private final CounterTopUpAuthority authority;
 public TopUpController(TopUpService service,BridgeGrants grants,CounterTopUpAuthority authority) {this.service=service;this.grants=grants;this.authority=authority;}
 private void staff(Authentication a){writer(a);}
 @PostMapping("/terminal/top-ups/counter") public TopUpService.Intent reserveCounter(@RequestBody TopUpService.Request r,Authentication a,@RequestAttribute("terminalId") String terminal,@RequestAttribute(value="bridgeGrant",required=false)BridgeGrants.Grant grant){
  staff(a);if(r.id()==null||r.amount()==null)throw new IssuanceFailure(400,"INVALID_REQUEST","Thiếu thông tin nạp tiền.");if(grant!=null)grants.bindTopUp(grant,r.id(),r.cardHandle(),r.amount());return authority.reserve(r,a.getName(),terminal,has(a,"ADMIN"),has(a,"ADMIN")||vn.transport.backend.issuance.TerminalCredentialFilter.isDevice(a));
 }
 public record Context(String contextHex){}
 @PostMapping("/terminal/top-ups/{id}/authorize") public CounterTopUpAuthority.Authorization authorize(@PathVariable UUID id,@RequestBody Context r,Authentication a,@RequestAttribute("terminalId") String terminal){staff(a);return authority.authorize(id,r.contextHex(),a.getName(),terminal,has(a,"ADMIN"));}
 public record Proof(String proofHex){}
 @PostMapping("/terminal/top-ups/{id}/counter-confirm") public TopUpService.Intent confirmCounter(@PathVariable UUID id,@RequestBody Proof r,Authentication a,@RequestAttribute("terminalId") String terminal){staff(a);return authority.confirm(id,r.proofHex(),a.getName(),terminal,has(a,"ADMIN"));}
 private boolean has(Authentication a,String role) {return a!=null&&a.getAuthorities().stream().anyMatch(r->r.getAuthority().equals("ROLE_"+role));}
 private void writer(Authentication a) {if(!has(a,"ADMIN")&&!vn.transport.backend.issuance.TerminalCredentialFilter.isDevice(a))throw new IssuanceFailure(403,"ACCESS_DENIED","Cần quyền quầy.");}
 @GetMapping("/cards/by-handle/{handle}/wallet") public Object read(@PathVariable String handle,Authentication a) {
  if(!has(a,"ADMIN"))throw new IssuanceFailure(403,"ACCESS_DENIED","Không có quyền xem ví.");
  service.scope(handle,a.getName(),true);
  return new TopUpService.History(service.snapshot(handle),service.list(handle),"TERMINAL_REPORTED");
 }
 @PostMapping("/terminal/top-ups") public TopUpService.Intent reserve(@RequestBody TopUpService.Request r,Authentication a,@RequestAttribute("terminalId") String terminal,@RequestAttribute(value="bridgeGrant",required=false)BridgeGrants.Grant grant) {
  if(grant!=null){if(r.amount()==null)throw new IssuanceFailure(400,"INVALID_AMOUNT","Thiếu số tiền.");grants.bindTopUp(grant,r.id(),r.cardHandle(),r.amount());}
  writer(a);return service.reserve(r,a.getName(),terminal,has(a,"ADMIN"),has(a,"ADMIN")||vn.transport.backend.issuance.TerminalCredentialFilter.isDevice(a));
 }
 @GetMapping("/terminal/top-ups/{id}") public TopUpService.Intent lookup(@PathVariable UUID id,Authentication a,@RequestAttribute("terminalId") String terminal) {
  writer(a);return service.owned(id,a.getName(),terminal,has(a,"ADMIN"));
 }
 @PostMapping("/terminal/top-ups/{id}/confirm") public TopUpService.Intent confirm(@PathVariable UUID id,@RequestBody TopUpService.Receipt receipt,Authentication a,@RequestAttribute("terminalId") String terminal,@RequestAttribute(value="bridgeGrant",required=false)BridgeGrants.Grant grant) {
  if(grant!=null){if(receipt.amount()==null)throw new IssuanceFailure(400,"INVALID_AMOUNT","Thiếu số tiền.");grants.bindTopUp(grant,receipt.id(),receipt.cardHandle(),receipt.amount());}
  writer(a);return service.confirm(id,receipt,a.getName(),terminal,has(a,"ADMIN"));
 }
 @PostMapping("/terminal/top-ups/{id}/uncertain") public TopUpService.Intent uncertain(@PathVariable UUID id,Authentication a,@RequestAttribute("terminalId") String terminal) {
  writer(a);return service.uncertain(id,a.getName(),terminal,has(a,"ADMIN"));
 }
}
