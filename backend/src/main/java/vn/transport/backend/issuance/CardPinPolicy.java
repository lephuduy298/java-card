package vn.transport.backend.issuance;

import org.springframework.jdbc.core.JdbcTemplate;

/** Only the policy is persisted; the PIN itself never reaches the backend. */
public final class CardPinPolicy {
    private CardPinPolicy() { }
    public static boolean required(JdbcTemplate db,String handle) {
        return Boolean.TRUE.equals(db.queryForObject("SELECT pin_change_required FROM card_issuances WHERE card_handle=? FOR UPDATE",Boolean.class,handle));
    }
    public static void requireChanged(JdbcTemplate db,String handle) {
        if(required(db,handle))throw new IssuanceFailure(409,"PIN_CHANGE_REQUIRED","Thẻ mới cần đổi PIN mặc định tại quầy dịch vụ trước khi sử dụng.");
    }
}
