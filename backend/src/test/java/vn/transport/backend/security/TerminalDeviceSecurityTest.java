package vn.transport.backend.security;

import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import vn.transport.backend.identity.UserStore;
import vn.transport.backend.bridge.BridgeGrants;
import vn.transport.backend.issuance.TerminalBootstrap;
import vn.transport.backend.issuance.TerminalCredentialFilter;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Real security filter chain, no database or production card. */
class TerminalDeviceSecurityTest {
 static final String KEY="d".repeat(64),ID="DEVICE-TEST";
 static final class Devices extends JdbcTemplate {
  @Override public void afterPropertiesSet(){}
  boolean enabled=true;String role="QUAY_DICH_VU";
  @Override public <T>List<T> queryForList(String sql,Class<T> type,Object... args){
   if(!enabled||!ID.equals(args[0])||(sql.contains("role='QUAY_DICH_VU'")&&!role.equals("QUAY_DICH_VU")))return List.of();
   return List.of(type.cast(TerminalBootstrap.hash(KEY)));
  }
 }
 @Configuration @org.springframework.web.servlet.config.annotation.EnableWebMvc @EnableWebSecurity @Import(SecurityConfig.class)
 static class Config {
  @Bean ObjectMapper mapper(){return new ObjectMapper().findAndRegisterModules();}
  @Bean Devices db(){return new Devices();}
  @Bean UserStore users(Devices db){return new UserStore(db);}
  @Bean vn.transport.backend.security.storage.StoredFields storage(){return new vn.transport.backend.security.storage.StoredFields();}
  @Bean BridgeGrants grants(){return mock(BridgeGrants.class);}
  @Bean Endpoint endpoint(){return new Endpoint();}
 }
 @RestController static class Endpoint {
  @RequestMapping("/api/v1/**") Map<String,Object> action(Authentication auth){return Map.of("actor",auth.getName(),"roles",auth.getAuthorities().stream().map(Object::toString).toList());}
 }
 AnnotationConfigWebApplicationContext context;MockMvc mvc;Devices db;
 @BeforeEach void setup(){context=new AnnotationConfigWebApplicationContext();context.setServletContext(new MockServletContext());context.register(Config.class);context.refresh();db=context.getBean(Devices.class);mvc=MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();}
 @AfterEach void close(){context.close();}
 private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder device(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req){return req.header("X-Terminal-Id",ID).header("X-Terminal-Key",KEY);}
 @Test void provisionedDeviceNeedsNoHumanLoginAndIsNeverSavedAsUser()throws Exception{
  var result=mvc.perform(device(get("/api/v1/terminal/context"))).andExpect(status().isOk())
   .andExpect(jsonPath("actor").value(TerminalCredentialFilter.deviceActor(ID))).andExpect(jsonPath("roles[0]").value("ROLE_TERMINAL")).andReturn();
  Assertions.assertNull(result.getRequest().getSession(false));
  mvc.perform(get("/api/v1/terminal/context")).andExpect(status().isForbidden());
 }
 @Test void credentialCannotOpenAdminOrWebStaffApis()throws Exception{
  for(String path:List.of("/api/v1/admin/terminals","/api/v1/users","/api/v1/cards"))mvc.perform(device(get(path))).andExpect(status().isUnauthorized());
  mvc.perform(device(get("/api/v1/admin/terminals")).with(user("device").roles("TERMINAL"))).andExpect(status().isForbidden());
 }
 @Test void machineCanWriteOnlyAllowedCustomerEndpointsAndStillNeedsCsrf()throws Exception{
  for(String name:List.of("top-ups","travel-intents","card-operations","card-photo-requests")){
   mvc.perform(device(post("/api/v1/terminal/"+name))).andExpect(status().isForbidden());
   mvc.perform(device(post("/api/v1/terminal/"+name)).with(csrf())).andExpect(status().isOk());
  }
  for(String name:List.of("issuance-requests","bridge-grants","card-operation-requests","reconciliation-requests")){
   mvc.perform(device(get("/api/v1/terminal/"+name))).andExpect(status().isForbidden());
   mvc.perform(device(post("/api/v1/terminal/"+name)).with(csrf())).andExpect(status().isForbidden());
  }
 }
 @Test void changedOrRevokedDeviceRoleIsCheckedForEveryRequest()throws Exception{
  db.role="TRAM_XE_BUYT";
  mvc.perform(device(get("/api/v1/terminal/context"))).andExpect(status().isOk());
  mvc.perform(device(post("/api/v1/terminal/travel-intents")).with(csrf())).andExpect(status().isOk());
  mvc.perform(device(post("/api/v1/terminal/top-ups")).with(csrf())).andExpect(status().isForbidden());
  db.enabled=false;mvc.perform(device(get("/api/v1/terminal/context"))).andExpect(status().isForbidden());
 }
 @Test void authenticatedCreditEndpointsRequireCounterRoleValidKeyAndCsrf()throws Exception{
  String root="/api/v1/terminal/top-ups/"+UUID.randomUUID();
  for(String path:List.of("/api/v1/terminal/top-ups/counter",root+"/authorize",root+"/counter-confirm")){
   mvc.perform(device(post(path))).andExpect(status().isForbidden());
   mvc.perform(device(post(path)).with(csrf())).andExpect(status().isOk());
   mvc.perform(post(path).header("X-Terminal-Id",ID).header("X-Terminal-Key","a".repeat(64)).with(csrf())).andExpect(status().isForbidden());
   for(String role:List.of("TRAM_XE_BUYT","TRAM_TAU_DIEN")){db.role=role;mvc.perform(device(post(path)).with(csrf())).andExpect(status().isForbidden());}
   db.role="QUAY_DICH_VU";db.enabled=false;mvc.perform(device(post(path)).with(csrf())).andExpect(status().isForbidden());db.enabled=true;
  }
 }
 @Test void wrongKeyAndAuditorCannotBeUpgraded()throws Exception{
  mvc.perform(get("/api/v1/terminal/context").header("X-Terminal-Id",ID).header("X-Terminal-Key","a".repeat(64))).andExpect(status().isForbidden());
  mvc.perform(device(get("/api/v1/terminal/context")).with(user("audit").roles("USER"))).andExpect(status().isForbidden());
  mvc.perform(device(get("/api/v1/terminal/issuance-requests")).with(user("staff").roles("ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("actor").value("staff"));
 }
}
