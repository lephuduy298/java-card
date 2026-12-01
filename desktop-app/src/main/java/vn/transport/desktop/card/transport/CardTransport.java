package vn.transport.desktop.card.transport;
import javax.smartcardio.*;
import java.util.List;
import vn.transport.desktop.card.client.CardError;
public interface CardTransport {
    List<String> readers() throws CardError;
    void connect(String reader) throws CardError;
    ResponseAPDU transmit(CommandAPDU command) throws CardError;
    void disconnect() throws CardError;
}
