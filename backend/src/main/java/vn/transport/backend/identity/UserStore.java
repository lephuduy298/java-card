package vn.transport.backend.identity;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.security.core.userdetails.*;
@Repository
public class UserStore implements UserDetailsService {
    private final JdbcTemplate jdbc;
    @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();
    public UserStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override public UserDetails loadUserByUsername(String username) {
        return loadToken(loginToken(username));
    }
    /** Trusted server-side actor IDs only. External authentication always uses loadUserByUsername. */
    public UserDetails loadInternal(String actor){return loadToken(actor);}
    private UserDetails loadToken(String token){
        var users = jdbc.query("SELECT username, password_hash, enabled, auth_version, id, activation_required FROM users WHERE username = ?",
            (rs, row) -> new StoredUser(rs.getString(1), rs.getString(2), rs.getBoolean(3)&&!rs.getBoolean(6), rs.getLong(4),rs.getLong(5)),token);
        if (users.isEmpty()) throw new UsernameNotFoundException("User not found");
        var stored = users.getFirst();
        var roles = roles(stored.username());
        if (roles.isEmpty()) throw new UsernameNotFoundException("Account has no supported role");
        var user=User.withUsername(stored.username()).password(stored.hash()).disabled(!stored.enabled())
            .roles(roles.toArray(String[]::new)).build();
        return new AccountPrincipal(user,stored.version(),stored.id());
    }
    public static long accountId(org.springframework.security.core.Authentication auth,JdbcTemplate db){
        if(auth.getPrincipal() instanceof AccountPrincipal principal)return principal.accountId();
        return db.queryForObject("SELECT id FROM users WHERE username=?",Long.class,auth.getName());
    }
    public UserView viewById(long id){return jdbc.queryForObject("SELECT * FROM users WHERE id=?",this::viewRow,id);}
    private UserView viewRow(java.sql.ResultSet rs,int row)throws java.sql.SQLException{
        long id=rs.getLong("id");String token=rs.getString("username");
        String login=storage.enabled()?storage.text(rs,"users",Long.toString(id),"login_value"):token;
        return new UserView(id,login,storage.text(rs,"users",Long.toString(id),"display_name"),rs.getBoolean("enabled"),rolesById(id),linkedCard(id),storage.text(rs,"users",Long.toString(id),"phone_number"),rs.getBoolean("activation_required"),token);
    }
    public String loginToken(String login){String canonical=PhoneNumbers.login(login);return storage.lookup("login",storage.enabled()?canonical.toLowerCase(Locale.ROOT):canonical);}
    public String internal(String name){
        if(!storage.enabled())return name;
        if(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE username=?",Integer.class,name)>0)return name;
        return loginToken(name);
    }
    public String phone(long id){return jdbc.queryForObject("SELECT phone_number FROM users WHERE id=?",(rs,n)->storage.readText("users",Long.toString(id),"phone_number",rs.getObject(1)),id);}
    public long create(String login,String display,String hash,String phone,boolean activation){
        String token=loginToken(login);
        if(!storage.enabled())jdbc.update("INSERT INTO users(username,display_name,password_hash,phone_number,activation_required) VALUES(?,?,?,?,?)",token,display,hash,phone,activation);
        else{
            jdbc.update("INSERT INTO users(username,password_hash,activation_required,phone_lookup) VALUES(?,?,?,?)",token,hash,activation,storage.lookup("phone",phone));
        }
        long id=jdbc.queryForObject("SELECT id FROM users WHERE username=?",Long.class,token);
        if(storage.enabled())jdbc.update("UPDATE users SET login_value=?,display_name=?,phone_number=? WHERE id=?",storage.write("users",Long.toString(id),"login_value",login),storage.write("users",Long.toString(id),"display_name",display),storage.write("users",Long.toString(id),"phone_number",phone),id);
        return id;
    }
    public void changePhone(long id,String phone,boolean changeLogin){
        String key=Long.toString(id);
        if(changeLogin)jdbc.update("UPDATE users SET username=?,phone_number=?,auth_version=auth_version+1 WHERE id=?",loginToken(phone),storage.write("users",key,"phone_number",phone),id);
        else jdbc.update("UPDATE users SET phone_number=?,auth_version=auth_version+1 WHERE id=?",storage.write("users",key,"phone_number",phone),id);
        if(storage.enabled()){
            jdbc.update("UPDATE users SET phone_lookup=? WHERE id=?",storage.lookup("phone",phone),id);
            if(changeLogin)jdbc.update("UPDATE users SET login_value=? WHERE id=?",storage.write("users",key,"login_value",phone),id);
        }
    }
    public List<String> rolesById(long id){return jdbc.queryForList("SELECT role_name FROM user_roles WHERE user_id=? AND role_name IN ('ADMIN','USER') ORDER BY role_name",String.class,id);}
    public List<String> roles(String username) {
        return jdbc.queryForList("SELECT ur.role_name FROM user_roles ur JOIN users u ON u.id=ur.user_id WHERE u.username=? AND ur.role_name IN ('ADMIN','USER') ORDER BY ur.role_name", String.class, username);
    }
    public UserView view(String username) {
        return jdbc.queryForObject("SELECT * FROM users WHERE username=?",this::viewRow,internal(username));
    }
    public List<UserView> list(int limit, int offset) {
        return jdbc.query("SELECT * FROM users ORDER BY id LIMIT ? OFFSET ?",this::viewRow,limit,offset);
    }
    public LinkedCard linkedCard(long userId) {
        var cards=jdbc.query("SELECT c.* FROM user_cards uc JOIN card_issuances c ON c.card_handle=uc.card_handle WHERE uc.user_id=?",
            (rs,n)->new LinkedCard(rs.getString("id"),rs.getString("card_handle"),storage.enabled()?storage.text(rs,"card_issuances",rs.getString("card_handle"),"card_code_value"):rs.getString("card_code")),userId);
        return cards.isEmpty()?null:cards.getFirst();
    }
    public record LinkedCard(String id,String cardHandle,String cardCode) { }
    public record UserView(long id, String username, String displayName, boolean enabled, List<String> roles, LinkedCard card, String phoneNumber, boolean activationRequired,String actorId) { }
    public static final class AccountPrincipal extends User {
        private final long version;
        private final long accountId;
        public AccountPrincipal(UserDetails user,long version,long accountId) {
            super(user.getUsername(),user.getPassword(),user.isEnabled(),true,true,true,user.getAuthorities());
            this.version=version;this.accountId=accountId;
        }
        public long version() { return version; }
        public long accountId() { return accountId; }
    }
    private record StoredUser(String username, String hash, boolean enabled, long version, long id) { }
}
