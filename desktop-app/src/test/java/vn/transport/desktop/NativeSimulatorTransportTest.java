package vn.transport.desktop;

import java.io.IOException;
import java.util.List;
import javax.smartcardio.CommandAPDU;
import org.junit.jupiter.api.Test;
import vn.transport.desktop.card.client.CardError;
import vn.transport.desktop.card.transport.*;
import static org.junit.jupiter.api.Assertions.*;

class NativeSimulatorTransportTest {
    @Test void dedicatedReaderCannotSelectAnExistingPcscSession()throws Exception{
        try(var transport=new NativeSimulatorTransport()){
            assertEquals(List.of(NativeSimulatorTransport.READER),transport.readers());
            assertEquals(CardError.Kind.NO_READER,assertThrows(CardError.class,()->transport.connect("JCIDE current PC/SC reader")).kind());
            assertEquals(CardError.Kind.CONNECTION,assertThrows(CardError.class,()->transport.transmit(new CommandAPDU(0,0xA4,4,0))).kind());
        }
    }
    @Test void wireRejectsAllOtherPortsBeforeOpeningASocket(){
        for(int port:new int[]{0,3306,8765,19025,19125,65535})assertThrows(IOException.class,()->new NativeSimulatorWire(port));
    }
}
