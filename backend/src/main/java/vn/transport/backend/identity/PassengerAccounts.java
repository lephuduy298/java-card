package vn.transport.backend.identity;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.transport.backend.issuance.IssuanceFailure;
import vn.transport.backend.wallet.CounterTopUpAuthority;

/** All account enrollment paths share these ownership and lifecycle transactions. */
@Service
public class PassengerAccounts {
    private final JdbcTemplate db;
    @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();
    @org.springframework.beans.factory.annotation.Autowired private UserStore users;

    private final PasswordEncoder passwords;
    private final CounterTopUpAuthority keys;
    private final SecureRandom random=new SecureRandom();
    private final Map<String,long[]> attempts=new HashMap<>();
    public PassengerAccounts(JdbcTemplate db,PasswordEncoder passwords,CounterTopUpAuthority keys){this.db=db;this.passwords=passwords;this.keys=keys;}
    public record Status(String cardHandle,String phoneNumber,Long userId,String username,String state,String error){}
    public record IssuedCode(String code,String purpose,Instant expiresAt){}
    public record Challenge(UUID id,String payloadHex,Instant expiresAt){}
    public record Result(Status account,IssuedCode issuedCode){}
    static IssuanceFailure fail(int status,String code,String text){return new IssuanceFailure(status,code,text);}
    static String hash(String text){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
    private String secret(){byte[] bytes=new byte[12];random.nextBytes(bytes);return HexFormat.of().formatHex(bytes);}
    private void audit(String actor,String action,String handle){db.update("INSERT INTO audit_logs(actor,action,outcome,target_type,target_id) VALUES(?,?,'SUCCESS','CARD',?)",actor,action,handle);}
    Map<String,Object> lockCard(String handle){
        if(handle==null||!handle.matches("[a-f0-9]{32}"))throw fail(400,"INVALID_CARD","Mã định danh thẻ không hợp lệ.");
        var rows=db.queryForList("SELECT c.status,COALESCE(p.full_name,c.full_name) AS full_name,c.account_error,p.phone_number,COALESCE(m.status,'ACTIVE') AS management_status FROM card_issuances c LEFT JOIN card_profiles p ON p.card_handle=c.card_handle LEFT JOIN card_management m ON m.card_handle=c.card_handle WHERE c.card_handle=? FOR UPDATE",handle);
        if(rows.isEmpty())throw fail(404,"CARD_NOT_FOUND","Không tìm thấy thẻ.");
        var card=rows.getFirst();if(!"CONFIRMED".equals(card.get("status")))throw fail(409,"CARD_NOT_CONFIRMED","Thẻ chưa được xác nhận phát hành.");
        if(storage.enabled()){var snapshot=db.queryForMap("SELECT * FROM card_profiles WHERE card_handle=?",handle);card.put("full_name",storage.readText("card_profiles",handle,"full_name",snapshot.get("full_name")));card.put("phone_number",storage.readText("card_profiles",handle,"phone_number",snapshot.get("phone_number")));}
        return card;
    }
    void noChange(String handle){if(db.queryForObject("SELECT COUNT(*) FROM account_phone_changes WHERE card_handle=? AND status='PENDING'",Integer.class,handle)>0)throw fail(409,"PHONE_CHANGE_PENDING","Thẻ đang đổi số điện thoại. Hoàn tất đối chiếu trước.");}
    void claim(String phone,Long userId,UUID request){
        db.update("INSERT IGNORE INTO account_phone_claims(phone_number) VALUES(?)",storage.lookup("phone",phone));
        var row=db.queryForMap("SELECT user_id,request_id FROM account_phone_claims WHERE phone_number=? FOR UPDATE",storage.lookup("phone",phone));
        if(row.get("user_id")!=null&&!Objects.equals(((Number)row.get("user_id")).longValue(),userId)||row.get("request_id")!=null&&!Objects.equals(row.get("request_id"),request==null?null:request.toString()))throw fail(409,"PHONE_IN_USE","Số điện thoại đã được sử dụng.");
        var users=db.queryForList("SELECT id FROM users WHERE username=? OR "+(storage.enabled()?"phone_lookup":"phone_number")+"=?",Long.class,storage.lookup("login",phone),storage.lookup("phone",phone));
        if(users.stream().anyMatch(id->!id.equals(userId)))throw fail(409,"PHONE_IN_USE","Số điện thoại đã thuộc tài khoản khác. Liên hệ quản trị viên xác minh.");
    }
    public void preflight(String phone){
        phone=PhoneNumbers.required(phone);
        if(db.queryForObject("SELECT COUNT(*) FROM users WHERE username=? OR "+(storage.enabled()?"phone_lookup":"phone_number")+"=?",Integer.class,storage.lookup("login",phone),storage.lookup("phone",phone))>0||db.queryForObject("SELECT COUNT(*) FROM account_phone_claims WHERE phone_number=? AND (user_id IS NOT NULL OR request_id IS NOT NULL)",Integer.class,storage.lookup("phone",phone))>0)throw fail(409,"PHONE_IN_USE","Số điện thoại đã được sử dụng.");
    }
    public Status status(String handle){
        var rows=db.queryForList("SELECT c.status,c.account_error,p.phone_number,u.id,u.username,u.enabled,u.activation_required FROM card_issuances c LEFT JOIN card_profiles p ON p.card_handle=c.card_handle LEFT JOIN user_cards uc ON uc.card_handle=c.card_handle LEFT JOIN users u ON u.id=uc.user_id WHERE c.card_handle=?",handle);
        if(rows.isEmpty())throw fail(404,"CARD_NOT_FOUND","Không tìm thấy thẻ.");var r=rows.getFirst();
        Long id=r.get("id")==null?null:((Number)r.get("id")).longValue();
        String state=id==null?"NOT_ISSUED":!Boolean.TRUE.equals(r.get("enabled"))?"DISABLED":Boolean.TRUE.equals(r.get("activation_required"))?"PENDING_ACTIVATION":"ACTIVE";
        return new Status(handle,storage.readText("card_profiles",handle,"phone_number",r.get("phone_number")),id,id==null?null:users.viewById(id).username(),state,storage.readText("card_issuances",handle,"account_error",r.get("account_error")));
    }
    @Transactional public Status enroll(String handle,String actor){
        var card=lockCard(handle);noChange(handle);
        if(!"ACTIVE".equals(card.get("management_status")))throw fail(409,"CARD_INACTIVE","Thẻ không ở trạng thái hoạt động.");
        String phone=PhoneNumbers.required((String)card.get("phone_number"));Status old=status(handle);
        if(old.userId()!=null){if(!phone.equals(old.username())||!phone.equals(users.phone(old.userId())))throw fail(409,"ACCOUNT_LINK_CONFLICT","Thẻ đã có tài khoản. Quản trị viên cần kiểm tra liên kết.");return old;}
        claim(phone,null,null);
        try{users.create(phone,(String)card.get("full_name"),passwords.encode(secret()+secret()),phone,true);}catch(org.springframework.dao.DuplicateKeyException conflict){throw fail(409,"PHONE_IN_USE","Số điện thoại đã được cấp tài khoản trong yêu cầu khác.");}
        long id=db.queryForObject("SELECT id FROM users WHERE username=?",Long.class,storage.lookup("login",phone));
        db.update("INSERT INTO user_roles(user_id,role_name) VALUES(?,'USER')",id);
        db.update("INSERT INTO user_cards(user_id,card_handle,linked_by) VALUES(?,?,?)",id,handle,actor);
        db.update("UPDATE account_phone_claims SET user_id=?,request_id=NULL WHERE phone_number=?",id,storage.lookup("phone",phone));
        db.update("UPDATE card_issuances SET account_error=NULL WHERE card_handle=?",handle);
        audit(actor,"ACCOUNT_ENROLLED",handle);return status(handle);
    }
    @Transactional public Status provision(String handle){
        lockCard(handle);
        if(!Boolean.TRUE.equals(db.queryForObject("SELECT account_requested FROM card_issuances WHERE card_handle=?",Boolean.class,handle)))return status(handle);
        String actor=db.queryForObject("SELECT created_by FROM card_issuances WHERE card_handle=?",String.class,handle);
        return enroll(handle,actor);
    }
    @Transactional public IssuedCode issueCode(String handle,String purpose,String actor){
        lockCard(handle);noChange(handle);Status account=status(handle);
        if(account.userId()==null)throw fail(409,"ACCOUNT_REQUIRED","Thẻ chưa được cấp tài khoản.");
        var user=db.queryForMap("SELECT enabled,activation_required,auth_version,phone_number FROM users WHERE id=? FOR UPDATE",account.userId());
        if(!Boolean.TRUE.equals(user.get("enabled")))throw fail(409,"ACCOUNT_DISABLED","Tài khoản đang ngưng hoạt động.");
        if(user.get("phone_number")==null||!Objects.equals(users.phone(account.userId()),account.phoneNumber()))throw fail(409,"ACCOUNT_PHONE_MISMATCH","Cần xác minh và cập nhật SĐT của tài khoản trước khi cấp mã.");
        if(!Set.of("ACTIVATE","RESET").contains(Objects.toString(purpose,""))||Boolean.TRUE.equals(user.get("activation_required"))!=purpose.equals("ACTIVATE"))throw fail(409,"ACCOUNT_STATE","Chọn mã phù hợp trạng thái tài khoản.");
        // Do not let an unlinked/reassigned account consume a former card's outstanding code.
        db.update("UPDATE account_codes SET consumed_at=CURRENT_TIMESTAMP(6) WHERE user_id=? AND consumed_at IS NULL",account.userId());
        Instant expires=Instant.now().plus(purpose.equals("ACTIVATE")?Duration.ofMinutes(5):Duration.ofHours(24));
        for(int attempt=0;attempt<32;attempt++){
            String code=purpose.equals("ACTIVATE")?String.format(Locale.ROOT,"%06d",random.nextInt(1_000_000)):secret();
            String digest=hash(code);
            // Historical hashes are unique too. Never reuse an old code or change the
            // internal random password generator when shortening the activation code.
            if(db.queryForObject("SELECT COUNT(*) FROM account_codes WHERE code_hash=?",Integer.class,digest)>0)continue;
            try{
                db.update("INSERT INTO account_codes(id,user_id,purpose,code_hash,auth_version,expires_at) VALUES(?,?,?,?,?,?)",UUID.randomUUID().toString(),account.userId(),purpose,digest,user.get("auth_version"),Timestamp.from(expires));
            }catch(org.springframework.dao.DuplicateKeyException collision){continue;}
            audit(actor,purpose.equals("ACTIVATE")?"ACTIVATION_CODE_ISSUED":"RECOVERY_CODE_ISSUED",handle);
            return new IssuedCode(code,purpose,expires);
        }
        throw fail(503,"CODE_ISSUE_BUSY","Chưa tạo được mã mới. Vui lòng thử lại.");
    }
    private synchronized void throttle(String key,int max){
        long now=System.currentTimeMillis();attempts.entrySet().removeIf(e->e.getValue()[0]+300000<=now);
        if(!attempts.containsKey(key)&&attempts.size()>=10000)throw fail(429,"CODE_RATE_LIMIT","Thử lại sau ít phút.");
        if(++attempts.computeIfAbsent(key,k->new long[]{now,0})[1]>max)throw fail(429,"CODE_RATE_LIMIT","Quá nhiều lần thử. Thử lại sau 5 phút.");
    }
    @Transactional public void redeem(String phone,String code,String password,String confirmation,String purpose,String address){
        throttle("ip:"+address,50);
        String canonical=PhoneNumbers.required(phone);throttle("phone:"+hash(canonical),8);
        if(password==null||password.length()<8||password.getBytes(StandardCharsets.UTF_8).length>72||!password.equals(confirmation))throw fail(400,"INVALID_PASSWORD","Mật khẩu cần ít nhất 8 ký tự, tối đa 72 byte UTF-8 và xác nhận trùng khớp.");
        var users=db.queryForList("SELECT id,enabled,activation_required,auth_version FROM users WHERE "+(storage.enabled()?"phone_lookup":"phone_number")+"=? FOR UPDATE",storage.lookup("phone",canonical));
        var invalid=fail(400,"INVALID_ACCOUNT_CODE","Số điện thoại hoặc mã không hợp lệ, đã dùng hoặc hết hạn.");
        if(users.isEmpty())throw invalid;var user=users.getFirst();long id=((Number)user.get("id")).longValue();
        if(!Boolean.TRUE.equals(user.get("enabled"))||!Set.of("ACTIVATE","RESET").contains(Objects.toString(purpose,""))||Boolean.TRUE.equals(user.get("activation_required"))!=purpose.equals("ACTIVATE"))throw invalid;
        if(db.queryForObject("SELECT COUNT(*) FROM user_roles WHERE user_id=? AND role_name='USER'",Integer.class,id)!=1)throw invalid;
        var codes=db.queryForList("SELECT id FROM account_codes WHERE user_id=? AND purpose=? AND code_hash=? AND auth_version=? AND consumed_at IS NULL AND expires_at>CURRENT_TIMESTAMP(6) AND (purpose<>'ACTIVATE' OR created_at>DATE_SUB(CURRENT_TIMESTAMP(6),INTERVAL 5 MINUTE)) FOR UPDATE",id,purpose,hash(Objects.toString(code,"").trim()),user.get("auth_version"));
        if(codes.isEmpty())throw invalid;
        db.update("UPDATE users SET password_hash=?,activation_required=FALSE,auth_version=auth_version+1 WHERE id=?",passwords.encode(password),id);
        db.update("UPDATE account_codes SET consumed_at=CURRENT_TIMESTAMP(6) WHERE user_id=? AND consumed_at IS NULL",id);
        db.update("UPDATE account_enrollments SET consumed_at=CURRENT_TIMESTAMP(6) WHERE user_id=? AND consumed_at IS NULL",id);
        db.update("INSERT INTO audit_logs(actor,action,outcome,target_type,target_id) VALUES(?,?,'SUCCESS','USER',?)",storage.lookup("login",canonical),purpose.equals("ACTIVATE")?"ACCOUNT_ACTIVATED":"PASSWORD_RECOVERED",Long.toString(id));
    }
    private void counter(String terminal){if(db.queryForObject("SELECT COUNT(*) FROM terminals WHERE terminal_id=? AND enabled=1 AND role='QUAY_DICH_VU'",Integer.class,terminal)!=1)throw fail(403,"COUNTER_REQUIRED","Thiết bị không được cấp tài khoản hành khách.");}
    @Transactional public Challenge challenge(UUID id,String handle,String purpose,String terminal){
        counter(terminal);var card=lockCard(handle);noChange(handle);
        if(id==null||id.equals(new UUID(0,0))||!Set.of("ENROLL","CODE","STATUS").contains(Objects.toString(purpose,"")))throw fail(400,"INVALID_ENROLLMENT","Yêu cầu không hợp lệ.");
        if(!"ACTIVE".equals(card.get("management_status")))throw fail(409,"CARD_INACTIVE","Thẻ không ở trạng thái hoạt động.");
        String phone=PhoneNumbers.required((String)card.get("phone_number"));
        if(db.queryForObject("SELECT pin_change_required FROM card_issuances WHERE card_handle=?",Boolean.class,handle))throw fail(409,"PIN_CHANGE_REQUIRED","Đổi PIN lần đầu trước khi cấp tài khoản.");
        var old=db.queryForList("SELECT * FROM account_enrollments WHERE id=? FOR UPDATE",id.toString());
        if(!old.isEmpty()){var row=old.getFirst();if(!terminal.equals(row.get("terminal_id"))||!handle.equals(row.get("card_handle"))||!purpose.equals(row.get("purpose")))throw fail(409,"REQUEST_CONFLICT","UUID đã thuộc yêu cầu khác.");return new Challenge(id,HexFormat.of().formatHex(storage.readBytes("account_enrollments",id.toString(),"challenge",(byte[])row.get("challenge"))),((Timestamp)row.get("expires_at")).toInstant());}
        if(db.queryForObject("SELECT COUNT(*) FROM account_enrollments WHERE terminal_id=? AND created_at>DATE_SUB(CURRENT_TIMESTAMP(6),INTERVAL 5 MINUTE)",Integer.class,terminal)>=100)throw fail(429,"ENROLLMENT_RATE_LIMIT","Thiết bị gửi quá nhiều yêu cầu. Thử lại sau.");
        byte[] nonce=new byte[16];random.nextBytes(nonce);int kind=purpose.equals("ENROLL")?1:purpose.equals("CODE")?2:3;
        byte[] body=ByteBuffer.allocate(80).put(new byte[]{'T','A','C','Q',1,(byte)kind}).put(HexFormat.of().parseHex(handle)).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).put(nonce).put(HexFormat.of().parseHex(hash(terminal)),0,16).put(phone.getBytes(StandardCharsets.US_ASCII)).array();
        Instant expires=Instant.now().plusSeconds(120);
        db.update("INSERT INTO account_enrollments(id,card_handle,terminal_id,purpose,challenge,expires_at) VALUES(?,?,?,?,?,?)",id.toString(),handle,terminal,purpose,storage.writeBytes("account_enrollments",id.toString(),"challenge",body),Timestamp.from(expires));
        return new Challenge(id,HexFormat.of().formatHex(body),expires);
    }
    @Transactional public Result complete(UUID id,String proofHex,String terminal){
        counter(terminal);var first=db.queryForList("SELECT card_handle FROM account_enrollments WHERE id=? AND terminal_id=?",String.class,id.toString(),terminal);
        if(first.isEmpty())throw fail(404,"ENROLLMENT_NOT_FOUND","Không tìm thấy yêu cầu của thiết bị.");String handle=first.getFirst();lockCard(handle);noChange(handle);
        var row=db.queryForMap("SELECT * FROM account_enrollments WHERE id=? FOR UPDATE",id.toString());
        if(proofHex==null||!proofHex.matches("[a-fA-F0-9]{192}"))throw fail(400,"INVALID_CARD_PROOF","Thiếu bằng chứng xác thực từ thẻ.");
        byte[] proof=HexFormat.of().parseHex(proofHex),message=Arrays.copyOf(proof,80),expected=storage.readBytes("account_enrollments",id.toString(),"challenge",(byte[])row.get("challenge")).clone();expected[3]='R';
        if(!MessageDigest.isEqual(expected,message)||!MessageDigest.isEqual(keys.accountProofMac(handle,message),Arrays.copyOfRange(proof,80,96)))throw fail(403,"INVALID_CARD_PROOF","Bằng chứng không khớp thẻ và yêu cầu.");
        String purpose=(String)row.get("purpose");
        if(((Timestamp)row.get("expires_at")).toInstant().isBefore(Instant.now()))throw fail(409,"CHALLENGE_EXPIRED","Xác thực hết hạn. Xác thực thẻ và thử lại.");
        if(!new String(expected,70,10,StandardCharsets.US_ASCII).equals(status(handle).phoneNumber()))throw fail(409,"PHONE_CHANGED","Số điện thoại đã thay đổi. Đọc lại thẻ.");
        if(row.get("consumed_at")!=null){if(purpose.equals("CODE"))throw fail(409,"CODE_ALREADY_ISSUED","Mã đã được cấp. Kiểm tra trạng thái và xác nhận cấp mã mới nếu cần.");return new Result(status(handle),null);}
        String actor=vn.transport.backend.issuance.TerminalCredentialFilter.deviceActor(terminal);
        Status account=purpose.equals("ENROLL")?enroll(handle,actor):status(handle);IssuedCode code=null;
        if(purpose.equals("CODE"))code=issueCode(handle,"ACTIVATE",actor);
        db.update("UPDATE account_enrollments SET consumed_at=CURRENT_TIMESTAMP(6),user_id=? WHERE id=?",account.userId(),id.toString());
        return new Result(account,code);
    }
}
