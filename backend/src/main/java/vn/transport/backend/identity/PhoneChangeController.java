package vn.transport.backend.identity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import vn.transport.backend.maintenance.MaintenanceService;

@RestController @RequestMapping("/api/v1/admin/cards/{handle}/phone-changes")
public class PhoneChangeController {
    private final PhoneChanges changes;
    public PhoneChangeController(PhoneChanges changes){this.changes=changes;}
    @PostMapping public MaintenanceService.Operation prepare(@PathVariable String handle,@RequestBody PhoneChanges.Request request,Authentication auth){return changes.prepare(handle,request,auth.getName());}
}
