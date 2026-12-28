package vn.transport.backend.security.storage;

import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StoredFieldsTest {
    private DatabaseCipher cipher(){byte[] a=new byte[32],b=new byte[32];Arrays.fill(a,(byte)1);Arrays.fill(b,(byte)2);return new DatabaseCipher("test",Map.of("test",a),b);}
    @Test void configuredStorageEncryptsTypedValuesAndRequiresTheOriginalContext(){
        // Integration adapter does not exist yet: this is the first RED gate for P1/P2.
        var storage=new StoredFields(cipher());
        Object name=storage.write("card_profiles","handle","full_name","Nguyễn Ánh");
        assertNotEquals("Nguyễn Ánh",name);
        assertEquals("Nguyễn Ánh",storage.readText("card_profiles","handle","full_name",name));
        assertEquals(LocalDate.of(2000,2,29),storage.readDate("card_profiles","handle","birth_date",storage.write("card_profiles","handle","birth_date",LocalDate.of(2000,2,29))));
        assertEquals(123456L,storage.readLong("card_wallets","handle","balance",storage.write("card_wallets","handle","balance",123456L)));
        assertThrows(IllegalStateException.class,()->storage.readText("card_profiles","other","full_name",name));
        assertThrows(IllegalStateException.class,()->storage.readText("card_profiles","handle","full_name","Nguyễn Ánh"));
    }
    @Test void lookupAndPhotosHaveSeparateDomainsAndContexts(){
        var storage=new StoredFields(cipher());
        assertNotEquals(storage.lookup("phone","0912345678"),storage.lookup("login","0912345678"));
        byte[] jpeg={(byte)255,(byte)216,1,2,3};
        byte[] encrypted=storage.writeBytes("operation_request_photos","uuid","content",jpeg);
        assertArrayEquals(jpeg,storage.readBytes("operation_request_photos","uuid","content",encrypted));
        assertThrows(IllegalStateException.class,()->storage.readBytes("card_photos","handle","content",encrypted));
        assertNull(storage.write("card_operations","uuid","birth_date",null));
    }
}
