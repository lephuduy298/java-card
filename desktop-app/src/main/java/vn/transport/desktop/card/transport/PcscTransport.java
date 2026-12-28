package vn.transport.desktop.card.transport;
import javax.smartcardio.*;
import java.util.List;
import vn.transport.desktop.card.client.CardError;
import static vn.transport.desktop.card.client.CardError.Kind.*;
public final class PcscTransport implements CardTransport {
    private Card card;
    public List<String> readers() throws CardError {
        try { return TerminalFactory.getDefault().terminals().list().stream().map(CardTerminal::getName).toList(); }
        catch (CardException e) { throw new CardError(CONNECTION, "Không truy cập được dịch vụ PC/SC."); }
    }
    public void connect(String name) throws CardError {
        disconnect();
        try {
            CardTerminal terminal = TerminalFactory.getDefault().terminals().getTerminal(name);
            if (terminal == null) throw new CardError(NO_READER, "Không tìm thấy đầu đọc đã chọn.");
            if (!terminal.isCardPresent()) throw new CardError(NO_CARD, "Chưa có thẻ mô phỏng trong đầu đọc.");
            card = terminal.connect("*");
        } catch (CardException e) { throw new CardError(CONNECTION, "Không kết nối được thẻ qua PC/SC."); }
    }
    public ResponseAPDU transmit(CommandAPDU command) throws CardError {
        if (card == null) throw new CardError(CONNECTION, "Cần kết nối lại thẻ.");
        try { return card.getBasicChannel().transmit(PcscCommands.adapt(command,card.getProtocol())); }
        catch (CardException e) {
            try { disconnect(); } catch (CardError ignored) { }
            throw new CardError(CONNECTION, "Mất kết nối với thẻ. Hãy kết nối và xác thực lại.");
        }
    }
    public void disconnect() throws CardError {
        Card previous = card; card = null;
        if (previous != null) try { previous.disconnect(true); }
        catch (CardException e) { throw new CardError(CONNECTION, "Không đóng được kết nối thẻ."); }
    }
}
