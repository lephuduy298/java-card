package vn.transport.desktop;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import javax.smartcardio.*;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.*;
import vn.transport.desktop.model.*;

class CardClientTest {
    static final class Script implements CardTransport {
        final Queue<Object> replies = new ArrayDeque<>();
        final List<CommandAPDU> commands = new ArrayList<>();
        boolean closed;
        int lifecycle=1;
        Script(String... hex) { for (String s : hex) replies.add(new ResponseAPDU(HexFormat.of().parseHex(s))); }
        public List<String> readers() { return List.of("test-only"); }
        public void connect(String r) { closed = false; }
        public ResponseAPDU transmit(CommandAPDU c) throws CardError {
            commands.add(c);
            // Existing scripts model compatible cards; P5 negative/malformed cases use their own explicit wire.
            if(c.getINS()==0x21)return new ResponseAPDU(new byte[]{1,1,(byte)(lifecycle==0?0:1),(byte)(lifecycle==0?0:1),7,(byte)0x90,0});
            Object r = replies.remove();
            if (r instanceof CardError e) throw e;
            if(c.getINS()==0x10&&((ResponseAPDU)r).getData().length==4)lifecycle=((ResponseAPDU)r).getData()[1];
            return (ResponseAPDU)r;
        }
        public void disconnect() { closed = true; }
    }
    @Test void unlockFeatureProbeAcceptsOnlyTheExplicitSupportedVersion()throws Exception{
        for(String response:List.of("6D00","6A80","01009000","02019000","019000","0101009000")){
            Script s=new Script(response);CardClient client=new CardClient(s);
            var error=assertThrows(CardError.class,client::requireCounterUnlock);
            assertTrue(error.getMessage().contains("chưa hỗ trợ mở khóa giữ nguyên PIN"));
            assertEquals(1,s.commands.size());assertEquals(0x22,s.commands.getFirst().getINS());
        }
        Script supported=new Script("01019000");assertDoesNotThrow(new CardClient(supported)::requireCounterUnlock);
    }
    @Test void neverUsesLocalStateToAuthorizeRead() throws Exception {
        Script s = new Script("9000", "010105019000", "6982"); CardClient c = new CardClient(s);
        c.connect("test");
        assertEquals(CardError.Kind.AUTH_REQUIRED, assertThrows(CardError.class, c::readProfile).kind());
        assertEquals(0x30, s.commands.getLast().getINS());
    }
    @Test void wrongPinAfterSuccessRevokesLocalStateAndWipesInput() throws Exception {
        Script s = new Script("9000", "010105019000", "9000", "63C4"); CardClient c = new CardClient(s);
        c.connect("test"); char[] pin = "123456".toCharArray(); c.verifyPin(pin);
        assertArrayEquals(new char[6], pin); assertEquals(ConnectionState.AUTHENTICATED, c.state());
        char[] wrong = "000000".toCharArray();
        assertEquals(0x63C4, assertThrows(CardError.class, () -> c.verifyPin(wrong)).sw());
        assertArrayEquals(new char[6], wrong); assertEquals(ConnectionState.APPLET_SELECTED, c.state());
    }
    @Test void lastAttemptAndSubsequentBlockedResponse() throws Exception {
        Script s = new Script("9000", "010101019000", "63C0", "6983"); CardClient c = new CardClient(s);
        c.connect("test");
        assertEquals(CardError.Kind.BLOCKED, assertThrows(CardError.class, () -> c.verifyPin("000000".toCharArray())).kind());
        assertEquals(ConnectionState.PIN_BLOCKED, c.state());
        assertEquals(0x6983, assertThrows(CardError.class, () -> c.verifyPin("123456".toCharArray())).sw());
    }
    @Test void malformedPinStillReachesCardAndUnicodeCannotBecomeAsciiDigits() throws Exception {
        Script s = new Script("9000", "010105019000", "63C4", "63C3"); CardClient c = new CardClient(s); c.connect("test");
        assertThrows(CardError.class, () -> c.verifyPin("12".toCharArray()));
        assertEquals(2, s.commands.getLast().getNc());
        assertThrows(CardError.class, () -> c.verifyPin("\u013123456".toCharArray()));
        assertEquals((byte)0xFF, s.commands.getLast().getData()[0]);
    }
    @Test void connectionFailureClearsStateWithoutRetry() throws Exception {
        Script s = new Script("9000", "010105019000", "9000"); CardClient c = new CardClient(s); c.connect("test"); c.verifyPin("123456".toCharArray());
        s.replies.add(new CardError(CardError.Kind.CONNECTION, "test disconnect"));
        assertThrows(CardError.class, c::readProfile);
        assertEquals(ConnectionState.DISCONNECTED, c.state()); assertTrue(s.closed); assertTrue(s.replies.isEmpty());
    }
    @Test void failedSelectClosesConnectionAndPreservesSw() {
        Script s = new Script("6A82"); CardClient c = new CardClient(s);
        CardError error = assertThrows(CardError.class, () -> c.connect("test"));
        assertEquals(CardError.Kind.SELECT_FAILED, error.kind()); assertEquals(0x6A82, error.sw());
        assertTrue(error.getMessage().contains("SW=6A82"));assertTrue(error.getMessage().contains("khởi tạo thành công"));
        assertEquals(ConnectionState.DISCONNECTED, c.state()); assertTrue(s.closed);
    }
    @Test void unavailableCreditResourcesAreReportedDuringEnrollmentWithoutInitializingOrSendingPin(){
        for(String failure:List.of("6A81","6A84")){
            Script script=new Script("01009000","01009000","9000","9000",failure);if(failure.equals("6A81"))script.replies.add(new ResponseAPDU(HexFormat.of().parseHex("6d00")));CardClient client=new CardClient(script);
            CardError error=assertThrows(CardError.class,()->client.enrollCounterCredit("a".repeat(512),"b".repeat(32),UUID.randomUUID()));
            assertEquals(CardError.Kind.PROTOCOL,error.kind());assertTrue(error.getMessage().contains("Applet đã kết nối"));
            assertEquals(0,script.commands.stream().filter(c->c.getINS()==0x40||c.getINS()==0x20).count());
        }
    }
    @Test void reportsPortableOaepSupportAndSpecificUnsupportedComponent()throws Exception{
        var supported=new CardClient(new Script("01000000019000")).counterCreditSupport();assertTrue(supported.supported());assertTrue(supported.portableOaep());
        var unsupported=new CardClient(new Script("01060003009000")).counterCreditSupport();assertFalse(unsupported.supported());assertEquals("RSA-OAEP",unsupported.component());assertEquals(3,unsupported.reason());
        assertThrows(CardError.class,()->new CardClient(new Script("01000000029000")).counterCreditSupport());
    }
    @Test void endSessionRevokesAuth() throws Exception {
        Script s = new Script("9000", "010105019000", "9000", "9000", "6982"); CardClient c = new CardClient(s);
        c.connect("test"); c.verifyPin("123456".toCharArray()); c.endSession();
        assertEquals(ConnectionState.APPLET_SELECTED, c.state()); assertThrows(CardError.class, c::readProfile);
    }
}
