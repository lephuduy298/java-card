package vn.transport.desktop.card.transport;

import java.io.IOException;
import java.util.List;
import javax.smartcardio.*;
import vn.transport.desktop.card.client.CardError;

/** Dedicated loopback JCIDE demo only. Never enumerates or connects a PC/SC reader. */
public final class NativeSimulatorTransport implements CardTransport, AutoCloseable {
    public static final String READER="JCIDE transport_admin (isolated TCP)";
    private NativeSimulatorWire wire;
    private boolean connected;
    public List<String> readers(){return List.of(READER);}
    public synchronized void connect(String name)throws CardError{
        if(!READER.equals(name))throw new CardError(CardError.Kind.NO_READER,"Chọn đúng thẻ JCIDE mô phỏng riêng.");
        try{if(wire==null){NativeDemoBootstrap.ensureReady();wire=new NativeSimulatorWire(19225);}connected=true;}
        catch(IOException failure){throw new CardError(CardError.Kind.CONNECTION,"Chưa khởi động được thẻ JCIDE riêng. Xem .local/native-demo/bootstrap.log. Phiên JCIDE hiện tại được giữ nguyên.");}
    }
    public synchronized ResponseAPDU transmit(CommandAPDU command)throws CardError{
        if(!connected)throw new CardError(CardError.Kind.CONNECTION,"Cần kết nối thẻ mô phỏng riêng.");
        try{return wire.transmit(PcscCommands.adapt(command,"T=0"));}
        catch(IOException failure){connected=false;try{wire.close();}catch(IOException ignored){}wire=null;throw new CardError(CardError.Kind.CONNECTION,"Mất kết nối VM JCIDE riêng; thao tác đã dừng. Kết nối lại để kiểm tra thẻ, không gửi lại giao dịch một cách tự động.");}
    }
    public synchronized void disconnect(){connected=false;}
    public synchronized void close()throws IOException{connected=false;if(wire!=null){wire.close();wire=null;}}
}
