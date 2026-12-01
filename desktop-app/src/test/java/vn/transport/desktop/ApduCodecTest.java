package vn.transport.desktop;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.nio.charset.StandardCharsets;
import java.io.ByteArrayOutputStream;
import java.util.HexFormat;
import vn.transport.desktop.card.codec.ApduCodec;
import vn.transport.desktop.card.client.CardError;

class ApduCodecTest {
    private byte[] tlv(int tag, String value) {
        byte[] v = value.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream b = new ByteArrayOutputStream(); b.write(tag); b.write(v.length >> 8); b.write(v.length); b.writeBytes(v); return b.toByteArray();
    }
    private byte[] join(byte[] a, byte[] b) { ByteArrayOutputStream out = new ByteArrayOutputStream(); out.writeBytes(a); out.writeBytes(b); return out.toByteArray(); }
    @Test void vietnameseAndExactByteLimit() throws Exception {
        assertEquals("Nguyễn Văn An", ApduCodec.profile(join(tlv(1, "DEMO000001"), tlv(2, "Nguyễn Văn An"))).name());
        String name = "ế".repeat(40);
        assertEquals(name, ApduCodec.profile(join(tlv(1,"A"),tlv(2,name))).name());
        assertThrows(CardError.class, () -> ApduCodec.profile(join(tlv(1,"A"),tlv(2,name + "a"))));
    }
    @Test void rejectsMissingDuplicateUnknownTruncatedAndBadUtf8() {
        String[] cases = {"", "01000141", "0100014101000141", "0100014103000141", "0100014102000241", "01000141020001FF", "010001410200014102", "01000002000141", "01FFFF"};
        for (String hex : cases) assertThrows(CardError.class, () -> ApduCodec.profile(HexFormat.of().parseHex(hex)), hex);
    }
    @Test void rejectsInconsistentOrUnsupportedStatus() throws Exception {
        assertEquals(5, ApduCodec.status(new byte[]{1,1,5,1}).tries());
        for (byte[] data : new byte[][]{{1,1,0,1},{1,2,5,1},{2,1,5,1},{1,1,6,1},{1,1,5},{1,1,5,3}})
            assertThrows(CardError.class, () -> ApduCodec.status(data));
    }
    @Test void wireCommandsAreStable() {
        assertEquals("00a4040007f05452414e010100", HexFormat.of().formatHex(ApduCodec.select().getBytes()));
        assertEquals("8030000000", HexFormat.of().formatHex(ApduCodec.command(0x30).getBytes()));
    }
}
