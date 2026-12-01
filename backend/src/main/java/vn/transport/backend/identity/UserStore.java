package vn.transport.backend.identity;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.security.core.userdetails.*;
@Repository
public class UserStore implements UserDetailsService {
    private final JdbcTemplate jdbc;
    public UserStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override public UserDetails loadUserByUsername(String username) {
        var users = jdbc.query("SELECT username, password_hash, enabled FROM users WHERE username = ?",
            (rs, row) -> new StoredUser(rs.getString(1), rs.getString(2), rs.getBoolean(3)), username);
        if (users.isEmpty()) throw new UsernameNotFoundException("User not found");
        var stored = users.getFirst();
        var roles = roles(stored.username());
        return User.withUsername(stored.username()).password(stored.hash()).disabled(!stored.enabled())
            .roles(roles.toArray(String[]::new)).build();
    }
    public List<String> roles(String username) {
        return jdbc.queryForList("SELECT ur.role_name FROM user_roles ur JOIN users u ON u.id=ur.user_id WHERE u.username=? ORDER BY ur.role_name", String.class, username);
    }
    public UserView view(String username) {
        return jdbc.queryForObject("SELECT id, username, display_name, enabled FROM users WHERE username=?",
            (rs, row) -> new UserView(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBoolean(4), roles(username)), username);
    }
    public List<UserView> list(int limit, int offset) {
        return jdbc.query("SELECT id, username, display_name, enabled FROM users ORDER BY id LIMIT ? OFFSET ?",
            (rs, row) -> new UserView(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBoolean(4), roles(rs.getString(2))), limit, offset);
    }
    public record UserView(long id, String username, String displayName, boolean enabled, List<String> roles) { }
    private record StoredUser(String username, String hash, boolean enabled) { }
}
