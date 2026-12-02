package vn.transport.backend.issuance;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.transport.backend.common.ApiError;

public class TerminalCredentialFilter extends OncePerRequestFilter {
    private final JdbcTemplate jdbc; private final ObjectMapper mapper;
    public TerminalCredentialFilter(JdbcTemplate jdbc,ObjectMapper mapper) { this.jdbc=jdbc; this.mapper=mapper; }
    @Override protected boolean shouldNotFilter(HttpServletRequest request) { return !request.getRequestURI().startsWith("/api/v1/terminal/"); }
    @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain) throws ServletException,IOException {
        var auth=SecurityContextHolder.getContext().getAuthentication();
        if(auth==null || auth.getAuthorities().stream().noneMatch(a->a.getAuthority().equals("ROLE_ADMIN")||a.getAuthority().equals("ROLE_OPERATOR"))) { reject(res); return; }
        String id=req.getHeader("X-Terminal-Id"), key=req.getHeader("X-Terminal-Key");
        if(id==null || !id.matches("[A-Z0-9_-]{3,64}") || key==null || !key.matches("[a-f0-9]{64}")) { reject(res); return; }
        boolean travel=req.getRequestURI().equals("/api/v1/terminal/context")||req.getRequestURI().equals("/api/v1/terminal/reconciliation-requests")||req.getRequestURI().equals("/api/v1/terminal/travel-intents")||req.getRequestURI().startsWith("/api/v1/terminal/travel-intents/");
        var hashes=jdbc.queryForList("SELECT key_hash FROM terminals WHERE terminal_id=? AND enabled=1 AND "+(travel?"role IN ('QUAY_DICH_VU','TRAM_XE_BUYT','TRAM_TAU_DIEN')":"role='QUAY_DICH_VU'"),String.class,id);
        if(hashes.isEmpty() || !MessageDigest.isEqual(hashes.getFirst().getBytes(StandardCharsets.US_ASCII),TerminalBootstrap.hash(key).getBytes(StandardCharsets.US_ASCII))) { reject(res); return; }
        req.setAttribute("terminalId",id); chain.doFilter(req,res);
    }
    public static boolean validKey(JdbcTemplate jdbc,String id,String key) {
        if(id==null||!id.matches("[A-Z0-9_-]{3,64}")||key==null||!key.matches("[a-f0-9]{64}"))return false;
        var hashes=jdbc.queryForList("SELECT key_hash FROM terminals WHERE terminal_id=? AND enabled=1 AND role='QUAY_DICH_VU'",String.class,id);
        return !hashes.isEmpty()&&MessageDigest.isEqual(hashes.getFirst().getBytes(StandardCharsets.US_ASCII),TerminalBootstrap.hash(key).getBytes(StandardCharsets.US_ASCII));
    }
    private void reject(HttpServletResponse res) throws IOException {
        res.setStatus(403); res.setContentType("application/json;charset=UTF-8");
        mapper.writeValue(res.getOutputStream(),new ApiError("TERMINAL_ACCESS_DENIED","Cần tài khoản quầy và credential thiết bị hợp lệ."));
    }
}
