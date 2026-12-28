package vn.transport.backend.issuance;

import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
public class CardPinPolicyController {
    private final JdbcTemplate db;
    public CardPinPolicyController(JdbcTemplate db) { this.db=db; }
    @GetMapping("/api/v1/terminal/cards/{handle}/pin-policy")
    public Map<String,Object> read(@PathVariable String handle) {
        if(!handle.matches("[a-f0-9]{32}"))throw new IssuanceFailure(400,"INVALID_CARD","Định danh thẻ không hợp lệ.");
        var values=db.queryForList("SELECT pin_change_required FROM card_issuances WHERE card_handle=? AND status='CONFIRMED'",Boolean.class,handle);
        if(values.isEmpty())throw new IssuanceFailure(409,"CARD_NOT_CONFIRMED","Thẻ chưa được xác nhận phát hành.");
        return Map.of("cardHandle",handle,"changeRequired",values.getFirst());
    }
}
