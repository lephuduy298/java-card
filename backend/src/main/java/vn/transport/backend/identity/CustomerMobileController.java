package vn.transport.backend.identity;

import java.util.UUID;
import jakarta.servlet.http.*;
import org.springframework.http.ResponseEntity;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import vn.transport.backend.security.LoginThrottle;
import vn.transport.backend.issuance.IssuanceFailure;

@RestController @RequestMapping("/api/v1/customer")
public class CustomerMobileController {
    private final CustomerService service;private final CustomerPasswordService passwords;private final LoginThrottle throttle;
    public CustomerMobileController(CustomerService service,CustomerPasswordService passwords,LoginThrottle throttle){this.service=service;this.passwords=passwords;this.throttle=throttle;}
    @GetMapping("/transactions") public Object transactions(Authentication auth,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="20")int size,@RequestParam(defaultValue="")String kind,@RequestParam(defaultValue="")String status,@RequestParam(defaultValue="")String from,@RequestParam(defaultValue="")String to){return service.transactions(auth,page,size,kind,status,from,to);}
    @GetMapping("/transactions/{kind}/{id}") public Object transaction(Authentication auth,@PathVariable String kind,@PathVariable UUID id){return service.transaction(auth,kind,id);}
    @GetMapping("/passes") public Object passes(Authentication auth){return service.passes(auth);}
    @GetMapping("/catalog") public Object catalog(Authentication auth){return service.catalog(auth);}
    public record PasswordChange(String currentPassword,String newPassword) { }
    @PostMapping("/password") public ResponseEntity<Void> change(@RequestBody PasswordChange body,Authentication auth,HttpServletRequest request){
        if(!throttle.allow("password:"+auth.getName()))throw new IssuanceFailure(429,"PASSWORD_RATE_LIMIT","Quá nhiều lần thử đổi mật khẩu. Vui lòng thử lại sau.");
        passwords.change(auth,body.currentPassword(),body.newPassword());
        var session=request.getSession(false);if(session!=null)session.invalidate();SecurityContextHolder.clearContext();
        return ResponseEntity.noContent().header("Set-Cookie",ResponseCookie.from("TRANSPORT_SESSION","").path("/").httpOnly(true).secure(request.isSecure()).sameSite("Lax").maxAge(0).build().toString()).build();
    }
}
