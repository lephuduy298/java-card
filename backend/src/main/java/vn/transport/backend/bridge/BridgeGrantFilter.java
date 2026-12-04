package vn.transport.backend.bridge;
import java.io.IOException;
import java.util.List;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.transport.backend.common.ApiError;
import vn.transport.backend.issuance.*;
public class BridgeGrantFilter extends OncePerRequestFilter {
 private final BridgeGrants grants;private final JdbcTemplate db;private final ObjectMapper json;
 public BridgeGrantFilter(BridgeGrants grants,JdbcTemplate db,ObjectMapper json){this.grants=grants;this.db=db;this.json=json;}
 @Override protected boolean shouldNotFilter(HttpServletRequest r){return r.getHeader("X-Bridge-Grant")==null;}
 @Override protected void doFilterInternal(HttpServletRequest r,HttpServletResponse response,FilterChain chain)throws ServletException,IOException {
  BridgeGrants.Grant grant;
  try {
   String terminal=r.getHeader("X-Terminal-Id");
   if(!TerminalCredentialFilter.validKey(db,terminal,r.getHeader("X-Terminal-Key")))throw new IssuanceFailure(403,"BRIDGE_GRANT_DENIED","Credential quầy không hợp lệ.");
   grant=grants.check(r.getHeader("X-Bridge-Grant"),terminal,r.getMethod(),r.getRequestURI());
  }catch(RuntimeException ex){response.setStatus(403);response.setContentType("application/json;charset=UTF-8");json.writeValue(response.getOutputStream(),new ApiError("BRIDGE_GRANT_DENIED","Quyền kết nối hết hạn hoặc sai phiên/phiếu/quầy."));return;}
  var previous=SecurityContextHolder.getContext();var context=SecurityContextHolder.createEmptyContext();context.setAuthentication(new UsernamePasswordAuthenticationToken(grant.actor(),null,List.of(new SimpleGrantedAuthority(grant.admin()?"ROLE_ADMIN":"ROLE_OPERATOR"))));SecurityContextHolder.setContext(context);r.setAttribute("bridgeGrant",grant);
  try{chain.doFilter(r,response);}finally{SecurityContextHolder.setContext(previous);}
 }
}
