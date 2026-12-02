package vn.transport.backend.management;
import java.util.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
@RestController @RequestMapping("/api/v1")
public class W2Controller {
 private final W2Service service;
 public W2Controller(W2Service service){this.service=service;}
 @GetMapping("/transactions") public Object transactions(@RequestParam Map<String,String> f,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="20")int size,Authentication a){return service.transactions(f,page,size,a);}
 @GetMapping("/transactions/export") public ResponseEntity<String> export(@RequestParam Map<String,String> f,Authentication a){return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv;charset=UTF-8")).header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=transactions.csv").body(service.export(f,a));}
 @GetMapping("/reports/summary") public Object summary(@RequestParam Map<String,String> f,Authentication a){return service.summary(f,a);}
 @GetMapping("/reconciliation") public Object reconciliation(@RequestParam Map<String,String> f,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="20")int size,Authentication a){return service.reconciliation(f,page,size,a);}
 @PostMapping("/reconciliation/requests") public Object request(@RequestBody W2Service.ReconRequest r,Authentication a){return service.request(r,a);}
 @GetMapping("/terminal/reconciliation-requests") public Object terminalRequests(@RequestAttribute("terminalId")String terminal,Authentication a){return service.terminalRequests(terminal,a);}
 @GetMapping("/audit-logs") public Object audits(@RequestParam Map<String,String> f,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="20")int size,Authentication a){return service.audits(f,page,size,a);}
 @GetMapping("/cards/{id}/management") public Object management(@PathVariable UUID id,Authentication a){return service.management(id,a);}
 @PatchMapping("/cards/{id}/management") public Object management(@PathVariable UUID id,@RequestBody W2Service.Management r,Authentication a){return service.management(id,r,a);}
 @GetMapping("/admin/terminals") public Object terminals(@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="20")int size,Authentication a){return service.terminals(page,size,a);}
 @PostMapping("/admin/terminals") public Object terminal(@RequestBody W2Service.Terminal r,Authentication a){return service.createTerminal(r,a);}
 @PatchMapping("/admin/terminals/{id}") public Object terminal(@PathVariable String id,@RequestBody W2Service.Terminal r,Authentication a){return service.patchTerminal(id,r,a);}
 @PostMapping("/admin/users") public Object user(@RequestBody W2Service.NewUser r,Authentication a){return service.createUser(r,a);}
 @PatchMapping("/admin/users/{id}") public Object user(@PathVariable long id,@RequestBody W2Service.EditUser r,Authentication a){return service.patchUser(id,r,a);}
}
