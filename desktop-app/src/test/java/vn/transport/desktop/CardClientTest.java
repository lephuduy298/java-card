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
        Script(String... hex) { for (String s : hex) replies.add(new ResponseAPDU(HexFormat.of().parseHex(s))); }
        public List<String> readers() { return List.of("test-only"); }
        public void connect(String r) { closed = false; }
        public ResponseAPDU transmit(CommandAPDU c) throws CardError {
            commands.add(c); Object r = replies.remove();
            if (r instanceof CardError e) throw e;
            return (ResponseAPDU)r;
        }
        public void disconnect() { closed = true; }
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
        assertEquals(ConnectionState.DISCONNECTED, c.state()); assertTrue(s.closed);
    }
    @Test void endSessionRevokesAuth() throws Exception {
        Script s = new Script("9000", "010105019000", "9000", "9000", "6982"); CardClient c = new CardClient(s);
        c.connect("test"); c.verifyPin("123456".toCharArray()); c.endSession();
        assertEquals(ConnectionState.APPLET_SELECTED, c.state()); assertThrows(CardError.class, c::readProfile);
    }
}
