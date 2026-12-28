import java.time.*;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import vn.transport.backend.issuance.*;
import vn.transport.backend.maintenance.RequestPhotoStore;

/** Isolated Android acceptance fixture. Refuses every schema except transport_admin_test on port 3308. */
public final class AndroidAppFixture {
    public static void main(String[] args) throws Exception {
        String url=System.getenv("ANDROID_TEST_DB_URL"),password=System.getenv("ANDROID_TEST_DB_PASSWORD");
        if(url==null||!url.startsWith("jdbc:mysql://127.0.0.1:3308/transport_admin_test?"))throw new IllegalStateException("Android fixture requires the dedicated test database on port 3308.");
        var db=new JdbcTemplate(new DriverManagerDataSource(url,"transport_app",password));
        if(!"transport_admin_test".equals(db.queryForObject("SELECT DATABASE()",String.class)))throw new IllegalStateException("Wrong test schema.");
        if(Arrays.asList(args).contains("--clean")) {
            var handles=db.queryForList("SELECT card_handle FROM card_issuances WHERE created_by='android_fixture'",String.class);
            for(String handle:handles){
                db.update("DELETE FROM user_cards WHERE card_handle=?",handle);
                db.update("DELETE FROM top_up_intents WHERE card_handle=?",handle);
                db.update("DELETE FROM travel_intents WHERE card_handle=?",handle);
                db.update("DELETE FROM card_wallets WHERE card_handle=?",handle);
                db.update("DELETE FROM card_management WHERE card_handle=?",handle);
                db.update("DELETE FROM card_profiles WHERE card_handle=?",handle);
                db.update("DELETE FROM card_issuances WHERE card_handle=? AND created_by='android_fixture'",handle);
            }
            db.update("DELETE ur FROM user_roles ur JOIN users u ON u.id=ur.user_id WHERE u.username='android_demo'");
            db.update("DELETE FROM users WHERE username='android_demo'");
            db.update("DELETE FROM terminals WHERE terminal_id='ANDROID-TEST-COUNTER' AND NOT EXISTS(SELECT 1 FROM card_issuances c WHERE c.terminal_id='ANDROID-TEST-COUNTER')");
            System.out.println("Android acceptance fixture removed from the dedicated test schema.");return;
        }
        db.update("INSERT IGNORE INTO users(username,display_name,password_hash) VALUES('android_demo','Nguyễn Minh Anh',?)",new BCryptPasswordEncoder(12).encode("Android-demo-password-2026"));
        db.update("UPDATE users SET password_hash=?,enabled=1,auth_version=auth_version+1 WHERE username='android_demo'",new BCryptPasswordEncoder(12).encode("Android-demo-password-2026"));
        long user=db.queryForObject("SELECT id FROM users WHERE username='android_demo'",Long.class);
        db.update("INSERT IGNORE INTO user_roles(user_id,role_name) VALUES(?,'USER')",user);
        String terminal="ANDROID-TEST-COUNTER",actor="android_fixture";
        db.update("INSERT IGNORE INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Android test','QUAY_DICH_VU',?)",terminal,TerminalBootstrap.hash("a".repeat(64)));
        var old=db.queryForList("SELECT card_handle FROM user_cards WHERE user_id=?",String.class,user);
        String handle;
        if(old.isEmpty()){
            var issuance=new IssuanceService(db,new RequestPhotoStore(db),new CardCodeGenerator(db));
            var c=issuance.reserve(UUID.randomUUID(),"Nguyễn Minh Anh",LocalDate.of(2005,3,10),1,actor,terminal);
            issuance.confirm(UUID.fromString(c.id()),new IssuanceService.Confirmation(2,1,c.cardHandle(),c.cardCode(),c.fullName(),c.birthDate(),1),actor,terminal);
            handle=c.cardHandle();db.update("INSERT INTO user_cards(user_id,card_handle,linked_by) VALUES(?,?,?)",user,handle,actor);
        }else handle=old.getFirst();
        LocalDate today=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        String passes=new ObjectMapper().writeValueAsString(List.of(Map.of("scope",1,"start",today.minusDays(3).toString(),"end",today.plusDays(26).toString()),Map.of("scope",2,"start",today.plusDays(30).toString(),"end",today.plusDays(59).toString()),Map.of("scope",1,"start",today.minusDays(60).toString(),"end",today.minusDays(31).toString())));
        db.update("INSERT INTO card_wallets(card_handle,counter,balance,pass_bookings) VALUES(?,3,125000,?) ON DUPLICATE KEY UPDATE balance=125000,pass_bookings=VALUES(pass_bookings),observed_at=CURRENT_TIMESTAMP(6)",handle,passes);
        if(db.queryForObject("SELECT COUNT(*) FROM top_up_intents WHERE card_handle=?",Long.class,handle)==0){
            db.update("INSERT INTO top_up_intents(id,card_handle,expected_counter,amount,balance_before,status,digest,created_by,terminal_id,counter,balance_after,confirmed_at) VALUES(?,?,0,125000,0,'SUCCESS',?,?,?,1,125000,CURRENT_TIMESTAMP(6))",UUID.randomUUID().toString(),handle,"b".repeat(64),actor,terminal);
            for(String kind:List.of("TRIP","RENEW"))db.update("INSERT INTO travel_intents(id,card_handle,expected_counter,balance_before,kind,route,station,request_date,allow_wallet,fee_confirmed,fee,status,digest,created_by,terminal_id,predicted_charge,predicted_balance,predicted_result,predicted_reason,predicted_pass_scope,charge,balance_after,created_at,confirmed_at) VALUES(?,?,1,125000,?,1,1,?,1,?,?,'SUCCESS',?,?,?,0,125000,'SUCCESS','OK',0,0,125000,TIMESTAMPADD(MINUTE,-10,CURRENT_TIMESTAMP(6)),CURRENT_TIMESTAMP(6))",UUID.randomUUID().toString(),handle,kind,today,kind.equals("RENEW"),kind.equals("RENEW")?80000:0,"c".repeat(64),actor,terminal);
        }
        System.out.println("Android test fixture ready in isolated transport_admin_test: android_demo (3 transactions and 3 pass periods).");
    }
}
