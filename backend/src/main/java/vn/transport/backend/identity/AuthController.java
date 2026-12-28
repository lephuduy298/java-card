package vn.transport.backend.identity;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.*;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import vn.transport.backend.common.ApiError;
import vn.transport.backend.security.LoginThrottle;
@RestController
@RequestMapping("/api/v1")
public class AuthController {
    private final AuthenticationManager manager;
    private final UserStore users;
    private final HttpSessionSecurityContextRepository contexts;
    private final HttpSessionCsrfTokenRepository csrf;
    private final ChangeSessionIdAuthenticationStrategy sessions;
    private final LoginThrottle throttle;
    private final JdbcTemplate jdbc;
    public AuthController(AuthenticationManager manager, UserStore users, HttpSessionSecurityContextRepository contexts,
            HttpSessionCsrfTokenRepository csrf, ChangeSessionIdAuthenticationStrategy sessions, LoginThrottle throttle, JdbcTemplate jdbc) {
        this.manager=manager; this.users=users; this.contexts=contexts; this.csrf=csrf; this.sessions=sessions; this.throttle=throttle; this.jdbc=jdbc;
    }
    @GetMapping("/auth/csrf") public Map<String,String> csrf(CsrfToken token) {
        return Map.of("token",token.getToken(),"headerName",token.getHeaderName());
    }
    @PostMapping("/auth/login") public ResponseEntity<?> login(@Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        if (body.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72)
            return ResponseEntity.badRequest().body(new ApiError("INVALID_REQUEST","Mật khẩu vượt giới hạn 72 byte UTF-8."));
        if (!throttle.allow(request.getRemoteAddr())) return ResponseEntity.status(429)
            .header("Retry-After","300").body(new ApiError("LOGIN_RATE_LIMIT","Quá nhiều lần đăng nhập. Vui lòng thử lại sau."));
        String login=body.username().trim();
        if(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE username=?",Integer.class,login)==0)login=PhoneNumbers.login(login);
        Authentication auth=manager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(login,body.password()));
        // Persist audit before granting a session; failed DB writes must not produce a hidden logged-in state.
        jdbc.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,'LOGIN','SUCCESS')", auth.getName());
        sessions.onAuthentication(auth,request,response);
        var context=SecurityContextHolder.createEmptyContext(); context.setAuthentication(auth);
        SecurityContextHolder.setContext(context); contexts.saveContext(context,request,response);
        csrf.saveToken(null,request,response); // Login/logout rotate CSRF; frontend fetches a fresh token.
        return ResponseEntity.ok(users.viewById(UserStore.accountId(auth,jdbc)));
    }
    @GetMapping("/me") public UserStore.UserView me(Authentication authentication) { return users.viewById(UserStore.accountId(authentication,jdbc)); }
    public record LoginRequest(@NotBlank @Size(min=3,max=64) String username,
            @NotBlank @Size(max=72) String password) { }
}
