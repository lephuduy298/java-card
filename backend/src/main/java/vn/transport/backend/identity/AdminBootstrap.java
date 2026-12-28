package vn.transport.backend.identity;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
@Component
public class AdminBootstrap implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(AdminBootstrap.class);
    private final boolean enabled;
    private final JdbcTemplate jdbc;
    @org.springframework.beans.factory.annotation.Autowired private UserStore users;
    private final PasswordEncoder encoder;
    private final String username, password;
    public AdminBootstrap(JdbcTemplate jdbc, PasswordEncoder encoder,
            @Value("${app.bootstrap.enabled:true}") boolean enabled,
            @Value("${app.bootstrap.username}") String username, @Value("${app.bootstrap.password}") String password,
            @Value("${server.address:127.0.0.1}") String serverAddress,
            @Value("${spring.datasource.url}") String datasourceUrl) {
        this.jdbc=jdbc; this.encoder=encoder; this.enabled=enabled; this.username=username; this.password=password;
        if (enabled && "Admin@123456".equals(password)
                && (!isLoopback(serverAddress) || !isLocalDatabase(datasourceUrl))) {
            throw new IllegalStateException("Default demo admin password is allowed only with a loopback server and local MySQL. Set BOOTSTRAP_ADMIN_PASSWORD or disable BOOTSTRAP_ADMIN_ENABLED.");
        }
    }
    @Override @Transactional public void run(ApplicationArguments args) {
        if (!enabled || (username.isBlank() && password.isBlank())) return;
        if (!username.matches("[a-zA-Z0-9._-]{3,64}") || password.length()<12 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72)
            throw new IllegalStateException("Bootstrap requires a valid username, at least 12 password characters and at most 72 UTF-8 bytes");
        String token=users.loginToken(username);
        if (jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE username=?", Long.class, token) != 0) {
            LOG.info("Bootstrap account already exists; account credentials and roles are preserved.");
            return;
        }
        long id=users.create(username,"Quản trị viên",encoder.encode(password),null,false);
        jdbc.update("INSERT INTO user_roles(user_id,role_name) VALUES(?,'ADMIN')",id);
        jdbc.update("INSERT INTO audit_logs(actor,action,outcome) VALUES(?,'ADMIN_BOOTSTRAP','SUCCESS')",token);
        LOG.info("Bootstrap admin account created. Credentials are configured in app.bootstrap; passwords are not logged.");
    }
    private static boolean isLoopback(String address) {
        return "127.0.0.1".equals(address) || "localhost".equalsIgnoreCase(address) || "::1".equals(address);
    }
    private static boolean isLocalDatabase(String url) {
        try {
            java.net.URI uri = java.net.URI.create(url.substring("jdbc:".length()));
            return url.startsWith("jdbc:mysql://") && uri.getHost() != null && isLoopback(uri.getHost());
        } catch (IllegalArgumentException | IndexOutOfBoundsException ex) { return false; }
    }
}
