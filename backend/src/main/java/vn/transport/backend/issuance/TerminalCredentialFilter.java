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
        boolean anonymous=auth==null||auth instanceof org.springframework.security.authentication.AnonymousAuthenticationToken;
        boolean device=anonymous||isDevice(auth);
        if(!device&&auth.getAuthorities().stream().noneMatch(a->a.getAuthority().equals("ROLE_ADMIN"))) { reject(res); return; }
        if(device&&!customerEndpoint(req.getMethod(),req.getRequestURI())){reject(res);return;}
        String id=req.getHeader("X-Terminal-Id"), key=req.getHeader("X-Terminal-Key");
        if(id==null || !id.matches("[A-Z0-9_-]{3,64}") || key==null || !key.matches("[a-f0-9]{64}")) { reject(res); return; }
        boolean travel=req.getRequestURI().equals("/api/v1/terminal/pricing")||req.getRequestURI().equals("/api/v1/terminal/context")||req.getRequestURI().matches("/api/v1/terminal/cards/[a-f0-9]{32}/(pin-policy|pin-status)")||req.getRequestURI().equals("/api/v1/terminal/reconciliation-requests")||req.getRequestURI().equals("/api/v1/terminal/travel-intents")||req.getRequestURI().startsWith("/api/v1/terminal/travel-intents/");
        var hashes=jdbc.queryForList("SELECT key_hash FROM terminals WHERE terminal_id=? AND enabled=1 AND "+(travel?"role IN ('QUAY_DICH_VU','TRAM_XE_BUYT','TRAM_TAU_DIEN')":"role='QUAY_DICH_VU'"),String.class,id);
        if(hashes.isEmpty() || !MessageDigest.isEqual(hashes.getFirst().getBytes(StandardCharsets.US_ASCII),TerminalBootstrap.hash(key).getBytes(StandardCharsets.US_ASCII))) { reject(res); return; }
        req.setAttribute("terminalId",id);
        if(!device){chain.doFilter(req,res);return;}
        var previous=SecurityContextHolder.getContext();var context=SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(deviceActor(id),null,java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_TERMINAL"))));
        SecurityContextHolder.setContext(context);
        try{chain.doFilter(req,res);}finally{SecurityContextHolder.setContext(previous);}
    }
    public static boolean isDevice(org.springframework.security.core.Authentication auth){return auth!=null&&auth.getAuthorities().stream().anyMatch(a->a.getAuthority().equals("ROLE_TERMINAL"));}
    public static String deviceActor(String terminal){return "device-"+TerminalBootstrap.hash(terminal).substring(0,32);}
    private static boolean customerEndpoint(String method,String path){
        String base="/api/v1/terminal/";
        if(method.equals("POST")&&(path.equals(base+"account-enrollments")||path.matches(base+"account-enrollments/[a-fA-F0-9-]{36}/complete")))return true;
        if(method.equals("GET")&&path.equals(base+"context"))return true;
        if(method.equals("GET")&&path.equals(base+"pricing"))return true;
        if(method.equals("GET")&&path.matches(base+"cards/[a-f0-9]{32}/pin-policy"))return true;
        if(method.equals("POST")&&path.matches(base+"cards/[a-f0-9]{32}/pin-status"))return true;
        if(method.equals("POST")&&java.util.Set.of(base+"top-ups",base+"top-ups/counter",base+"travel-intents",base+"card-operations",base+"card-photo-requests").contains(path))return true;
        String id="[a-fA-F0-9]{8}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{12}";
        if(method.equals("GET")&&path.matches(base+"(top-ups|travel-intents|card-operations)/"+id))return true;
        if(method.equals("POST")&&path.matches(base+"top-ups/"+id+"/(authorize|counter-confirm)"))return true;
        return method.equals("POST")&&path.matches(base+"(top-ups|travel-intents|card-operations)/"+id+"/(confirm|uncertain|begin-write|discard)");
    }
    public static boolean validKey(JdbcTemplate jdbc,String id,String key) {
        if(id==null||!id.matches("[A-Z0-9_-]{3,64}")||key==null||!key.matches("[a-f0-9]{64}"))return false;
        var hashes=jdbc.queryForList("SELECT key_hash FROM terminals WHERE terminal_id=? AND enabled=1 AND role='QUAY_DICH_VU'",String.class,id);
        return !hashes.isEmpty()&&MessageDigest.isEqual(hashes.getFirst().getBytes(StandardCharsets.US_ASCII),TerminalBootstrap.hash(key).getBytes(StandardCharsets.US_ASCII));
    }
    private void reject(HttpServletResponse res) throws IOException {
        res.setStatus(403); res.setContentType("application/json;charset=UTF-8");
        mapper.writeValue(res.getOutputStream(),new ApiError("TERMINAL_ACCESS_DENIED","Thiết bị chưa được cấp quyền hợp lệ hoặc không hỗ trợ nghiệp vụ này."));
    }
}
