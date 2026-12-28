package vn.transport.backend.identity;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.issuance.IssuanceFailure;

@Service
public class CustomerPasswordService {
    private final JdbcTemplate db;private final PasswordEncoder encoder;private final UserStore users;
    public CustomerPasswordService(JdbcTemplate db,PasswordEncoder encoder,UserStore users){this.db=db;this.encoder=encoder;this.users=users;}
    @Transactional
    public void change(Authentication auth,String currentPassword,String newPassword) {
        if(auth==null||!users.rolesById(UserStore.accountId(auth,db)).equals(List.of("USER")))throw new IssuanceFailure(403,"ACCESS_DENIED","Cần tài khoản USER.");
        if(currentPassword==null||currentPassword.isEmpty()||currentPassword.getBytes(StandardCharsets.UTF_8).length>72||newPassword==null||newPassword.length()<8||newPassword.getBytes(StandardCharsets.UTF_8).length>72)
            throw new IssuanceFailure(400,"INVALID_PASSWORD","Mật khẩu mới cần ít nhất 8 ký tự và tối đa 72 byte UTF-8.");
        long accountId=UserStore.accountId(auth,db);
        var rows=db.queryForList("SELECT password_hash,enabled,auth_version FROM users WHERE id=? FOR UPDATE",accountId);
        if(rows.isEmpty()||!Boolean.TRUE.equals(rows.getFirst().get("enabled")))throw new IssuanceFailure(401,"AUTH_REQUIRED","Vui lòng đăng nhập lại.");
        var row=rows.getFirst();
        if(auth.getPrincipal() instanceof UserStore.AccountPrincipal principal&&principal.version()!=((Number)row.get("auth_version")).longValue())throw new IssuanceFailure(401,"SESSION_REVOKED","Vui lòng đăng nhập lại.");
        String hash=(String)row.get("password_hash");
        if(!encoder.matches(currentPassword,hash))throw new IssuanceFailure(400,"CURRENT_PASSWORD_INCORRECT","Mật khẩu hiện tại không đúng.");
        if(encoder.matches(newPassword,hash))throw new IssuanceFailure(400,"PASSWORD_UNCHANGED","Mật khẩu mới phải khác mật khẩu hiện tại.");
        db.update("UPDATE users SET password_hash=?,auth_version=auth_version+1 WHERE id=?",encoder.encode(newPassword),accountId);
        db.update("INSERT INTO audit_logs(actor,action,outcome,target_type) VALUES(?,'PASSWORD_CHANGE','SUCCESS','USER')",auth.getName());
    }
}
