package vn.transport.desktop.card.client;
import java.util.*;
import java.util.logging.Logger;
import javax.smartcardio.*;
import vn.transport.desktop.card.codec.ApduCodec;
import vn.transport.desktop.card.transport.CardTransport;
import vn.transport.desktop.model.*;
import static vn.transport.desktop.card.client.CardError.Kind.*;
import static vn.transport.desktop.model.ConnectionState.*;

/** All calls are serialized, including PC/SC enumeration and lifecycle changes. */
public final class CardClient {
    private static final Logger LOG = Logger.getLogger(CardClient.class.getName());
    private final CardTransport transport;
    private volatile ConnectionState state = DISCONNECTED;
    public CardClient(CardTransport transport) { this.transport = transport; }
    public ConnectionState state() { return state; }
    public synchronized List<String> readers() throws CardError { return transport.readers(); }
    public synchronized CardStatus connect(String reader) throws CardError {
        disconnect();
        try {
            transport.connect(reader); state = CONNECTED;
            ResponseAPDU response = exchange("SELECT", ApduCodec.select());
            if (response.getSW() != 0x9000) throw new CardError(SELECT_FAILED, "SELECT thất bại. Kiểm tra AID và applet đã cài.", response.getSW());
            state = APPLET_SELECTED; return getStatus();
        } catch (CardError e) { invalidate(); throw e; }
    }
    public synchronized CardStatus getStatus() throws CardError {
        CardStatus result;
        try { result = ApduCodec.status(ok("GET_STATUS", ApduCodec.command(0x10))); }
        catch (CardError e) { if (e.kind() == PROTOCOL) invalidate(); throw e; }
        if (result.tries() == 0) state = PIN_BLOCKED;
        return result;
    }
    /** Takes ownership of pin and wipes it even when the command fails. */
    public synchronized void verifyPin(char[] pin) throws CardError {
        byte[] bytes = new byte[pin.length];
        if (state == AUTHENTICATED) state = APPLET_SELECTED;
        try {
            if (pin.length > 255) {
                endSession();
                throw new CardError(PROTOCOL, "PIN vượt giới hạn short APDU; phiên đã kết thúc.");
            }
            for (int i = 0; i < pin.length; i++) {
                bytes[i] = pin[i] <= 127 ? (byte)pin[i] : (byte)0xFF;
            }
            ok("VERIFY_PIN", new CommandAPDU(0x80, 0x20, 0, 0, bytes)); state = AUTHENTICATED;
        } finally { Arrays.fill(pin, '\0'); Arrays.fill(bytes, (byte)0); }
    }
    public synchronized Profile readProfile() throws CardError {
        // Always ask the applet; a local state flag is never authorization.
        try { return ApduCodec.profile(ok("READ_PROFILE", ApduCodec.command(0x30))); }
        catch (CardError e) { if (e.kind() == PROTOCOL) invalidate(); throw e; }
    }
    public synchronized CardIdentity identity() throws CardError { return ApduCodec.identity(ok("GET_IDENTITY",ApduCodec.command(0x12))); }
    public synchronized void initialize(String handle,UUID issuance,String code,String name,java.time.LocalDate birth,int priority,char[] pin) throws CardError {
        byte[] payload=null;
        try {
            payload=ApduCodec.initialization(handle,issuance,code,name,birth,priority,pin);
            ok("INITIALIZE_CARD",new CommandAPDU(0x80,0x40,0,0,payload)); state=APPLET_SELECTED;
        } finally { Arrays.fill(pin,'\0'); if(payload!=null) Arrays.fill(payload,(byte)0); }
    }
    public synchronized CardMetadata metadata() throws CardError {
        byte[] b=ok("GET_METADATA",ApduCodec.command(0x13));
        if(b.length!=6) throw new CardError(PROTOCOL,"Cần applet hỗ trợ quản lý hồ sơ mới.");
        var v=java.nio.ByteBuffer.wrap(b);return new CardMetadata(v.getShort()&65535,v.getShort()&65535,v.getShort()&65535);
    }
    public synchronized CardReceipt receipt() throws CardError {
        byte[] b=ok("GET_OPERATION",ApduCodec.command(0x14));
        if(b.length!=19) throw new CardError(PROTOCOL,"Kết quả thao tác sai định dạng.");
        var v=java.nio.ByteBuffer.wrap(b);return new CardReceipt(new UUID(v.getLong(),v.getLong()),v.get()&255,v.getShort()&65535);
    }
    private byte[] header(UUID id,int revision,int extra) {
        return java.nio.ByteBuffer.allocate(18+extra).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)revision).array();
    }
    public synchronized void updateProfile(UUID id,int revision,String name,java.time.LocalDate birth,int priority) throws CardError {
        byte[] n=name.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var b=java.nio.ByteBuffer.wrap(header(id,revision,1+n.length+5));b.position(18);
        b.put((byte)n.length).put(n).putShort((short)birth.getYear()).put((byte)birth.getMonthValue()).put((byte)birth.getDayOfMonth()).put((byte)priority);
        try { ok("UPDATE_PROFILE",new CommandAPDU(0x80,0x50,0,0,b.array())); } finally { Arrays.fill(b.array(),(byte)0);state=APPLET_SELECTED; }
    }
    public synchronized void changePin(UUID id,int revision,char[] newPin) throws CardError {
        byte[] b=header(id,revision,6);
        try {
            if(newPin.length!=6) throw new IllegalArgumentException("PIN mới phải có 6 chữ số.");
            for(int i=0;i<6;i++) { if(newPin[i]<'0'||newPin[i]>'9')throw new IllegalArgumentException("PIN mới phải có 6 chữ số.");b[18+i]=(byte)newPin[i]; }
            ok("CHANGE_PIN",new CommandAPDU(0x80,0x51,0,0,b));
        } finally { Arrays.fill(b,(byte)0);Arrays.fill(newPin,'\0');state=APPLET_SELECTED; }
    }
    public synchronized void writePhoto(UUID id,int revision,byte[] photo) throws CardError {
        byte[] begin=header(id,revision,2);java.nio.ByteBuffer.wrap(begin).putShort(18,(short)photo.length);
        try {
            ok("BEGIN_PHOTO",new CommandAPDU(0x80,0x52,0,0,begin));
            for(int offset=0;offset<photo.length;offset+=220) {
                int size=Math.min(220,photo.length-offset);byte[] chunk=java.nio.ByteBuffer.allocate(size+2).putShort((short)offset).put(photo,offset,size).array();
                try {ok("WRITE_PHOTO",new CommandAPDU(0x80,0x53,0,0,chunk));}finally {Arrays.fill(chunk,(byte)0);}
            }
            byte[] commit=Arrays.copyOf(begin,16);ok("COMMIT_PHOTO",new CommandAPDU(0x80,0x54,0,0,commit));
        } finally {Arrays.fill(begin,(byte)0);state=APPLET_SELECTED;}
    }
    public synchronized byte[] readPhoto() throws CardError {
        int length=metadata().photoLength();if(length<0||length>2048)throw new CardError(PROTOCOL,"Độ dài ảnh không hợp lệ.");
        byte[] image=new byte[length];
        for(int offset=0;offset<length;offset+=220) {
            int count=Math.min(220,length-offset);byte[] request=java.nio.ByteBuffer.allocate(3).putShort((short)offset).put((byte)count).array();
            byte[] part=ok("READ_PHOTO",new CommandAPDU(0x80,0x55,0,0,request,256));
            if(part.length!=count)throw new CardError(PROTOCOL,"Ảnh đọc thiếu dữ liệu.");System.arraycopy(part,0,image,offset,count);
        }return image;
    }
    public synchronized void endSession() throws CardError {
        try { ok("END_SESSION", ApduCodec.command(0x11)); if (state != PIN_BLOCKED) state = APPLET_SELECTED; }
        catch (CardError e) { invalidate(); throw e; }
    }
    public synchronized void disconnect() throws CardError { state = DISCONNECTED; transport.disconnect(); }
    private void invalidate() { state = DISCONNECTED; try { transport.disconnect(); } catch (CardError ignored) { } }
    private ResponseAPDU exchange(String name, CommandAPDU command) throws CardError {
        long start = System.nanoTime();
        try {
            ResponseAPDU result = transport.transmit(command);
            LOG.info(() -> name + " ms=" + (System.nanoTime() - start) / 1_000_000 + " SW=" + String.format("%04X", result.getSW()));
            return result;
        } catch (CardError e) { invalidate(); throw e; }
    }
    private byte[] ok(String name, CommandAPDU command) throws CardError {
        ResponseAPDU result = exchange(name, command); int sw = result.getSW();
        if (sw == 0x9000) return result.getData();
        if ((sw & 0xFFF0) == 0x63C0) {
            int tries = sw & 15; state = tries == 0 ? PIN_BLOCKED : APPLET_SELECTED;
            throw new CardError(tries == 0 ? BLOCKED : WRONG_PIN, "PIN sai. Còn " + tries + " lần thử.", sw);
        }
        if (sw == 0x6983) { state = PIN_BLOCKED; throw new CardError(BLOCKED, "PIN đã khóa.", sw); }
        if (sw == 0x6982) { state = APPLET_SELECTED; throw new CardError(AUTH_REQUIRED, "Cần xác thực PIN lại.", sw); }
        throw new CardError(PROTOCOL, "Thẻ từ chối lệnh.", sw);
    }
}
