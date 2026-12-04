package vn.transport.backend.wallet;

import java.util.*;
import java.sql.ResultSet;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.transport.backend.common.ApiExceptionHandler;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class TopUpControllerTest {
 private static final String HANDLE="a".repeat(32);
 // Only the external database is replaced; service/controller and JSON mapping remain real.
 private final JdbcTemplate db=new JdbcTemplate() {
  @Override public List<Map<String,Object>> queryForList(String sql,Object... args) {
   return List.of(Map.of("created_by","staff","status","CONFIRMED"));
  }
  @Override public <T> List<T> query(String sql,RowMapper<T> mapper,Object... args) {return List.of();}
 };
 private UsernamePasswordAuthenticationToken auth(String name,String role) {
  return new UsernamePasswordAuthenticationToken(name,"",List.of(new SimpleGrantedAuthority("ROLE_"+role)));
 }
 @Test void auditorCannotSeeWalletOrHistory() throws Exception {
  var mvc=MockMvcBuilders.standaloneSetup(new TopUpController(new TopUpService(db),null)).setControllerAdvice(new ApiExceptionHandler()).build();
  mvc.perform(get("/api/v1/cards/by-handle/"+HANDLE+"/wallet").principal(auth("audit","AUDITOR")))
   .andExpect(status().isOk()).andExpect(jsonPath("masked").value(true)).andExpect(jsonPath("snapshot").doesNotExist()).andExpect(jsonPath("transactions").doesNotExist());
 }
 @Test void walletHasNullSnapshotBeforeFirstReceiptAndOnlyCardCreatorOrAdminMayRead() throws Exception {
  var mvc=MockMvcBuilders.standaloneSetup(new TopUpController(new TopUpService(db),null)).setControllerAdvice(new ApiExceptionHandler()).build();
  for(var a:List.of(auth("staff","OPERATOR"),auth("admin","ADMIN"))) {
   mvc.perform(get("/api/v1/cards/by-handle/"+HANDLE+"/wallet").principal(a))
    .andExpect(status().isOk()).andExpect(content().json("{\"snapshot\":null,\"transactions\":[],\"evidenceLevel\":\"TERMINAL_REPORTED\"}"));
  }
  mvc.perform(get("/api/v1/cards/by-handle/"+HANDLE+"/wallet").principal(auth("other","OPERATOR"))).andExpect(status().isForbidden());
 }
 @Test void terminalMutationRejectsAuditorBeforeService() throws Exception {
  var mvc=MockMvcBuilders.standaloneSetup(new TopUpController(new TopUpService(new JdbcTemplate()),null)).setControllerAdvice(new ApiExceptionHandler()).build();
  mvc.perform(post("/api/v1/terminal/top-ups").principal(auth("audit","AUDITOR")).requestAttr("terminalId","QUAY-1").contentType("application/json").content("{}"))
   .andExpect(status().isForbidden()).andExpect(jsonPath("code").value("ACCESS_DENIED"));
 }
}
