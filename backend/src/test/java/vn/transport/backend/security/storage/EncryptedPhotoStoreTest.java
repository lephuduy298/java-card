package vn.transport.backend.security.storage;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import vn.transport.backend.maintenance.RequestPhotoStore;
import static org.junit.jupiter.api.Assertions.*;

class EncryptedPhotoStoreTest {
    private static final class Capture extends JdbcTemplate {
        Object[] saved;
        @Override public int update(String sql,Object... args){saved=args;return 1;}
    }
    @Test void issuancePhotoIsEncryptedBeforeItReachesJdbc(){
        var db=new Capture();var photos=new RequestPhotoStore(db);
        byte[] a=new byte[32],b=new byte[32];Arrays.fill(a,(byte)1);Arrays.fill(b,(byte)2);
        var fields=new StoredFields(new DatabaseCipher("test",Map.of("test",a),b));
        // Field is injected in the encrypted profile; raw bytes must never reach JDBC.
        try{ReflectionTestUtils.setField(photos,"storage",fields);}catch(IllegalArgumentException ignored){}
        byte[] image={(byte)255,(byte)216,1,2,3};photos.saveIssuance("request",image);
        byte[] stored=(byte[])db.saved[1];assertFalse(Arrays.equals(image,stored));
        assertArrayEquals(image,fields.readBytes("issuance_request_photos","request","content",stored));
    }
}
