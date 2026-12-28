package vn.transport.backend.security.storage;

import java.nio.file.Path;
import java.util.Set;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.*;

@Configuration
public class StorageConfiguration {
    @Bean StoredFields storedFields(@Value("${app.storage.encrypted:false}")boolean encrypted,
            @Value("${app.storage.key-file:}")String file)throws java.io.IOException{
        if(!encrypted)return new StoredFields();
        if(file.isBlank())throw new IllegalStateException("Cần app.storage.key-file cho database mã hóa.");
        return new StoredFields(DatabaseKeyRing.load(vn.transport.backend.common.ProjectFiles.resolve(file)));
    }
    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="app.storage.encrypted",havingValue="false",matchIfMissing=true)
    FlywayMigrationStrategy plaintextSchemaGuard(DataSource source){
        return flyway->{
            try(var c=source.getConnection()){
                String database=c.getCatalog();
                try(var r=c.getMetaData().getTables(database,null,"encrypted_storage_version",new String[]{"TABLE"})){
                    if(r.next())throw new IllegalStateException("Database đã mã hóa; phải chạy cấu hình encrypted với đúng file khóa, không được mở bằng chế độ bản rõ.");
                }
            }catch(java.sql.SQLException ex){throw new IllegalStateException("Không kiểm tra được chế độ database.",ex);}
            flyway.migrate();
        };
    }
    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="app.storage.encrypted",havingValue="true")
    FlywayMigrationStrategy encryptedSchemaGuard(StoredFields fields,DataSource source){
        return flyway->{
            try(var c=source.getConnection();var s=c.createStatement()){
                String database;try(var r=s.executeQuery("SELECT DATABASE()")){r.next();database=r.getString(1);}
                if(!Set.of("transport_crypto_test","transport_crypto_demo","transport_admin").contains(database))
                    throw new IllegalStateException("Schema không thuộc danh sách cho phép mã hóa; chỉ khởi tạo schema rỗng hoặc mở schema đã có marker hợp lệ.");
                boolean marker=false;
                try(var r=c.getMetaData().getTables(database,null,"encrypted_storage_version",new String[]{"TABLE"})){marker=r.next();}
                if(!marker){
                    try(var r=s.executeQuery("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()")){
                        r.next();if(r.getLong(1)!=0)throw new IllegalStateException("DB chưa có marker mã hóa phải rỗng; không chuyển dữ liệu cũ.");
                    }
                }else try(var r=s.executeQuery("SELECT version FROM encrypted_storage_version")){
                    if(!r.next()||r.getInt(1)!=1)throw new IllegalStateException("Phiên bản lưu trữ không hợp lệ.");
                }
            }catch(java.sql.SQLException ex){throw new IllegalStateException("Không kiểm tra được schema mã hóa.",ex);}
            flyway.migrate();
        };
    }
}
