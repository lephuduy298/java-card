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
    public synchronized WalletState wallet() throws CardError {
        byte[] raw=ok("GET_WALLET",ApduCodec.command(0x60));
        if(raw.length!=6)throw new CardError(PROTOCOL,"Phản hồi ví sai định dạng.");
        var b=java.nio.ByteBuffer.wrap(raw);int counter=b.getShort()&65535,balance=b.getInt();
        if(counter>32767||balance<0||balance>10_000_000)throw new CardError(PROTOCOL,"Trạng thái ví không hợp lệ.");
        return new WalletState(counter,balance);
    }
    private TopUpReceipt decodeTopUp(byte[] raw) throws CardError {
        if(raw.length!=31)throw new CardError(PROTOCOL,"Kết quả nạp tiền sai định dạng.");
        var b=java.nio.ByteBuffer.wrap(raw);UUID id=new UUID(b.getLong(),b.getLong());
        int counter=b.getShort()&65535,amount=b.getInt(),before=b.getInt(),after=b.getInt(),result=b.get()&255;
        if(id.equals(new UUID(0,0))||counter<1||counter>32767||amount<1||amount>5_000_000||before<0||before>10_000_000||after<0||after>10_000_000
            ||(result!=1&&result!=2)||(result==1&&(after!=before+amount))||(result==2&&(after!=before||before+amount<=10_000_000)))
            throw new CardError(PROTOCOL,"Kết quả nạp tiền không nhất quán.");
        return new TopUpReceipt(id,counter,amount,before,after,result==1?"SUCCESS":"REJECTED");
    }
    public synchronized TopUpReceipt topUp(UUID id,int counter,int amount) throws CardError {
        if(id==null||id.equals(new UUID(0,0))||counter<0||counter>=32767||amount<1||amount>5_000_000)throw new IllegalArgumentException("Yêu cầu nạp tiền không hợp lệ.");
        byte[] request=java.nio.ByteBuffer.allocate(22).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)counter).putInt(amount).array();
        try {
            TopUpReceipt r=decodeTopUp(ok("TOP_UP",new CommandAPDU(0x80,0x61,0,0,request,256)));
            if(!r.id().equals(id)||r.counter()!=counter+1||r.amount()!=amount)throw new CardError(PROTOCOL,"Kết quả không khớp yêu cầu nạp tiền.");
            return r;
        } finally {Arrays.fill(request,(byte)0);if(state!=DISCONNECTED&&state!=PIN_BLOCKED)state=APPLET_SELECTED;}
    }
    public synchronized TopUpReceipt latestTopUp() throws CardError {
        return decodeTopUp(ok("GET_TRANSACTION_RESULT",ApduCodec.command(0x62)));
    }
    private java.time.LocalDate readDate(java.nio.ByteBuffer b) throws CardError {
        int year=b.getShort()&65535,month=b.get()&255,day=b.get()&255;
        if(year==0&&month==0&&day==0)return null;
        try{if(year<2000||year>2099)throw new java.time.DateTimeException("range");return java.time.LocalDate.of(year,month,day);}
        catch(java.time.DateTimeException e){throw new CardError(PROTOCOL,"Ngày trên thẻ không hợp lệ.");}
    }
    private void validPass(int scope,java.time.LocalDate start,java.time.LocalDate end) throws CardError {
        if(scope<0||scope>3||(scope==0?(start!=null||end!=null):(start==null||end==null||end.isBefore(start))))throw new CardError(PROTOCOL,"Vé tháng sai định dạng.");
    }
    public synchronized PassState pass() throws CardError {
        byte[] raw=ok("GET_PASS",ApduCodec.command(0x63));if(raw.length!=9)throw new CardError(PROTOCOL,"Phản hồi vé tháng sai độ dài.");
        var b=java.nio.ByteBuffer.wrap(raw);int scope=b.get()&255;var start=readDate(b);var end=readDate(b);validPass(scope,start,end);return new PassState(scope,start,end);
    }
    private TravelReceipt decodeTravel(byte[] raw) throws CardError {
        if(raw.length!=49)throw new CardError(PROTOCOL,"Receipt vé sai độ dài.");
        var b=java.nio.ByteBuffer.wrap(raw);UUID id=new UUID(b.getLong(),b.getLong());int counter=b.getShort()&65535,kind=b.get()&255,route=b.get()&255,station=b.get()&255;
        var date=readDate(b);int allow=b.get()&255,charge=b.getInt(),before=b.getInt(),after=b.getInt(),result=b.get()&255,reason=b.get()&255,scope=b.get()&255;
        var start=readDate(b);var end=readDate(b);validPass(scope,start,end);
        if(id.equals(new UUID(0,0))||counter<1||counter>32767||(kind!=2&&kind!=3)||route<1||route>(kind==2?2:3)||date==null||allow>1
            ||(kind==2?(station<1||station>3):(station!=0||allow!=0||charge!=0))||before<0||before>10_000_000||after<0||after>10_000_000
            ||charge<0||charge>15000||(result!=1&&result!=2)||reason>6||(result==1?reason!=0:reason==0)
            ||(result==2&&after!=before)||(result==1&&after!=(kind==2?before-charge:before)))throw new CardError(PROTOCOL,"Receipt vé không nhất quán.");
        String[] reasons={"OK","INSUFFICIENT","NO_PASS","EXPIRED","WRONG_ROUTE","NOT_YET_VALID","SCOPE_CHANGE_ACTIVE"};
        return new TravelReceipt(id,counter,kind==2?"TRIP":"RENEW",route,station,date,allow==1,charge,before,after,result==1?"SUCCESS":"REJECTED",reasons[reason],scope,start,end);
    }
    public record StationState(WalletState wallet,PassState pass) {}
    public synchronized StationState stationState() throws CardError {
        // Station commands also end any previous PIN authorization on the card.
        if(state!=DISCONNECTED&&state!=PIN_BLOCKED)state=APPLET_SELECTED;
        byte[] raw=ok("READ_STATION_STATE",ApduCodec.command(0x67));
        if(raw.length!=15)throw new CardError(PROTOCOL,"Phản hồi ví/vé tại trạm sai độ dài.");
        var b=java.nio.ByteBuffer.wrap(raw);int counter=b.getShort()&65535,balance=b.getInt(),scope=b.get()&255;
        var start=readDate(b);var end=readDate(b);validPass(scope,start,end);
        if(counter>32767||balance<0||balance>10_000_000)throw new CardError(PROTOCOL,"Trạng thái ví tại trạm không hợp lệ.");
        return new StationState(new WalletState(counter,balance),new PassState(scope,start,end));
    }
    private TravelReceipt writeTravel(UUID id,int counter,int route,int station,java.time.LocalDate date,boolean allow,boolean renew,int instruction) throws CardError {
        if(id==null||id.equals(new UUID(0,0))||counter<0||counter>=32767||route<1||route>(renew?3:2)||(!renew&&(station<1||station>3))||date==null||date.getYear()<2000||date.getYear()>2099)throw new IllegalArgumentException("Yêu cầu vé không hợp lệ.");
        var b=java.nio.ByteBuffer.allocate(renew?23:25).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)counter).put((byte)route);
        if(!renew)b.put((byte)station);b.putShort((short)date.getYear()).put((byte)date.getMonthValue()).put((byte)date.getDayOfMonth());if(!renew)b.put((byte)(allow?1:0));
        try {
            var r=decodeTravel(ok(renew?"RENEW_PASS":"VALIDATE_TRIP",new CommandAPDU(0x80,instruction,0,0,b.array(),256)));
            if(!r.id().equals(id)||r.counter()!=counter+1||!r.kind().equals(renew?"RENEW":"TRIP")||r.route()!=route||r.station()!=(renew?0:station)||!r.date().equals(date)||r.allowWallet()!=allow)throw new CardError(PROTOCOL,"Receipt không khớp yêu cầu vé.");
            return r;
        }finally{Arrays.fill(b.array(),(byte)0);if(state!=DISCONNECTED&&state!=PIN_BLOCKED)state=APPLET_SELECTED;}
    }
    public synchronized TravelReceipt trip(UUID id,int counter,int route,int station,java.time.LocalDate date,boolean allowWallet) throws CardError {return writeTravel(id,counter,route,station,date,allowWallet,false,0x64);}
    public synchronized TravelReceipt stationTrip(UUID id,int counter,int route,int station,java.time.LocalDate date,boolean allowWallet) throws CardError {return writeTravel(id,counter,route,station,date,allowWallet,false,0x68);}
    public synchronized TravelReceipt renewPass(UUID id,int counter,int scope,java.time.LocalDate date) throws CardError {return writeTravel(id,counter,scope,0,date,false,true,0x65);}
    public synchronized TravelReceipt latestStationTrip() throws CardError {
        if(state!=DISCONNECTED&&state!=PIN_BLOCKED)state=APPLET_SELECTED;
        TravelReceipt receipt=decodeTravel(ok("GET_STATION_TRIP_RESULT",ApduCodec.command(0x69)));
        if(!receipt.kind().equals("TRIP"))throw new CardError(PROTOCOL,"Kết quả không phải lượt đi tại trạm.");
        return receipt;
    }
    public synchronized TravelReceipt latestTravel() throws CardError {return decodeTravel(ok("GET_TRAVEL_RESULT",ApduCodec.command(0x66)));}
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
