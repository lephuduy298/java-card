package vn.transport.backend;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import org.springframework.http.MediaType;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SecurityIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper mapper;
    @Autowired PasswordEncoder encoder;
    @Autowired org.springframework.beans.factory.config.AutowireCapableBeanFactory beanFactory;
    private static final String PASSWORD="Test-only-password-2026";
    @BeforeAll void fixtures() {
        String schema=jdbc.queryForObject("SELECT DATABASE()",String.class);
        if (!"transport_admin_test".equals(schema)) throw new IllegalStateException("Tests require isolated transport_admin_test schema");
        jdbc.update("DELETE FROM user_roles"); jdbc.update("DELETE FROM users"); jdbc.update("DELETE FROM audit_logs");
        String hash=encoder.encode(PASSWORD);
        for(String username:new String[]{"admin","operator","auditor"}) {
            String role=username.equals("admin")?"ADMIN":"USER";
            jdbc.update("INSERT INTO users(username,display_name,password_hash) VALUES(?,?,?)",username,"Nhân viên "+role,hash);
            jdbc.update("INSERT INTO user_roles(user_id,role_name) SELECT id,? FROM users WHERE username=?",role,username);
        }
        jdbc.update("INSERT INTO users(username,display_name,password_hash,enabled) VALUES('disabled','Đã ngưng',?,false)",hash);
    }
    private record Session(MockHttpSession session, String token) { }
    private Session csrf(MockHttpSession session) throws Exception {
        var builder=get("/api/v1/auth/csrf"); if(session!=null) builder.session(session);
        var result=mvc.perform(builder).andExpect(status().isOk()).andReturn();
        return new Session((MockHttpSession)result.getRequest().getSession(),mapper.readTree(result.getResponse().getContentAsString()).get("token").asText());
    }
    private Session login(String name) throws Exception {
        Session before=csrf(null);
        mvc.perform(post("/api/v1/auth/login").session(before.session()).header("X-CSRF-TOKEN",before.token())
            .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(java.util.Map.of("username",name,"password",PASSWORD))))
            .andExpect(status().isOk()).andExpect(jsonPath("username").value(name)).andExpect(jsonPath("password").doesNotExist())
            .andExpect(jsonPath("passwordHash").doesNotExist());
        return csrf(before.session());
    }
    @Test void migrationRunsOnceAndHasOnlyFoundationTables() {
        assertEquals(1L,jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE version='1' AND success=1",Long.class));
        assertEquals(2L,jdbc.queryForObject("SELECT COUNT(*) FROM roles WHERE name IN ('ADMIN','USER')",Long.class));
        assertTrue(jdbc.queryForList("SHOW TABLES",String.class).contains("audit_logs"));
    }
    @Test void publicHealthAndUnauthorizedRequests() throws Exception {
        mvc.perform(get("/api/v1/health")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized()).andExpect(jsonPath("code").value("AUTH_REQUIRED"));
        mvc.perform(get("/api/v1/system/status")).andExpect(status().isUnauthorized());
    }
    @Test void loginNeedsCsrfAndDoesNotAuthenticateWithoutIt() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"username\":\"admin\",\"password\":\""+PASSWORD+"\"}"))
            .andExpect(status().isForbidden());
    }
    @Test void wrongAndDisabledAccountHaveSameGenericError() throws Exception {
        for(String name:new String[]{"missing","disabled","admin"}) {
            Session s=csrf(null);
            mvc.perform(post("/api/v1/auth/login").session(s.session()).header("X-CSRF-TOKEN",s.token()).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(java.util.Map.of("username",name,"password",name.equals("disabled")?PASSWORD:"incorrect"))))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("code").value("INVALID_CREDENTIALS"));
            mvc.perform(get("/api/v1/me").session(s.session())).andExpect(status().isUnauthorized());
        }
    }
    @Test void loginRotatesSessionAndCsrfAndRestoresIdentity() throws Exception {
        Session s=csrf(null); String oldId=s.session().getId();
        mvc.perform(post("/api/v1/auth/login").session(s.session()).header("X-CSRF-TOKEN",s.token()).contentType(MediaType.APPLICATION_JSON)
            .content(mapper.writeValueAsString(java.util.Map.of("username","admin","password",PASSWORD))))
            .andExpect(status().isOk()).andExpect(jsonPath("roles[0]").value("ADMIN"));
        assertNotEquals(oldId,s.session().getId());
        Session fresh=csrf(s.session()); assertNotEquals(s.token(),fresh.token());
        mvc.perform(get("/api/v1/me").session(s.session())).andExpect(status().isOk()).andExpect(jsonPath("displayName").value("Nhân viên ADMIN"));
        mvc.perform(post("/api/v1/auth/logout").session(s.session()).header("X-CSRF-TOKEN",s.token())).andExpect(status().isForbidden());
    }
    @Test void operatorAndAuditorCannotReadAdminApiDirectly() throws Exception {
        for(String role:new String[]{"operator","auditor"}) {
            Session s=login(role);
            mvc.perform(get("/api/v1/system/status").session(s.session())).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/admin/users").session(s.session())).andExpect(status().isForbidden());
        }
    }
    @Test void adminListIsBoundedAndNeverContainsPasswordHashes() throws Exception {
        Session s=login("admin");
        var body=mvc.perform(get("/api/v1/admin/users?size=2&page=0").session(s.session())).andExpect(status().isOk())
            .andExpect(jsonPath("items.length()").value(2)).andExpect(jsonPath("total").value(4)).andReturn().getResponse().getContentAsString();
        assertFalse(body.contains("password")); assertFalse(body.contains("$2a$"));
        mvc.perform(get("/api/v1/admin/users?size=101").session(s.session())).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/admin/users?page=-1").session(s.session())).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/admin/users?page=bad").session(s.session())).andExpect(status().isBadRequest());
    }
    @Test void logoutRequiresCsrfThenInvalidatesSession() throws Exception {
        Session s=login("admin");
        mvc.perform(post("/api/v1/auth/logout").session(s.session())).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/auth/logout").session(s.session()).header("X-CSRF-TOKEN",s.token())).andExpect(status().isNoContent());
        assertTrue(s.session().isInvalid());
        mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
    }
    @Test void malformedAndUnknownFieldsRejected() throws Exception {
        Session s=csrf(null);
        mvc.perform(post("/api/v1/auth/login").session(s.session()).header("X-CSRF-TOKEN",s.token()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"username\":\"admin\",\"password\":\"ignored\",\"role\":\"ADMIN\"}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/auth/login").session(s.session()).header("X-CSRF-TOKEN",s.token()).contentType(MediaType.APPLICATION_JSON)
            .content(mapper.writeValueAsString(java.util.Map.of("username","admin","password","ế".repeat(30)))))
            .andExpect(status().isBadRequest());
    }
    @Test void transactionsAreAvailableOnlyWithAnAuthenticatedSession() throws Exception {
        Session s=login("admin");
        mvc.perform(get("/api/v1/transactions")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/transactions").session(s.session())).andExpect(status().isOk()).andExpect(jsonPath("items").isArray());
    }
    private vn.transport.backend.identity.AdminBootstrap bootstrap(boolean enabled, String name, String password) {
        var bootstrap=new vn.transport.backend.identity.AdminBootstrap(jdbc,encoder,enabled,name,password,
            "127.0.0.1","jdbc:mysql://127.0.0.1:3307/transport_admin_test");
        beanFactory.autowireBean(bootstrap);
        return bootstrap;
    }
    @Test @org.springframework.transaction.annotation.Transactional
    void initializesAdminOnceWithHashAndRoleEvenWhenOtherUsersExist() throws Exception {
        bootstrap(true,"seed_admin","Admin@123456").run(null);
        String hash=jdbc.queryForObject("SELECT password_hash FROM users WHERE username='seed_admin'",String.class);
        assertNotEquals("Admin@123456",hash); assertTrue(encoder.matches("Admin@123456",hash));
        assertEquals("ADMIN",jdbc.queryForObject("SELECT role_name FROM user_roles ur JOIN users u ON ur.user_id=u.id WHERE u.username='seed_admin'",String.class));
        bootstrap(true,"seed_admin","Another-test-password").run(null);
        assertEquals(hash,jdbc.queryForObject("SELECT password_hash FROM users WHERE username='seed_admin'",String.class));
        assertEquals(1L,jdbc.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE actor='seed_admin' AND action='ADMIN_BOOTSTRAP'",Long.class));
        Session session=csrf(null);
        mvc.perform(post("/api/v1/auth/login").session(session.session()).header("X-CSRF-TOKEN",session.token())
            .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(java.util.Map.of("username","seed_admin","password","Admin@123456"))))
            .andExpect(status().isOk()).andExpect(jsonPath("roles[0]").value("ADMIN"));
    }
    @Test @org.springframework.transaction.annotation.Transactional
    void bootstrapDoesNotPromoteExistingOperatorOrResetPassword() {
        String before=jdbc.queryForObject("SELECT password_hash FROM users WHERE username='operator'",String.class);
        bootstrap(true,"operator","Admin@123456").run(null);
        assertEquals(before,jdbc.queryForObject("SELECT password_hash FROM users WHERE username='operator'",String.class));
        assertEquals("USER",jdbc.queryForObject("SELECT role_name FROM user_roles ur JOIN users u ON ur.user_id=u.id WHERE u.username='operator'",String.class));
    }
    @Test @org.springframework.transaction.annotation.Transactional
    void disabledOrInvalidBootstrapDoesNotCreateAccount() {
        bootstrap(false,"no_seed","Admin@123456").run(null);
        assertThrows(IllegalStateException.class,()->bootstrap(true,"bad_seed","short").run(null));
        assertEquals(0L,jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE username IN ('no_seed','bad_seed')",Long.class));
    }
    @Test void publicDemoCredentialsRequireLoopbackServerAndDatabase() {
        assertThrows(IllegalStateException.class,()->new vn.transport.backend.identity.AdminBootstrap(jdbc,encoder,true,
            "admin","Admin@123456","0.0.0.0","jdbc:mysql://127.0.0.1:3306/transport_admin"));
        assertThrows(IllegalStateException.class,()->new vn.transport.backend.identity.AdminBootstrap(jdbc,encoder,true,
            "admin","Admin@123456","127.0.0.1","jdbc:mysql://db.example.test:3306/transport_admin"));
    }
    @Test void statusReportsActualSchemaAndNoInventedCardMetrics() throws Exception {
        Session s=login("admin");
        mvc.perform(get("/api/v1/system/status").session(s.session())).andExpect(status().isOk())
            .andExpect(jsonPath("database").value("CONNECTED")).andExpect(jsonPath("schemaVersion").value("26"))
            .andExpect(jsonPath("modules[1].status").value("READY")).andExpect(jsonPath("balance").doesNotExist());
    }
}
