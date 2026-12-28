package vn.transport.backend.security.storage;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DatabaseCipherTest {
    private static byte[] key(int marker){byte[] key=new byte[32];Arrays.fill(key,(byte)marker);return key;}
    private DatabaseCipher cipher(){return new DatabaseCipher("v1",Map.of("v1",key(1)),key(2));}
    @Test void textBinaryEmptyAndNullRoundTripWithoutChangingCallerData(){
        var c=cipher();String value="Nguyễn Văn An — 0912345678";
        assertEquals(value,c.decryptText("card_profiles","handle","full_name",c.encryptText("card_profiles","handle","full_name",value)));
        byte[] bytes={0,1,(byte)255,0,3},original=bytes.clone();
        assertArrayEquals(original,c.decrypt("card_photos","handle","content",c.encrypt("card_photos","handle","content",bytes)));assertArrayEquals(original,bytes);
        assertArrayEquals(new byte[0],c.decrypt("t","1","c",c.encrypt("t","1","c",new byte[0])));
        assertNull(c.encryptText("t","1","c",null));assertNull(c.decryptText("t","1","c",null));
        assertNull(c.encrypt("t","1","c",null));assertNull(c.decrypt("t","1","c",null));
    }
    @Test void envelopesHaveIndependentNoncesAndCanBeOpenedByPlainJca()throws Exception{
        var c=cipher();byte[] plain="a public diagnostic value".getBytes(StandardCharsets.UTF_8);
        byte[] first=c.encrypt("t","row","value",plain),second=c.encrypt("t","row","value",plain);
        assertFalse(Arrays.equals(first,second));assertFalse(Arrays.equals(Arrays.copyOfRange(first,8,20),Arrays.copyOfRange(second,8,20)));
        // Independently reproduce the documented format, not a second DatabaseCipher call.
        assertArrayEquals(new byte[]{'T','D','B','C',1,2,'v','1'},Arrays.copyOf(first,8));
        byte[] context=ByteBuffer.allocate(6+1+3+5).putShort((short)1).put((byte)'t').putShort((short)3).put("row".getBytes(StandardCharsets.UTF_8)).putShort((short)5).put("value".getBytes(StandardCharsets.UTF_8)).array();
        Cipher raw=Cipher.getInstance("AES/GCM/NoPadding");raw.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key(1),"AES"),new GCMParameterSpec(128,first,8,12));
        raw.updateAAD(first,0,8);raw.updateAAD(context);assertArrayEquals(plain,raw.doFinal(first,20,first.length-20));
    }
    @Test void differentRowsColumnsTablesAndTamperedEnvelopeAreRejected(){
        var c=cipher();byte[] value=c.encrypt("card_profiles","one","full_name",new byte[]{1,2,3});
        assertThrows(IllegalStateException.class,()->c.decrypt("card_profiles","two","full_name",value));
        assertThrows(IllegalStateException.class,()->c.decrypt("card_issuances","one","full_name",value));
        assertThrows(IllegalStateException.class,()->c.decrypt("card_profiles","one","phone_number",value));
        for(int at:new int[]{0,4,5,6,8,20,value.length-1}){byte[] changed=value.clone();changed[at]^=1;assertThrows(IllegalStateException.class,()->c.decrypt("card_profiles","one","full_name",changed));}
        assertThrows(IllegalStateException.class,()->new DatabaseCipher("v1",Map.of("v1",key(3)),key(2)).decrypt("card_profiles","one","full_name",value));
    }
    @Test void plaintextUnknownKeyAndMalformedInputsNeverFallBack(){
        var c=cipher();assertThrows(IllegalStateException.class,()->c.decryptText("t","1","c","plain name"));
        assertThrows(IllegalStateException.class,()->c.decryptText("t","1","c","tdb1:%%%"));
        for(int size=0;size<35;size++){byte[] invalid=new byte[size];assertThrows(IllegalStateException.class,()->c.decrypt("t","1","c",invalid));}
        byte[] old=c.encrypt("t","1","c",new byte[]{1});
        var other=new DatabaseCipher("v2",Map.of("v2",key(3)),key(2));assertThrows(IllegalStateException.class,()->other.decrypt("t","1","c",old));
    }
    @Test void keyIdsAllowReadingExistingEnvelopesAfterChangingActiveKey(){
        var old=cipher();byte[] value=old.encrypt("t","1","c",new byte[]{9});
        var rotated=new DatabaseCipher("v2",Map.of("v1",key(1),"v2",key(3)),key(2));
        assertArrayEquals(new byte[]{9},rotated.decrypt("t","1","c",value));
        byte[] current=rotated.encrypt("t","1","c",new byte[]{9});assertEquals('2',current[7]);
        assertThrows(IllegalStateException.class,()->old.decrypt("t","1","c",current));
    }
    @Test void indexesAreDomainSeparatedAndMatchIndependentHmac()throws Exception{
        var c=cipher();String index=c.blindIndex("phone","0912345678");assertEquals(64,index.length());
        assertEquals(index,c.blindIndex("phone","0912345678"));assertNotEquals(index,c.blindIndex("card","0912345678"));assertNotEquals(index,c.blindIndex("phone","0987654321"));
        Mac raw=Mac.getInstance("HmacSHA256");raw.init(new SecretKeySpec(key(2),"HmacSHA256"));
        byte[] input=ByteBuffer.allocate(1+5+4+10).put((byte)5).put("phone".getBytes(StandardCharsets.US_ASCII)).putInt(10).put("0912345678".getBytes(StandardCharsets.US_ASCII)).array();
        assertEquals(HexFormat.of().formatHex(raw.doFinal(input)),index);
    }
    @Test void keyMaterialIsCopiedAndKeysMustBeSeparate(){
        byte[] encryption=key(1),lookup=key(2);var c=new DatabaseCipher("v1",Map.of("v1",encryption),lookup);
        Arrays.fill(encryption,(byte)0);Arrays.fill(lookup,(byte)0);
        assertArrayEquals(new byte[]{1},cipher().decrypt("t","1","c",c.encrypt("t","1","c",new byte[]{1})));
        assertEquals(cipher().blindIndex("phone","0912345678"),c.blindIndex("phone","0912345678"));
        assertThrows(IllegalArgumentException.class,()->new DatabaseCipher("v1",Map.of("v1",key(1)),key(1)));
        assertThrows(IllegalArgumentException.class,()->new DatabaseCipher("v1",Map.of("v1",new byte[16]),key(2)));
        assertThrows(IllegalArgumentException.class,()->new DatabaseCipher("missing",Map.of("v1",key(1)),key(2)));
        assertThrows(IllegalArgumentException.class,()->c.encrypt("invalid table","1","c",new byte[0]));
    }
}
