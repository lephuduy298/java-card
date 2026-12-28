package vn.transport.backend.security;

import java.io.IOException;
import java.util.Set;
import java.util.stream.Collectors;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import vn.transport.backend.common.ApiError;
import vn.transport.backend.identity.UserStore;

/** Revoke real account sessions after a role change or account suspension. */
public final class AccountAccessFilter extends OncePerRequestFilter {
    private final JdbcTemplate db;
    private final UserStore users;
    private final ObjectMapper json;
    public AccountAccessFilter(JdbcTemplate db,UserStore users,ObjectMapper json) {
        this.db=db; this.users=users; this.json=json;
    }
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)
            throws ServletException,IOException {
        var auth=SecurityContextHolder.getContext().getAuthentication();
        if(auth!=null && auth.getPrincipal() instanceof UserStore.AccountPrincipal principal) {
            var rows=db.queryForList("SELECT enabled,auth_version,username,activation_required FROM users WHERE id=?",principal.accountId());
            Set<String> current=users.rolesById(principal.accountId()).stream().map(r->"ROLE_"+r).collect(Collectors.toSet());
            Set<String> granted=auth.getAuthorities().stream().map(a->a.getAuthority()).collect(Collectors.toSet());
            boolean valid=!rows.isEmpty() && principal.getUsername().equals(rows.getFirst().get("username")) && !Boolean.TRUE.equals(rows.getFirst().get("activation_required")) && Boolean.TRUE.equals(rows.getFirst().get("enabled"))
                && ((Number)rows.getFirst().get("auth_version")).longValue()==principal.version()
                && !current.isEmpty() && current.equals(granted);
            if(!valid) {
                var session=request.getSession(false); if(session!=null)session.invalidate();
                SecurityContextHolder.clearContext();
                response.setStatus(401);response.setContentType("application/json;charset=UTF-8");
                response.setHeader("Cache-Control","no-store");
                json.writeValue(response.getOutputStream(),new ApiError("SESSION_REVOKED","Quyền tài khoản đã thay đổi. Vui lòng đăng nhập lại."));
                return;
            }
        }
        chain.doFilter(request,response);
    }
}
