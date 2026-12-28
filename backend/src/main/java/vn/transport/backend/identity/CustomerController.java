package vn.transport.backend.identity;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import vn.transport.backend.issuance.IssuanceFailure;
import vn.transport.backend.wallet.TopUpService;
import vn.transport.backend.travel.TravelService;

@RestController
@RequestMapping("/api/v1/customer")
public class CustomerController {
    private final JdbcTemplate db;
 @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();

    private final TopUpService wallets;
    private final TravelService travel;
    public CustomerController(JdbcTemplate db,TopUpService wallets,TravelService travel) {
        this.db=db;this.wallets=wallets;this.travel=travel;
    }
    /** Resolve ownership from the authenticated account, never from a caller-supplied card ID. */
    @GetMapping("/card") @Transactional(readOnly=true)
    public Map<String,Object> card(Authentication auth) {
        if(auth==null||auth.getAuthorities().stream().noneMatch(a->a.getAuthority().equals("ROLE_USER")))
            throw new IssuanceFailure(403,"ACCESS_DENIED","Cần tài khoản người dùng.");
        var cards=db.queryForList("SELECT c.id,c.card_handle AS cardHandle,c.card_code AS cardCode,c.status,p.full_name AS fullName,p.birth_date AS birthDate,p.priority_code AS priorityCode,p.phone_number AS phoneNumber,COALESCE(m.status,'ACTIVE') AS managementStatus FROM users u JOIN user_cards uc ON uc.user_id=u.id JOIN card_issuances c ON c.card_handle=uc.card_handle LEFT JOIN card_profiles p ON p.card_handle=c.card_handle LEFT JOIN card_management m ON m.card_handle=c.card_handle WHERE u.id=? AND u.enabled=1 AND c.status='CONFIRMED'",UserStore.accountId(auth,db));
        var result=new LinkedHashMap<String,Object>();
        if(cards.isEmpty()) { result.put("card",null);return result; }
        var card=cards.getFirst();String handle=(String)card.get("cardHandle");
        if(storage.enabled()){
          card.put("cardCode",db.queryForObject("SELECT card_code_value FROM card_issuances WHERE card_handle=?",(r,n)->storage.readText("card_issuances",handle,"card_code_value",r.getObject(1)),handle));
          card.put("fullName",storage.readText("card_profiles",handle,"full_name",card.get("fullName")));
          card.put("birthDate",storage.readDate("card_profiles",handle,"birth_date",card.get("birthDate")));
          card.put("priorityCode",storage.readInt("card_profiles",handle,"priority_code",card.get("priorityCode")));
          card.put("phoneNumber",storage.readText("card_profiles",handle,"phone_number",card.get("phoneNumber")));
        }
        result.put("card",card);result.put("wallet",wallets.snapshot(handle));result.put("travel",travel.snapshot(handle));
        result.put("dataSource","SYNCED_SNAPSHOT");
        return result;
    }
}
