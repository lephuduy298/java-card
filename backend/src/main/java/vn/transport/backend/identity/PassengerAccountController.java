package vn.transport.backend.identity;

import java.util.UUID;
import jakarta.servlet.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1")
public class PassengerAccountController {
    private final PassengerAccounts accounts;
    public PassengerAccountController(PassengerAccounts accounts){this.accounts=accounts;}
    public record CodeRequest(String purpose){}
    public record Redemption(String phoneNumber,String code,String password,String confirmation,String purpose){}
    public record Enrollment(UUID id,String cardHandle,String purpose){}
    public record Proof(String proofHex){}
    @GetMapping("/admin/cards/{handle}/account") public PassengerAccounts.Status status(@PathVariable String handle){return accounts.status(handle);}
    @PostMapping("/admin/cards/{handle}/account") public PassengerAccounts.Status enroll(@PathVariable String handle,Authentication auth){return accounts.enroll(handle,auth.getName());}
    @PostMapping("/admin/cards/{handle}/account/codes") public PassengerAccounts.IssuedCode code(@PathVariable String handle,@RequestBody CodeRequest body,Authentication auth,HttpServletResponse response){response.setHeader("Cache-Control","no-store");return accounts.issueCode(handle,body.purpose(),auth.getName());}
    @PostMapping("/auth/account-code") public void redeem(@RequestBody Redemption body,HttpServletRequest request,HttpServletResponse response){accounts.redeem(body.phoneNumber(),body.code(),body.password(),body.confirmation(),body.purpose(),request.getRemoteAddr());var session=request.getSession(false);if(session!=null)session.invalidate();response.setHeader("Cache-Control","no-store");response.setStatus(204);}
    @PostMapping("/terminal/account-enrollments") public PassengerAccounts.Challenge challenge(@RequestBody Enrollment body,@RequestAttribute("terminalId") String terminal){return accounts.challenge(body.id(),body.cardHandle(),body.purpose(),terminal);}
    @PostMapping("/terminal/account-enrollments/{id}/complete") public PassengerAccounts.Result complete(@PathVariable UUID id,@RequestBody Proof proof,@RequestAttribute("terminalId") String terminal,HttpServletResponse response){response.setHeader("Cache-Control","no-store");return accounts.complete(id,proof.proofHex(),terminal);}
}
