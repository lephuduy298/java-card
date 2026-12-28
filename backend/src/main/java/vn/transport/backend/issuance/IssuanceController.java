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
    private final org.springframework.jdbc.core.JdbcTemplate db;
    private final com.fasterxml.jackson.databind.ObjectMapper json;
    public IssuanceController(IssuanceService service,org.springframework.jdbc.core.JdbcTemplate db,com.fasterxml.jackson.databind.ObjectMapper json) { this.service=service;this.db=db;this.json=json; }
    @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.wallet.CounterTopUpAuthority creditAuthority;
    @GetMapping("/terminal/issuances/{id}/credit-authority") public Object creditAuthority(@PathVariable UUID id,Authentication a,@RequestAttribute("terminalId") String terminal){
        if(!has(a,"ADMIN"))throw new IssuanceFailure(403,"ACCESS_DENIED","Cần quản trị viên phát hành.");
        service.preview(id,a.getName(),terminal);return creditAuthority.publicKey(terminal);
    }
    public record CreditEnrollment(String envelopeHex){}
    @PostMapping("/terminal/issuances/{id}/credit-enrollment") public void creditEnrollment(@PathVariable UUID id,@RequestBody CreditEnrollment r,Authentication a,@RequestAttribute("terminalId") String terminal){
        if(!has(a,"ADMIN"))throw new IssuanceFailure(403,"ACCESS_DENIED","Cần quản trị viên phát hành.");
        creditAuthority.enroll(id,r.envelopeHex(),a.getName(),terminal);
    }
    public record Reserve(@NotNull UUID clientRequestId,@NotBlank String fullName,@NotNull LocalDate birthDate,@NotNull @Min(0) @Max(3) Integer priorityCode,@NotBlank String phoneNumber) { }
    @PostMapping("/terminal/issuances") public IssuanceService.Card reserve(@Valid @RequestBody Reserve r,Authentication auth,@RequestAttribute("terminalId") String terminal) {
        return service.reserve(r.clientRequestId(),r.fullName(),r.birthDate(),r.priorityCode(),auth.getName(),terminal,r.phoneNumber(),false);
    }
    @GetMapping("/terminal/issuances/by-client/{id}") public IssuanceService.Card byClient(@PathVariable UUID id,Authentication auth,@RequestAttribute("terminalId") String terminal) { return service.byClient(id,auth.getName(),terminal); }
    @PostMapping("/terminal/issuances/{id}/confirm") public IssuanceService.Card confirm(@PathVariable UUID id,@RequestBody IssuanceService.Confirmation body,Authentication auth,@RequestAttribute("terminalId") String terminal) { return service.confirm(id,body,auth.getName(),terminal); }
    @PostMapping("/terminal/issuances/{id}/uncertain") public IssuanceService.Card uncertain(@PathVariable UUID id,Authentication auth,@RequestAttribute("terminalId") String terminal) { return service.uncertain(id,auth.getName(),terminal); }
    public record WebRequest(@NotNull UUID clientRequestId,@NotBlank String fullName,@NotNull LocalDate birthDate,@NotNull @Min(0) @Max(3) Integer priorityCode,String photoBase64,@NotBlank String phoneNumber,boolean createAccount) { }
    @PostMapping("/issuance-requests") public IssuanceService.Card web(@Valid @RequestBody WebRequest r,Authentication a) {
        if(!has(a,"ADMIN"))throw new IssuanceFailure(403,"ACCESS_DENIED","Cần quyền quản trị.");
        return service.prepareWeb(r.clientRequestId(),r.fullName(),r.birthDate(),r.priorityCode(),r.photoBase64(),a.getName(),r.phoneNumber(),r.createAccount());
    }
    @GetMapping("/terminal/issuances/{id}/request") public IssuanceService.Card preview(@PathVariable UUID id,Authentication a,@RequestAttribute("terminalId") String t) {return service.preview(id,a.getName(),t);}
    @PostMapping("/issuance-requests/{clientRequest}/discard") public IssuanceService.Card discardWeb(@PathVariable UUID clientRequest,Authentication a){
        if(!has(a,"ADMIN"))throw new IssuanceFailure(403,"ACCESS_DENIED","Cần quyền phát hành.");
        return service.discardWeb(clientRequest,a.getName());
    }
    public record CloseAttempt(boolean beforeWrite){}
    @PostMapping("/terminal/issuances/{id}/discard") public IssuanceService.Card discardTerminal(@PathVariable UUID id,@RequestBody CloseAttempt body,Authentication a,@RequestAttribute("terminalId") String terminal){
        var c=service.preview(id,a.getName(),terminal);return service.discardWeb(UUID.fromString(c.clientRequestId()),a.getName(),body.beforeWrite());
    }
    @PostMapping("/terminal/issuances/{id}/claim") public IssuanceService.Card claim(@PathVariable UUID id,Authentication a,@RequestAttribute("terminalId") String t) {return service.claim(id,a.getName(),t);}
    @GetMapping("/terminal/issuance-requests") public List<IssuanceService.Card> queue(Authentication a,@RequestAttribute("terminalId") String t) {return service.queue(a.getName(),t);}
    private boolean has(Authentication a,String role) { return a.getAuthorities().stream().anyMatch(r->r.getAuthority().equals("ROLE_"+role)); }
    @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields fields=new vn.transport.backend.security.storage.StoredFields();
    @GetMapping("/cards") public Map<String,Object> list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,
            @RequestParam(defaultValue="") String q,@RequestParam(defaultValue="") String status,@RequestParam(defaultValue="") String managementStatus,Authentication auth) {
        var result=new LinkedHashMap<String,Object>(service.list(page,size,q,status,auth.getName(),has(auth,"ADMIN"),false,managementStatus));
        @SuppressWarnings("unchecked") var cards=(List<IssuanceService.Card>)result.get("items");
        var statuses=CardPinStatusService.statuses(db,cards.stream().map(IssuanceService.Card::cardHandle).toList());
        var profiles=new java.util.HashMap<String,Map<String,Object>>();
        if(!cards.isEmpty())db.queryForList("SELECT p.card_handle,p.phone_number,p.birth_date,uc.user_id FROM card_profiles p LEFT JOIN user_cards uc ON uc.card_handle=p.card_handle WHERE p.card_handle IN ("+String.join(",",Collections.nCopies(cards.size(),"?"))+")",cards.stream().map(IssuanceService.Card::cardHandle).toArray()).forEach(row->profiles.put((String)row.get("card_handle"),row));
        result.put("items",cards.stream().map(c->{com.fasterxml.jackson.databind.node.ObjectNode item=json.valueToTree(c);var profile=profiles.get(c.cardHandle());if(profile!=null){item.put("phoneNumber",fields.readText("card_profiles",c.cardHandle(),"phone_number",profile.get("phone_number")));var birth=fields.readDate("card_profiles",c.cardHandle(),"birth_date",profile.get("birth_date"));item.put("birthDate",birth==null?null:birth.toString());}item.put("accountLinked",profile!=null&&profile.get("user_id")!=null);item.put("managementStatus",c.status().equals("CONFIRMED")?statuses.get(c.cardHandle()):null);return item;}).toList());
        return result;
    }
    @GetMapping("/cards/{id}") public IssuanceService.Card detail(@PathVariable UUID id,Authentication auth) {
        return service.detail(id,auth.getName(),has(auth,"ADMIN"),false);
    }
    @GetMapping("/cards/{id}/photo") public org.springframework.http.ResponseEntity<byte[]> photo(@PathVariable UUID id,Authentication auth) {
        byte[] bytes=service.photo(id,auth.getName(),has(auth,"ADMIN"),false);
        var response=org.springframework.http.ResponseEntity.status(bytes==null?204:200).header("Cache-Control","no-store");
        return bytes==null?response.build():response.contentType(org.springframework.http.MediaType.IMAGE_JPEG).body(bytes);
    }
}
