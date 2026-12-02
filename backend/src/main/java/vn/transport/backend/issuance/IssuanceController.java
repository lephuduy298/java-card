package vn.transport.backend.issuance;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1")
public class IssuanceController {
    private final IssuanceService service;
    public IssuanceController(IssuanceService service) { this.service=service; }
    public record Reserve(@NotNull UUID clientRequestId,@NotBlank String fullName,@NotNull LocalDate birthDate,@NotNull @Min(0) @Max(3) Integer priorityCode) { }
    @PostMapping("/terminal/issuances") public IssuanceService.Card reserve(@Valid @RequestBody Reserve r,Authentication auth,@RequestAttribute("terminalId") String terminal) {
        return service.reserve(r.clientRequestId(),r.fullName(),r.birthDate(),r.priorityCode(),auth.getName(),terminal);
    }
    @GetMapping("/terminal/issuances/by-client/{id}") public IssuanceService.Card byClient(@PathVariable UUID id,Authentication auth,@RequestAttribute("terminalId") String terminal) { return service.byClient(id,auth.getName(),terminal); }
    @PostMapping("/terminal/issuances/{id}/confirm") public IssuanceService.Card confirm(@PathVariable UUID id,@RequestBody IssuanceService.Confirmation body,Authentication auth,@RequestAttribute("terminalId") String terminal) { return service.confirm(id,body,auth.getName(),terminal); }
    @PostMapping("/terminal/issuances/{id}/uncertain") public IssuanceService.Card uncertain(@PathVariable UUID id,Authentication auth,@RequestAttribute("terminalId") String terminal) { return service.uncertain(id,auth.getName(),terminal); }
    public record WebRequest(@NotNull UUID clientRequestId,@NotBlank String fullName,@NotNull LocalDate birthDate,@NotNull @Min(0) @Max(3) Integer priorityCode,String photoBase64) { }
    @PostMapping("/issuance-requests") public IssuanceService.Card web(@Valid @RequestBody WebRequest r,Authentication a) {
        if(!has(a,"ADMIN")&&!has(a,"OPERATOR"))throw new IssuanceFailure(403,"ACCESS_DENIED","Cần quyền nhân viên quầy.");
        return service.prepareWeb(r.clientRequestId(),r.fullName(),r.birthDate(),r.priorityCode(),r.photoBase64(),a.getName());
    }
    @GetMapping("/terminal/issuances/{id}/request") public IssuanceService.Card preview(@PathVariable UUID id,Authentication a,@RequestAttribute("terminalId") String t) {return service.preview(id,a.getName(),t);}
    @PostMapping("/terminal/issuances/{id}/claim") public IssuanceService.Card claim(@PathVariable UUID id,Authentication a,@RequestAttribute("terminalId") String t) {return service.claim(id,a.getName(),t);}
    @GetMapping("/terminal/issuance-requests") public List<IssuanceService.Card> queue(Authentication a,@RequestAttribute("terminalId") String t) {return service.queue(a.getName(),t);}
    private boolean has(Authentication a,String role) { return a.getAuthorities().stream().anyMatch(r->r.getAuthority().equals("ROLE_"+role)); }
    @GetMapping("/cards") public Map<String,Object> list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,
            @RequestParam(defaultValue="") String q,@RequestParam(defaultValue="") String status,Authentication auth) {
        return service.list(page,size,q,status,auth.getName(),has(auth,"ADMIN")||has(auth,"AUDITOR"),has(auth,"AUDITOR")&&!has(auth,"ADMIN"));
    }
    @GetMapping("/cards/{id}") public IssuanceService.Card detail(@PathVariable UUID id,Authentication auth) {
        return service.detail(id,auth.getName(),has(auth,"ADMIN")||has(auth,"AUDITOR"),has(auth,"AUDITOR")&&!has(auth,"ADMIN"));
    }
    @GetMapping("/cards/{id}/photo") public org.springframework.http.ResponseEntity<byte[]> photo(@PathVariable UUID id,Authentication auth) {
        byte[] bytes=service.photo(id,auth.getName(),has(auth,"ADMIN"),has(auth,"AUDITOR")&&!has(auth,"ADMIN"));
        var response=org.springframework.http.ResponseEntity.status(bytes==null?204:200).header("Cache-Control","no-store");
        return bytes==null?response.build():response.contentType(org.springframework.http.MediaType.IMAGE_JPEG).body(bytes);
    }
}
