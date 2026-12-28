package vn.transport.backend.travel;
import java.util.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.transport.backend.wallet.TopUpService;
@RestController @RequestMapping("/api/v1")
public class TravelController {
 private final TravelService service;private final TopUpService wallets;private final JdbcTemplate db;private final vn.transport.backend.pricing.PricingService pricing;
 public TravelController(TravelService service,TopUpService wallets,JdbcTemplate db,vn.transport.backend.pricing.PricingService pricing){this.service=service;this.wallets=wallets;this.db=db;this.pricing=pricing;}
 private boolean has(Authentication a,String role){return a.getAuthorities().stream().anyMatch(r->r.getAuthority().equals("ROLE_"+role));}
 @PostMapping("/terminal/travel-intents") public Object reserve(@RequestBody TravelService.Request r,Authentication a,@RequestAttribute("terminalId")String t,@RequestAttribute(value="bridgeGrant",required=false)vn.transport.backend.bridge.BridgeGrants.Grant grant){vn.transport.backend.bridge.BridgeGrants.bindPass(grant,r);return service.reserveSelfService(r,a.getName(),t,has(a,"ADMIN")||vn.transport.backend.issuance.TerminalCredentialFilter.isDevice(a));}
 @GetMapping("/terminal/travel-intents/{id}") public Object read(@PathVariable UUID id,Authentication a,@RequestAttribute("terminalId")String t){return service.owned(id,a.getName(),t,has(a,"ADMIN"));}
 @PostMapping("/terminal/travel-intents/{id}/confirm")public Object confirm(@PathVariable UUID id,@RequestBody TravelService.Receipt r,Authentication a,@RequestAttribute("terminalId")String t){return service.confirm(id,r,a.getName(),t,has(a,"ADMIN"));}
 @PostMapping("/terminal/travel-intents/{id}/uncertain")public Object uncertain(@PathVariable UUID id,Authentication a,@RequestAttribute("terminalId")String t){return service.uncertain(id,a.getName(),t,has(a,"ADMIN"));}
 @GetMapping("/terminal/context")public Object context(@RequestAttribute("terminalId")String t,Authentication a){return db.queryForObject("SELECT terminal_id AS terminalId,name,role FROM terminals WHERE terminal_id=?",(r,n)->Map.of("terminalId",r.getString(1),"name",r.getString(2),"role",r.getString(3),"actor",a.getName()),t);}
 @GetMapping("/cards/by-handle/{handle}/travel")public Object history(@PathVariable String handle,Authentication a){if(!has(a,"ADMIN"))throw new vn.transport.backend.issuance.IssuanceFailure(403,"ACCESS_DENIED","Cần quyền quản trị.");wallets.scope(handle,a.getName(),true);var m=new LinkedHashMap<String,Object>();m.put("snapshot",service.snapshot(handle));m.put("transactions",service.list(handle));return m;}
 @GetMapping("/catalog")public Object catalog(){return pricing.catalog();}
}
