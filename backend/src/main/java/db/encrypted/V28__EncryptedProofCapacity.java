package db.encrypted;
import org.flywaydb.core.api.migration.*;
/** DDL for the new encrypted schemas only; no conversion/backfill. */
public final class V28__EncryptedProofCapacity extends BaseJavaMigration {
    @Override public void migrate(Context context)throws Exception{
        try(var s=context.getConnection().createStatement()){
            for(String table:java.util.List.of("card_operations","travel_intents","top_up_intents")){
                s.execute("ALTER TABLE "+table+" MODIFY authorization_body BLOB NULL, MODIFY card_proof BLOB NULL");
            }
        }
    }
}
