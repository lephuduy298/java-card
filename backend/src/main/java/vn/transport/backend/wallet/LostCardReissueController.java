package vn.transport.backend.wallet;

import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class LostCardReissueController {
    private final LostCardReissues service;
    public LostCardReissueController(LostCardReissues service){this.service=service;}
    @GetMapping("/admin/cards/{handle}/reissue/snapshot") public LostCardReissues.Source source(@PathVariable String handle,Authentication auth){return service.source(handle,auth);}
    @GetMapping("/admin/cards/{handle}/reissue") public LostCardReissues.Result current(@PathVariable String handle,Authentication auth){return service.current(handle,auth);}
    @PostMapping("/admin/cards/{handle}/reissue") public LostCardReissues.Result prepare(@PathVariable String handle,@RequestBody LostCardReissues.Request request,Authentication auth){return service.prepare(handle,request,auth);}
    @GetMapping("/terminal/issuances/{id}/reissue") public LostCardReissues.Result result(@PathVariable UUID id,Authentication auth,@RequestAttribute("terminalId") String terminal){return service.terminalResult(id,auth.getName(),terminal);}
    public record Context(String contextHex){}
    public record Proof(String proofHex){}
    @PostMapping("/terminal/issuances/{id}/reissue-authorize") public LostCardReissues.Command authorize(@PathVariable UUID id,@RequestBody Context body,Authentication auth,@RequestAttribute("terminalId") String terminal){return service.authorize(id,body.contextHex(),auth.getName(),terminal);}
    @PostMapping("/terminal/issuances/{id}/reissue-confirm") public LostCardReissues.Result confirm(@PathVariable UUID id,@RequestBody Proof body,Authentication auth,@RequestAttribute("terminalId") String terminal){return service.confirm(id,body.proofHex(),auth.getName(),terminal);}
}
