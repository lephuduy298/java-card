package vn.transport.backend.identity;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.transport.backend.issuance.IssuanceFailure;

/** Durable account work only; never replays a card write. */
@Configuration @EnableScheduling
public class AccountProvisioner {
    private final JdbcTemplate db;
 @org.springframework.beans.factory.annotation.Autowired private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();
private final PassengerAccounts accounts;
    public AccountProvisioner(JdbcTemplate db,PassengerAccounts accounts){this.db=db;this.accounts=accounts;}
    @Scheduled(fixedDelay=3000,initialDelay=10000) public void process(){
        for(String handle:db.queryForList("SELECT c.card_handle FROM card_issuances c LEFT JOIN user_cards uc ON uc.card_handle=c.card_handle WHERE c.status='CONFIRMED' AND c.account_requested=TRUE AND c.account_error IS NULL AND uc.user_id IS NULL LIMIT 20",String.class)){
            try{accounts.provision(handle);}catch(IssuanceFailure ex){db.update("UPDATE card_issuances SET account_error=? WHERE card_handle=?",storage.write("card_issuances",handle,"account_error",ex.getMessage()),handle);}catch(RuntimeException ignored){/* Retain work for the next pass; do not log personal information. */}
        }
    }
}
