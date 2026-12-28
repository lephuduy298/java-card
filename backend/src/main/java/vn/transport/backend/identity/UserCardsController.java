package vn.transport.backend.identity;

import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import vn.transport.backend.issuance.IssuanceFailure;

@RestController
@RequestMapping("/api/v1/admin/users/{userId}/card")
public class UserCardsController {
    private final JdbcTemplate db;
 @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();

    private final UserStore users;
    public UserCardsController(JdbcTemplate db,UserStore users) { this.db=db;this.users=users; }
    public record Link(String cardCode) { }
    private void requireAdmin(Authentication auth) {
        if(auth==null||auth.getAuthorities().stream().noneMatch(a->a.getAuthority().equals("ROLE_ADMIN")))
            throw new IssuanceFailure(403,"ACCESS_DENIED","Cần quyền quản trị.");
    }
    private void lockUser(long id) {
        if(db.queryForList("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,id).isEmpty())
            throw new IssuanceFailure(404,"USER_NOT_FOUND","Không tìm thấy tài khoản.");
    }
    @PutMapping @Transactional
    public UserStore.UserView link(@PathVariable long userId,@RequestBody Link request,Authentication auth) {
        requireAdmin(auth);lockUser(userId);
        var names=db.queryForList("SELECT username FROM users WHERE id=?",String.class,userId);
        var user=users.view(names.getFirst());
        if(!user.enabled()||!user.roles().equals(List.of("USER")))
            throw new IssuanceFailure(409,"PASSENGER_REQUIRED","Chỉ liên kết thẻ cho tài khoản USER đang hoạt động.");
        String code=request.cardCode()==null?"":request.cardCode().trim().toUpperCase(java.util.Locale.ROOT);
        if(code.isBlank()||code.length()>24)throw new IssuanceFailure(400,"INVALID_CARD_CODE","Nhập mã thẻ hợp lệ.");
        var cards=db.queryForList("SELECT c.card_handle,c.status,p.phone_number FROM card_issuances c LEFT JOIN card_profiles p ON p.card_handle=c.card_handle WHERE c.card_code=? FOR UPDATE",storage.lookup("card_code",code));
        if(cards.isEmpty())throw new IssuanceFailure(404,"CARD_NOT_FOUND","Không tìm thấy mã thẻ.");
        var card=cards.getFirst();String handle=(String)card.get("card_handle");
        card.put("phone_number",storage.readText("card_profiles",handle,"phone_number",card.get("phone_number")));
        if(db.queryForObject("SELECT COUNT(*) FROM account_phone_changes WHERE card_handle=? AND status='PENDING'",Integer.class,handle)>0)throw new IssuanceFailure(409,"PHONE_CHANGE_PENDING","Thẻ đang đổi SĐT; đối chiếu trước khi đổi liên kết.");
        if(!"CONFIRMED".equals(card.get("status")))throw new IssuanceFailure(409,"CARD_NOT_CONFIRMED","Chỉ liên kết thẻ đã phát hành thành công.");
        String accountPhone=user.phoneNumber()!=null?user.phoneNumber():user.username().matches("0[35789][0-9]{8}")?user.username():null;
        if(accountPhone!=null&&card.get("phone_number")!=null&&!accountPhone.equals(card.get("phone_number")))throw new IssuanceFailure(409,"ACCOUNT_PHONE_MISMATCH","SĐT trên thẻ khác SĐT của tài khoản. Xác minh và cập nhật số trước khi liên kết.");
        if(db.queryForObject("SELECT COUNT(*) FROM lost_card_reissues r JOIN card_issuances c ON c.id=r.new_issuance_id WHERE c.card_handle=? AND r.status='PENDING'",Integer.class,handle)>0)throw new IssuanceFailure(409,"REISSUE_PENDING","Thẻ đang cấp lại. Hoàn tất luồng cấp lại để liên kết tài khoản.");
        if(user.card()!=null) {
            if(user.card().cardHandle().equals(handle))return user;
            throw new IssuanceFailure(409,"ACCOUNT_ALREADY_LINKED","Tài khoản đã liên kết thẻ. Nếu mất thẻ, dùng Cấp lại thẻ trong chi tiết thẻ báo mất.");
        }
        try {
            db.update("INSERT INTO user_cards(user_id,card_handle,linked_by) VALUES(?,?,?)",userId,handle,auth.getName());
        } catch(DataIntegrityViolationException ex) {
            throw new IssuanceFailure(409,"CARD_ALREADY_LINKED","Thẻ đã liên kết với tài khoản khác.");
        }
        audit(auth,"USER_CARD_LINK",userId,code);
        return users.view(user.username());
    }
    @DeleteMapping @Transactional
    public UserStore.UserView unlink(@PathVariable long userId,Authentication auth) {
        requireAdmin(auth);lockUser(userId);
        String username=db.queryForObject("SELECT username FROM users WHERE id=?",String.class,userId);
        var before=users.linkedCard(userId);
        if(before!=null) {
            if(db.queryForObject("SELECT COUNT(*) FROM lost_card_reissues WHERE user_id=? AND status='PENDING'",Integer.class,userId)>0)throw new IssuanceFailure(409,"REISSUE_PENDING","Hoàn tất cấp lại thẻ trước khi thay đổi liên kết.");
            if(db.queryForObject("SELECT COUNT(*) FROM account_phone_changes WHERE card_handle=? AND status='PENDING'",Integer.class,before.cardHandle())>0)throw new IssuanceFailure(409,"PHONE_CHANGE_PENDING","Thẻ đang đổi SĐT; đối chiếu trước khi hủy liên kết.");
            db.update("UPDATE account_codes SET consumed_at=CURRENT_TIMESTAMP(6) WHERE user_id=? AND consumed_at IS NULL",userId);
            db.update("DELETE FROM user_cards WHERE user_id=?",userId);
            audit(auth,"USER_CARD_UNLINK",userId,before.cardCode());
        }
        return users.view(username);
    }
    private void audit(Authentication auth,String action,long id,String code) {
        storage.audit(db,auth.getName(),action,"USER",Long.toString(id),code);
    }
}
