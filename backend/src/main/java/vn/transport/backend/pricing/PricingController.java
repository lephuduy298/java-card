package vn.transport.backend.pricing;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1")
public class PricingController {
 private final PricingService service;
 public PricingController(PricingService service){this.service=service;}
 @GetMapping({"/pricing","/terminal/pricing"})public Object current(){return service.current();}
 @PutMapping("/admin/pricing")public Object update(@RequestBody PricingService.Policy policy,Authentication actor){return service.update(policy,actor.getName());}
}
