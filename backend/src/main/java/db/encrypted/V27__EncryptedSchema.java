package db.encrypted;

import java.sql.*;
import java.util.*;
import org.flywaydb.core.api.migration.*;

/** Only reached from the guarded encrypted profile on a newly created schema. No backfill. */
public final class V27__EncryptedSchema extends BaseJavaMigration {
    @Override public void migrate(Context context)throws Exception{
        Connection db=context.getConnection();
        Map<String,List<String>> columns=new LinkedHashMap<>();
        columns.put("card_issuances",List.of("full_name","birth_date","priority_code","phone_number","account_error"));
        columns.put("card_profiles",List.of("full_name","birth_date","priority_code","phone_number"));
        columns.put("card_operations",List.of("full_name","birth_date","priority_code","phone_number"));
        columns.put("users",List.of("display_name","phone_number"));
        columns.put("account_phone_changes",List.of("old_phone","new_phone","reason"));
        columns.put("card_wallets",List.of("balance","pass_scope","pass_start","pass_end","pass_bookings"));
        columns.put("top_up_intents",List.of("amount","balance_before","balance_after"));
        columns.put("travel_intents",List.of("balance_before","fee","predicted_charge","predicted_balance","predicted_pass_scope","predicted_pass_start","predicted_pass_end","balance_after","charge","pass_scope","pass_start","pass_end","predicted_pass_bookings","pass_bookings","requested_start","pricing_quote","predicted_reason","reason"));
        columns.put("customer_card_requests",List.of("payload","result"));
        columns.put("card_usage_events",List.of("amount","balance_after","reason"));
        columns.put("audit_logs",List.of("reason"));
        columns.put("card_management",List.of("reason"));
        columns.put("reconciliation_requests",List.of("reason"));
        try(Statement s=db.createStatement()){
            for(String table:columns.keySet())try(var r=s.executeQuery("SELECT COUNT(*) FROM "+table)){
                r.next();if(r.getLong(1)!=0)throw new IllegalStateException("Encrypted schema must be empty; legacy data migration is not supported.");
            }
            s.execute("ALTER TABLE users DROP INDEX phone_number");
            for(var entry:columns.entrySet()){
                String table=entry.getKey();List<String> checks=new ArrayList<>();
                try(var r=s.executeQuery("SELECT constraint_name FROM information_schema.table_constraints WHERE table_schema=DATABASE() AND table_name='"+table+"' AND constraint_type='CHECK'")){while(r.next())checks.add(r.getString(1));}
                for(String check:checks)s.execute("ALTER TABLE "+table+" DROP CHECK `"+check.replace("`","``")+"`");
                for(String column:entry.getValue())s.execute("ALTER TABLE "+table+" MODIFY "+column+" MEDIUMTEXT CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL");
            }
            s.execute("ALTER TABLE card_issuances MODIFY card_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL, ADD card_code_value TEXT NULL, ADD phone_lookup CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL");
            s.execute("ALTER TABLE card_profiles ADD phone_lookup CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL");
            s.execute("ALTER TABLE users ADD login_value TEXT NULL, ADD phone_lookup CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL UNIQUE");
            s.execute("ALTER TABLE account_phone_claims MODIFY phone_number VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL");
            s.execute("ALTER TABLE account_phone_changes ADD new_phone_lookup CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL");
            for(String table:List.of("card_photos","issuance_request_photos","operation_request_photos"))s.execute("ALTER TABLE "+table+" MODIFY content MEDIUMBLOB NOT NULL");
            s.execute("ALTER TABLE account_enrollments MODIFY challenge BLOB NOT NULL");
            s.execute("ALTER TABLE card_issuances MODIFY credit_key_envelope BLOB NULL");
            for(String table:List.of("top_up_intents","travel_intents")){
                s.execute("ALTER TABLE "+table+" MODIFY card_proof BLOB NULL");
            }
            s.execute("CREATE TABLE encrypted_storage_version(version INT PRIMARY KEY)");s.execute("INSERT INTO encrypted_storage_version VALUES(1)");
        }
    }
}
