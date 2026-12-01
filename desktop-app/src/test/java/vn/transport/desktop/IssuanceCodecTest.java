package vn.transport.desktop;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.nio.*;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import vn.transport.desktop.card.codec.ApduCodec;
import vn.transport.desktop.persistence.IssuanceJournal;
class IssuanceCodecTest {
    @TempDir Path temporary;
    @Test void initializedAndBlankV2StatusAreDistinct() throws Exception {
        assertEquals(0,ApduCodec.status(new byte[]{2,0,5,3}).lifecycle());
        assertEquals(1,ApduCodec.status(new byte[]{2,1,5,3}).lifecycle());
        assertEquals(2,ApduCodec.status(new byte[]{2,2,0,3}).lifecycle());
    }
    @Test void wireLayoutPreservesUtf8BirthAndIdentity() throws Exception {
        UUID id=UUID.randomUUID();String handle="112233445566778899aabbccddeeff00";
        byte[] payload=ApduCodec.initialization(handle,id,"TC01","Nguyễn Văn An",LocalDate.of(2000,2,29),2,"123456".toCharArray());
        ByteBuffer b=ByteBuffer.wrap(payload);byte[] h=new byte[16];b.get(h);
        assertEquals(handle,HexFormat.of().formatHex(h));assertEquals(id,new UUID(b.getLong(),b.getLong()));
        int length=b.get()&255;byte[] code=new byte[length];b.get(code);assertEquals("TC01",new String(code,java.nio.charset.StandardCharsets.US_ASCII));
        length=b.get()&255;byte[] name=new byte[length];b.get(name);assertEquals("Nguyễn Văn An",new String(name,java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(2000,b.getShort());assertEquals(2,b.get());assertEquals(29,b.get());assertEquals(2,b.get());
        assertEquals(6,b.remaining());
        byte[] metadata=ByteBuffer.allocate(33).put((byte)2).put(HexFormat.of().parseHex(handle)).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).array();
        assertEquals(id,ApduCodec.identity(metadata).issuanceId());
    }
    @Test void journalPersistsUncertaintyAndDoesNotContainProfileOrSecrets() throws Exception {
        Path file=temporary.resolve("journal.sqlite");UUID id;
        try(var j=new IssuanceJournal(file)) { id=j.start("a".repeat(64),"http://127.0.0.1:8080","staff").requestId();j.state(id,"RESERVED");j.state(id,"WRITE_STARTED"); }
        try(var j=new IssuanceJournal(file)) {
            assertEquals(id,j.pending().requestId());assertEquals("WRITE_STARTED",j.pending().state());
            assertThrows(java.sql.SQLException.class,()->j.start("b".repeat(64),"another","another"));
            UUID request=id;
            assertThrows(java.sql.SQLException.class,()->j.state(request,"RESERVED"));
            j.complete(UUID.randomUUID());assertNotNull(j.pending());
            j.complete(id);assertNull(j.pending());
        }
        String raw=new String(Files.readAllBytes(file),java.nio.charset.StandardCharsets.ISO_8859_1);
        assertFalse(raw.contains("pin"));assertFalse(raw.contains("password"));assertFalse(raw.contains("full_name"));
    }
}
