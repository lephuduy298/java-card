package vn.transport.backend.travel;
import java.util.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.transport.backend.wallet.TopUpService;
@RestController @RequestMapping("/api/v1")
public class TravelController {
 private final TravelService service;private final TopUpService wallets;private final JdbcTemplate db;
 public TravelController(TravelService service,TopUpService wallets,JdbcTemplate db){this.service=service;this.wallets=wallets;this.db=db;}
 private boolean has(Authentication a,String role){return a.getAuthorities().stream().anyMatch(r->r.getAuthority().equals("ROLE_"+role));}
 @PostMapping("/terminal/travel-intents") public Object reserve(@RequestBody TravelService.Request r,Authentication a,@RequestAttribute("terminalId")String t){return service.reserve(r,a.getName(),t,has(a,"ADMIN")||vn.transport.backend.issuance.TerminalCredentialFilter.isDevice(a));}
 @GetMapping("/terminal/travel-intents/{id}") public Object read(@PathVariable UUID id,Authentication a,@RequestAttribute("terminalId")String t){return service.owned(id,a.getName(),t,has(a,"ADMIN"));}
 @PostMapping("/terminal/travel-intents/{id}/confirm")public Object confirm(@PathVariable UUID id,@RequestBody TravelService.Receipt r,Authentication a,@RequestAttribute("terminalId")String t){return service.confirm(id,r,a.getName(),t,has(a,"ADMIN"));}
 @PostMapping("/terminal/travel-intents/{id}/uncertain")public Object uncertain(@PathVariable UUID id,Authentication a,@RequestAttribute("terminalId")String t){return service.uncertain(id,a.getName(),t,has(a,"ADMIN"));}
 @GetMapping("/terminal/context")public Object context(@RequestAttribute("terminalId")String t,Authentication a){return db.queryForObject("SELECT terminal_id AS terminalId,name,role FROM terminals WHERE terminal_id=?",(r,n)->Map.of("terminalId",r.getString(1),"name",r.getString(2),"role",r.getString(3),"actor",a.getName()),t);}
 @GetMapping("/cards/by-handle/{handle}/travel")public Object history(@PathVariable String handle,Authentication a){wallets.scope(handle,a.getName(),has(a,"ADMIN")||has(a,"AUDITOR"));if(has(a,"AUDITOR")&&!has(a,"ADMIN"))return Map.of("masked",true);var m=new LinkedHashMap<String,Object>();m.put("snapshot",service.snapshot(handle));m.put("transactions",service.list(handle));return m;}
 @GetMapping("/catalog")public Object catalog(){return Map.of("version","DEMO-1","routes",List.of(route(1,"B01","Xe buýt B01",8000),route(2,"M01","Tàu điện M01",15000)),"passProducts",List.of(product(1,"B01"),product(2,"M01"),product(3,"B01 và M01")));}
 private Object route(int id,String code,String name,int fare){return Map.of("id",id,"code",code,"name",name,"baseFare",fare,"stations",List.of(Map.of("id",1,"name","Trạm 1"),Map.of("id",2,"name","Trạm 2"),Map.of("id",3,"name","Trạm 3")));}
 private Object product(int scope,String name){return Map.of("scope",scope,"name",name,"days",30,"fee",TravelPolicy.fee(scope));}
}
