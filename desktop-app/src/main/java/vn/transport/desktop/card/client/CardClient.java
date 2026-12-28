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
    private boolean scheduledPasses;
    private int bookingFeatures=-1;
    public record StorageFeature(int schema,int format,boolean ready,int keyVersion,int groups){}
    private StorageFeature storageFeature;
    public synchronized Optional<StorageFeature> encryptedStorage(){return Optional.ofNullable(storageFeature);}
    private StorageFeature requireEncryptedStorage(CardStatus status)throws CardError{
        var response=exchange("GET_ENCRYPTED_STORAGE",ApduCodec.command(0x21));int sw=response.getSW();
        if(sw==0x6984||sw==0x6A84)throw storageError(sw);
        if(sw!=0x9000)throw new CardError(STORAGE_UNSUPPORTED,"Thẻ chưa hỗ trợ mã hóa đầy đủ. Cần CAP mã hóa tương thích cho bản demo JCIDE.",sw);
        byte[] raw=response.getData();boolean issued=status.lifecycle()!=0;
        if(raw.length!=5||raw[0]!=1||raw[1]!=1||raw[2]!=(issued?1:0)||raw[3]!=(issued?1:0)||raw[4]!=7)
            throw new CardError(STORAGE_UNSUPPORTED,"Không xác nhận được phiên bản hoặc trạng thái mã hóa của thẻ. Cần CAP mã hóa tương thích cho bản demo JCIDE.",sw);
        return new StorageFeature(1,1,issued,raw[3],raw[4]);
    }
    private CardError storageError(int sw){
        if(state!=DISCONNECTED&&state!=PIN_BLOCKED)state=APPLET_SELECTED;
        return sw==0x6984?new CardError(STORAGE_INVALID,"Dữ liệu mã hóa trên thẻ không hợp lệ. Thao tác đã dừng; không tự gửi lại hoặc nhập PIN nhiều lần.",sw):sw==0x6A84?new CardError(STORAGE_MEMORY,"JCIDE không đủ bộ nhớ cho thao tác mã hóa. Thao tác đã dừng.",sw):new CardError(STORAGE_UNSUPPORTED,"Thẻ không hỗ trợ phiên bản hoặc thuật toán mã hóa cần thiết. Cần CAP mã hóa tương thích cho bản demo JCIDE.",sw);
    }
    public synchronized boolean supportsScheduledPasses(){return scheduledPasses;}
    private int bookingFeatures()throws CardError{if(bookingFeatures>=0)return bookingFeatures;var response=exchange("GET_BOOKING_FEATURES",ApduCodec.command(0x15));if(response.getSW()==0x6D00)return bookingFeatures=0;if(response.getSW()!=0x9000||response.getData().length!=1||(response.getData()[0]&~3)!=0)throw new CardError(PROTOCOL,"Không đọc được tính năng giá và lịch vé.");return bookingFeatures=response.getData()[0];}
    public synchronized boolean supportsCustomPassStart()throws CardError{return (bookingFeatures()&1)!=0;}
    public synchronized boolean supportsDynamicPricing()throws CardError{return (bookingFeatures()&2)!=0;}
    public synchronized int pricingPriority()throws CardError{byte[] raw=ok("GET_TRAVEL_PRIORITY",ApduCodec.command(0x16));if(raw.length!=1||raw[0]<0||raw[0]>3)throw new CardError(PROTOCOL,"Đối tượng trên thẻ không hợp lệ.");return raw[0];}
    public CardClient(CardTransport transport) { this.transport = transport; }
    public ConnectionState state() { return state; }
    public synchronized List<String> readers() throws CardError { return transport.readers(); }
    public synchronized CardStatus connect(String reader) throws CardError {
        disconnect();
        try {
            transport.connect(reader); state = CONNECTED;
            ResponseAPDU response = exchange("SELECT", ApduCodec.select());
            if (response.getSW() != 0x9000) {
                int sw=response.getSW();String detail=sw==0x6A82?"Không tìm thấy applet trên thẻ mô phỏng. Kiểm tra applet đã khởi tạo thành công trong JCIDE và instance AID F05452414E0101.":"Applet từ chối SELECT. Kiểm tra lỗi khởi tạo trong Output của JCIDE.";
                throw new CardError(SELECT_FAILED,detail+String.format(" (SW=%04X)",sw),sw);
            }
            state = APPLET_SELECTED;CardStatus status=getStatus();storageFeature=requireEncryptedStorage(status);return status;
        } catch (CardError e) { invalidate(); throw e; }
    }
    public synchronized CardStatus getStatus() throws CardError {
        CardStatus result;
        try { result = ApduCodec.status(ok("GET_STATUS", ApduCodec.command(0x10))); }
        catch (CardError e) { if (e.kind() == PROTOCOL) invalidate(); throw e; }
        if (result.tries() == 0) state = PIN_BLOCKED;
        scheduledPasses=(result.capabilities()&128)!=0;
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
    public synchronized int counterCreditFeature() throws CardError {
        var response=exchange("GET_COUNTER_CREDIT_FEATURE",ApduCodec.command(0x17));
        if(response.getSW()==0x6D00)return -1;
        byte[] raw=response.getData();if(response.getSW()!=0x9000||raw.length!=2||raw[0]!=1||(raw[1]!=0&&raw[1]!=1))throw new CardError(PROTOCOL,"Không đọc được quyền nạp tiền của thẻ.");return raw[1];
    }
    public synchronized void requireCounterMaintenance()throws CardError{
        var response=exchange("GET_COUNTER_MAINTENANCE_FEATURE",ApduCodec.command(0x86));byte[] raw=response.getData();
        if(response.getSW()!=0x9000||raw.length!=2||raw[0]!=1||raw[1]!=1)throw new CardError(PROTOCOL,"Cần applet hỗ trợ quản trị bằng quyền của quầy và thẻ đã được cấp quyền.",response.getSW());
    }
    public synchronized void requireLostCardRestore()throws CardError{
        var response=exchange("GET_LOST_CARD_RESTORE_FEATURE",ApduCodec.command(0x23));byte[] raw=response.getData();
        if(response.getSW()!=0x9000||raw.length!=2||raw[0]!=1||raw[1]!=1)throw new CardError(PROTOCOL,"Thẻ trắng đang dùng applet cũ, chưa hỗ trợ cấp lại và khôi phục số dư/vé. Cập nhật CAP cho thẻ mới trước khi cấp lại.",response.getSW());
    }
    public synchronized String restoreLostCard(String command)throws CardError{return maintenanceProof(ok("RESTORE_LOST_CARD",new CommandAPDU(0x80,0x90,0,0,HexFormat.of().parseHex(command),256)));}
    public synchronized void requireCounterUnlock()throws CardError{
        var response=exchange("GET_COUNTER_UNLOCK_FEATURE",ApduCodec.command(0x22));byte[] raw=response.getData();
        if(response.getSW()!=0x9000||raw.length!=2||raw[0]!=1||raw[1]!=1)
            throw new CardError(PROTOCOL,"Thẻ đang dùng phiên bản cũ, chưa hỗ trợ mở khóa giữ nguyên PIN. Cần cập nhật applet/CAP để dùng chức năng này.",response.getSW());
    }
    public synchronized void requireCounterTravel()throws CardError{
        var response=exchange("GET_COUNTER_TRAVEL_FEATURE",ApduCodec.command(0x19));byte[] raw=response.getData();if(response.getSW()!=0x9000||raw.length!=2||raw[0]!=1||raw[1]!=1)throw new CardError(PROTOCOL,"Cần CAP hỗ trợ mua vé bằng quyền của quầy và thẻ đã được cấp quyền.",response.getSW());
    }
    public synchronized void requireCounterCashPass()throws CardError{
        var response=exchange("GET_COUNTER_CASH_PASS_FEATURE",ApduCodec.command(0x1B));byte[] raw=response.getData();if(response.getSW()!=0x9000||raw.length!=2||raw[0]!=1||raw[1]!=1)throw new CardError(PROTOCOL,"Cần CAP hỗ trợ vé tháng thanh toán tiền mặt trên web và thẻ đã được cấp quyền.",response.getSW());
    }
    public record CounterTravelState(WalletState wallet,PassState pass,int priority){}
    public synchronized CounterTravelState counterTravelState()throws CardError{
        byte[] raw=ok("COUNTER_READ_TRAVEL",ApduCodec.command(0x8E));if(raw.length<10||raw[0]!=1||raw[1]<0||raw[1]>3||raw[2]!=3)throw new CardError(PROTOCOL,"Dữ liệu ví/vé không hợp lệ.");
        var b=java.nio.ByteBuffer.wrap(raw);b.position(3);int counter=b.getShort()&65535,balance=b.getInt();if(counter>32767||balance<0||balance>10000000)throw new CardError(PROTOCOL,"Ví thẻ không hợp lệ.");return new CounterTravelState(new WalletState(counter,balance),PassState.scheduled(readBookings(b)),raw[1]);
    }
    public record CounterTravelReceipt(TravelReceipt receipt,String proofHex){}
    private CounterTravelReceipt counterTravelReceipt(byte[] proof)throws CardError{
        if(proof.length<83||proof.length>173||(proof[0]&255)+33!=proof.length)throw new CardError(PROTOCOL,"Thiếu biên nhận vé được thẻ xác thực.");return new CounterTravelReceipt(decodeTravel(Arrays.copyOfRange(proof,1,1+(proof[0]&255))),HexFormat.of().formatHex(proof));
    }
    public synchronized CounterTravelReceipt counterBuyPass(String command)throws CardError{
        byte[] data=HexFormat.of().parseHex(command);if(data.length!=36&&data.length!=40)throw new IllegalArgumentException("Lệnh mua vé không hợp lệ.");try{return counterTravelReceipt(ok("COUNTER_BUY_PASS",new CommandAPDU(0x80,0x8F,0,0,data,256)));}finally{Arrays.fill(data,(byte)0);state=APPLET_SELECTED;}
    }
    public synchronized CounterTravelReceipt latestCounterPass()throws CardError{return counterTravelReceipt(ok("GET_COUNTER_PASS_PROOF",ApduCodec.command(0x1A)));}
    public record MaintenanceContext(int revision,int photoLength,boolean pinChangeRequired,String contextHex){}
    public synchronized MaintenanceContext maintenanceContext()throws CardError{
        byte[] raw=ok("GET_COUNTER_MAINTENANCE_CONTEXT",ApduCodec.command(0x87));if(raw.length!=23||raw[0]!=1||raw[1]!=1||(raw[6]!=0&&raw[6]!=1))throw new CardError(PROTOCOL,"Trạng thái quản trị thẻ không hợp lệ.");
        var b=java.nio.ByteBuffer.wrap(raw);b.position(2);return new MaintenanceContext(b.getShort()&65535,b.getShort()&65535,raw[6]==1,HexFormat.of().formatHex(raw));
    }
    public synchronized void authorizeMaintenance(String payload)throws CardError{
        byte[] raw=HexFormat.of().parseHex(payload);if(raw.length!=122)throw new IllegalArgumentException("Lệnh quản trị không hợp lệ.");ok("AUTHORIZE_COUNTER_MAINTENANCE",new CommandAPDU(0x80,0x88,0,0,raw));state=APPLET_SELECTED;
    }
    private String maintenanceProof(byte[] raw)throws CardError{if(raw.length!=127)throw new CardError(PROTOCOL,"Thiếu biên nhận quản trị được xác thực từ thẻ.");return HexFormat.of().formatHex(raw);}
    public synchronized String counterUpdateProfile(byte[] data)throws CardError{return maintenanceProof(ok("COUNTER_UPDATE_PROFILE",new CommandAPDU(0x80,0x89,0,0,data,256)));}
    public synchronized String counterResetPin()throws CardError{return maintenanceProof(ok("COUNTER_RESET_PIN",ApduCodec.command(0x8A)));}
    public synchronized String counterUnlockPin()throws CardError{return maintenanceProof(ok("COUNTER_UNLOCK_PIN",ApduCodec.command(0x8A)));}
    public synchronized String counterWritePhoto(byte[] photo)throws CardError{
        for(int at=0;at<photo.length;at+=220){int length=Math.min(220,photo.length-at);byte[] chunk=java.nio.ByteBuffer.allocate(length+2).putShort((short)at).put(photo,at,length).array();ok("COUNTER_PHOTO_CHUNK",new CommandAPDU(0x80,0x8B,0,0,chunk));}
        return maintenanceProof(ok("COUNTER_COMMIT_PHOTO",ApduCodec.command(0x8C)));
    }
    public synchronized String latestMaintenanceProof()throws CardError{return maintenanceProof(ok("GET_COUNTER_MAINTENANCE_PROOF",ApduCodec.command(0x8D)));}
    public record CounterCreditSupport(int step,int reason,boolean portableOaep){
        public boolean supported(){return step==0&&reason==0;}
        public String component(){return switch(step){case 1,2,9->"bộ nhớ tạm";case 3->"khóa AES-128";case 4->"khóa công khai RSA-2048";case 5->"AES-ECB";case 6->"RSA-OAEP";case 7->"bộ sinh số ngẫu nhiên bảo mật";case 8->"SHA-1 cho OAEP";default->"cơ chế cấp quyền nạp";};}
    }
    public synchronized CounterCreditSupport counterCreditSupport()throws CardError{
        var response=exchange("GET_COUNTER_CREDIT_SUPPORT",ApduCodec.command(0x18));byte[] raw=response.getData();
        if(response.getSW()!=0x9000||(raw.length!=4&&raw.length!=5)||raw[0]!=1||(raw.length==5&&raw[4]!=0&&raw[4]!=1))throw new CardError(PROTOCOL,"Cần CAP có chẩn đoán cấp quyền nạp để xác định thành phần lỗi.",response.getSW());
        return new CounterCreditSupport(raw[1]&255,((raw[2]&255)<<8)|(raw[3]&255),raw.length==5&&raw[4]==1);
    }
    public synchronized String enrollCounterCredit(String modulusHex,String handle,UUID issuance)throws CardError{
        byte[] modulus=HexFormat.of().parseHex(modulusHex);if(modulus.length!=256)throw new IllegalArgumentException("Sai khóa công khai hệ thống.");
        if(counterCreditFeature()<0)throw new CardError(PROTOCOL,"Cần applet hỗ trợ quyền nạp của quầy.");
        if(counterCreditFeature()==0){
            for(int part=0;part<2;part++){byte[] data=new byte[129];data[0]=(byte)part;System.arraycopy(modulus,part*128,data,1,128);ok("SET_CREDIT_AUTHORITY",new CommandAPDU(0x80,0x83,0,0,data));}
            byte[] binding=java.nio.ByteBuffer.allocate(32).put(HexFormat.of().parseHex(handle)).putLong(issuance.getMostSignificantBits()).putLong(issuance.getLeastSignificantBits()).array();
            ok("GENERATE_CARD_CREDIT_KEY",new CommandAPDU(0x80,0x84,0,0,binding));
        }
        return counterCreditEnvelope();
    }
    public synchronized String counterCreditEnvelope()throws CardError{
        var result=new java.io.ByteArrayOutputStream();for(int part=0;part<2;part++){byte[] bytes=ok("GET_CREDIT_ENVELOPE",new CommandAPDU(0x80,0x85,0,0,new byte[]{(byte)part},256));if(bytes.length!=128)throw new CardError(PROTOCOL,"Gói cấp quyền nạp tiền chưa đầy đủ.");result.writeBytes(bytes);}return HexFormat.of().formatHex(result.toByteArray());
    }
    public record CounterCreditContext(WalletState wallet,String contextHex){}
    public synchronized CounterCreditContext counterCreditContext()throws CardError{
        if(counterCreditFeature()!=1)throw new CardError(PROTOCOL,"Thẻ chưa hỗ trợ nạp bằng quyền của quầy. Cần thẻ phát hành với applet mới.");
        byte[] raw=ok("GET_COUNTER_CREDIT_CONTEXT",ApduCodec.command(0x80));if(raw.length!=24||raw[0]!=1||raw[1]!=1)throw new CardError(PROTOCOL,"Trạng thái nạp tại quầy không hợp lệ.");
        var b=java.nio.ByteBuffer.wrap(raw);b.position(2);int count=b.getShort()&65535,balance=b.getInt();if(count>=32767||balance<0||balance>10000000)throw new CardError(PROTOCOL,"Ví đạt giới hạn hoặc không hợp lệ.");return new CounterCreditContext(new WalletState(count,balance),HexFormat.of().formatHex(raw));
    }
    public record CounterCreditReceipt(TopUpReceipt receipt,String proofHex){}
    private CounterCreditReceipt decodeCounterCredit(byte[] raw)throws CardError{
        if(raw.length!=127)throw new CardError(PROTOCOL,"Thiếu xác thực kết quả nạp từ thẻ.");return new CounterCreditReceipt(decodeTopUp(Arrays.copyOf(raw,31)),HexFormat.of().formatHex(raw));
    }
    public synchronized CounterCreditReceipt counterCredit(String payloadHex)throws CardError{
        byte[] body=HexFormat.of().parseHex(payloadHex);if(body.length!=96)throw new IllegalArgumentException("Lệnh nạp không hợp lệ.");
        try{return decodeCounterCredit(ok("COUNTER_AUTHORIZED_TOP_UP",new CommandAPDU(0x80,0x81,0,0,body,256)));}finally{Arrays.fill(body,(byte)0);state=APPLET_SELECTED;}
    }
    public synchronized CounterCreditReceipt latestCounterCredit()throws CardError{return decodeCounterCredit(ok("GET_COUNTER_CREDIT_RECEIPT",ApduCodec.command(0x82)));}
    public synchronized void initialize(String handle,UUID issuance,String code,String name,java.time.LocalDate birth,int priority,char[] pin) throws CardError {
        initialize(handle,issuance,code,name,birth,priority,pin,null);
    }
    public synchronized boolean supportsPhone()throws CardError {
        var result=exchange("GET_ACCOUNT_FEATURE",ApduCodec.command(0x1C));
        if(result.getSW()==0x6D00)return false;
        if(result.getSW()!=0x9000||!Arrays.equals(result.getData(),new byte[]{1,1}))throw new CardError(PROTOCOL,"Không xác định được khả năng SĐT/tài khoản của thẻ.");return true;
    }
    public synchronized String accountProof(String challenge)throws CardError {
        byte[] input=HexFormat.of().parseHex(challenge);if(input.length!=80)throw new IllegalArgumentException("Xác thực không hợp lệ.");
        byte[] proof=ok("PROVE_ACCOUNT_ENROLLMENT",new CommandAPDU(0x80,0x1D,0,0,input,256));if(proof.length!=96)throw new CardError(PROTOCOL,"Thiếu bằng chứng cấp tài khoản từ thẻ.");return HexFormat.of().formatHex(proof);
    }
    public synchronized void initialize(String handle,UUID issuance,String code,String name,java.time.LocalDate birth,int priority,char[] pin,String phone) throws CardError {
        byte[] payload=null;
        try {
            if(phone!=null&&!supportsPhone())throw new CardError(PROTOCOL,"Thẻ chưa hỗ trợ SĐT. Cần CAP mới trên thẻ thử trống.");
            payload=ApduCodec.initialization(handle,issuance,code,name,birth,priority,pin,phone);
            ok("INITIALIZE_CARD",new CommandAPDU(0x80,0x40,0,0,payload)); state=APPLET_SELECTED;if(storageFeature!=null)storageFeature=new StorageFeature(1,1,true,1,7);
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
        updateProfile(id,revision,name,birth,priority,null);
    }
    public synchronized void updateProfile(UUID id,int revision,String name,java.time.LocalDate birth,int priority,String phone)throws CardError {
        if(phone!=null&&(!phone.matches("0[35789][0-9]{8}")||!supportsPhone()))throw new CardError(PROTOCOL,"Thẻ chưa hỗ trợ SĐT hoặc số điện thoại không hợp lệ.");
        byte[] n=name.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var b=java.nio.ByteBuffer.wrap(header(id,revision,1+n.length+5+(phone==null?0:11)));b.position(18);
        b.put((byte)n.length).put(n).putShort((short)birth.getYear()).put((byte)birth.getMonthValue()).put((byte)birth.getDayOfMonth()).put((byte)priority);
        if(phone!=null)b.put((byte)10).put(phone.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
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
        if(scheduledPasses)return PassState.scheduled(readBookings(java.nio.ByteBuffer.wrap(ok("GET_PASS_BOOKINGS",ApduCodec.command(0x7A)))));
        byte[] raw=ok("GET_PASS",ApduCodec.command(0x63));if(raw.length!=9)throw new CardError(PROTOCOL,"Phản hồi vé tháng sai độ dài.");
        var b=java.nio.ByteBuffer.wrap(raw);int scope=b.get()&255;var start=readDate(b);var end=readDate(b);validPass(scope,start,end);return new PassState(scope,start,end);
    }
    private TravelReceipt decodeTravel(byte[] raw) throws CardError {
        if(raw.length!=49&&(raw.length<50||raw.length>139))throw new CardError(PROTOCOL,"Receipt vé sai độ dài.");
        var b=java.nio.ByteBuffer.wrap(raw);UUID id=new UUID(b.getLong(),b.getLong());int counter=b.getShort()&65535,kind=b.get()&255,route=b.get()&255,station=b.get()&255;
        var date=readDate(b);int allow=b.get()&255,charge=b.getInt(),before=b.getInt(),after=b.getInt(),result=b.get()&255,reason=b.get()&255,scope=b.get()&255;
        var start=readDate(b);var end=readDate(b);validPass(scope,start,end);
        List<PassPeriod> passes=null;java.time.LocalDate requestedStart=null;FareQuote pricing=null;
        if(raw.length>49){int count=raw[49]&255,calendarEnd=50+9*count,tail=raw.length-calendarEnd;if(count>8||!Set.of(0,4,13,17).contains(tail))throw new CardError(PROTOCOL,"Receipt lịch vé sai độ dài.");b.limit(calendarEnd);passes=readBookings(b);b.limit(raw.length);if(tail==4||tail==17){requestedStart=readDate(b);if(requestedStart==null||kind!=3||date==null||requestedStart.isBefore(date))throw new CardError(PROTOCOL,"Ngày bắt đầu trong receipt không hợp lệ.");}if(tail>=13){int version=b.getInt(),base=b.getInt();var discounts=new ArrayList<Integer>();for(int i=0;i<4;i++)discounts.add(b.get()&255);int priority=b.get()&255;try{pricing=FareQuote.of(version,base,discounts,priority);}catch(IllegalArgumentException ex){throw new CardError(PROTOCOL,"Báo giá trong receipt không hợp lệ.");}}}
        if(passes!=null){var projected=PassState.scheduled(passes);if(scope!=projected.passScope()||!Objects.equals(start,projected.passStart())||!Objects.equals(end,projected.passEnd()))throw new CardError(PROTOCOL,"Tóm tắt vé không khớp lịch vé.");}
        if(id.equals(new UUID(0,0))||counter<1||counter>32767||(kind!=2&&kind!=3)||route<1||route>(kind==2?2:3)||date==null||allow>1
            ||(kind==2?(station<1||station>3):station!=0)||before<0||before>10_000_000||after<0||after>10_000_000
            ||charge<0||charge>(pricing==null?(kind==3?450000:15000):10000000)||(result!=1&&result!=2)||reason>(passes==null?6:7)||(result==1?reason!=0:reason==0)
            ||(result==2&&after!=before)||(result==1&&after!=before-charge))throw new CardError(PROTOCOL,"Receipt vé không nhất quán.");
        if(kind==3){
            int fee=pricing!=null?pricing.payable():route==1?200000:route==2?300000:450000;
            boolean valid=allow==0?charge==0&&(result==1||reason==6||passes!=null&&reason==7):result==1?charge==fee:reason==1?charge==fee&&before<fee:(reason==6||passes!=null&&reason==7)&&charge==0;
            boolean purchased=passes==null?scope==route:passes.stream().anyMatch(p->p.scope()==route);
            if(result==1&&requestedStart!=null){var requested=requestedStart;purchased=purchased&&passes.stream().anyMatch(p->p.scope()==route&&!p.start().isAfter(requested)&&!p.end().isBefore(requested.plusDays(29)));}
            if(!valid||result==1&&!purchased)throw new CardError(PROTOCOL,"Receipt thanh toán vé tháng không hợp lệ.");
        }
        String[] reasons={"OK","INSUFFICIENT","NO_PASS","EXPIRED","WRONG_ROUTE","NOT_YET_VALID","SCOPE_CHANGE_ACTIVE","SCHEDULE_FULL"};
        return new TravelReceipt(id,counter,kind==2?"TRIP":"RENEW",route,station,date,allow==1,charge,before,after,result==1?"SUCCESS":"REJECTED",reasons[reason],scope,start,end,passes,requestedStart,pricing);
    }
    private List<PassPeriod> readBookings(java.nio.ByteBuffer b)throws CardError{
        try{int count=b.get()&255;if(count>PassCalendar.CAPACITY||b.remaining()!=count*9)throw new IllegalArgumentException();var passes=new ArrayList<PassPeriod>();for(int i=0;i<count;i++)passes.add(new PassPeriod(b.get()&255,readDate(b),readDate(b)));return PassCalendar.checked(passes);}
        catch(java.nio.BufferUnderflowException|IllegalArgumentException e){throw new CardError(PROTOCOL,"Lịch vé sai định dạng hoặc trùng quyền.");}
    }
    public record StationState(WalletState wallet,PassState pass) {}
    public synchronized StationState stationState() throws CardError {
        // Station commands also end any previous PIN authorization on the card.
        if(state!=DISCONNECTED&&state!=PIN_BLOCKED)state=APPLET_SELECTED;
        byte[] raw=ok("READ_STATION_STATE",ApduCodec.command(scheduledPasses?0x7D:0x67));
        if(scheduledPasses){if(raw.length<7)throw new CardError(PROTOCOL,"Phản hồi trạm thiếu lịch vé.");var b=java.nio.ByteBuffer.wrap(raw);int counter=b.getShort()&65535,balance=b.getInt();if(counter>32767||balance<0||balance>10000000)throw new CardError(PROTOCOL,"Trạng thái ví tại trạm không hợp lệ.");return new StationState(new WalletState(counter,balance),PassState.scheduled(readBookings(b)));}
        if(raw.length!=15)throw new CardError(PROTOCOL,"Phản hồi ví/vé tại trạm sai độ dài.");
        var b=java.nio.ByteBuffer.wrap(raw);int counter=b.getShort()&65535,balance=b.getInt(),scope=b.get()&255;
        var start=readDate(b);var end=readDate(b);validPass(scope,start,end);
        if(counter>32767||balance<0||balance>10_000_000)throw new CardError(PROTOCOL,"Trạng thái ví tại trạm không hợp lệ.");
        return new StationState(new WalletState(counter,balance),new PassState(scope,start,end));
    }
    private TravelReceipt writeTravel(UUID id,int counter,int route,int station,java.time.LocalDate date,boolean allow,boolean renew,int instruction) throws CardError {
        return writeTravel(id,counter,route,station,date,allow,renew,instruction,false);
    }
    private TravelReceipt writeTravel(UUID id,int counter,int route,int station,java.time.LocalDate date,boolean allow,boolean renew,int instruction,boolean scheduled) throws CardError {
        return writeTravel(id,counter,route,station,date,allow,renew,instruction,scheduled,null);
    }
    private TravelReceipt writeTravel(UUID id,int counter,int route,int station,java.time.LocalDate date,boolean allow,boolean renew,int instruction,boolean scheduled,java.time.LocalDate requestedStart) throws CardError {
        return writeTravel(id,counter,route,station,date,allow,renew,instruction,scheduled,requestedStart,null);
    }
    private TravelReceipt writeTravel(UUID id,int counter,int route,int station,java.time.LocalDate date,boolean allow,boolean renew,int instruction,boolean scheduled,java.time.LocalDate requestedStart,FareQuote pricing) throws CardError {
        if(id==null||id.equals(new UUID(0,0))||counter<0||counter>=32767||route<1||route>(renew?3:2)||(!renew&&(station<1||station>3))||date==null||date.getYear()<2000||date.getYear()>2099)throw new IllegalArgumentException("Yêu cầu vé không hợp lệ.");
        if(requestedStart!=null&&(!renew||!scheduled||requestedStart.isBefore(date)||requestedStart.getYear()>2099))throw new IllegalArgumentException("Ngày bắt đầu không hợp lệ.");
        var b=java.nio.ByteBuffer.allocate((renew?(scheduled||allow?24:23):25)+(requestedStart==null?0:4)+(pricing==null?0:12)).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)counter).put((byte)route);
        if(!renew)b.put((byte)station);b.putShort((short)date.getYear()).put((byte)date.getMonthValue()).put((byte)date.getDayOfMonth());if(!renew||allow||scheduled)b.put((byte)(allow?1:0));
        if(requestedStart!=null)b.putShort((short)requestedStart.getYear()).put((byte)requestedStart.getMonthValue()).put((byte)requestedStart.getDayOfMonth());
        if(pricing!=null){b.putInt(pricing.version()).putInt(pricing.basePrice());for(int discount:pricing.discounts())b.put((byte)discount);}
        try {
            var r=decodeTravel(ok(renew?"RENEW_PASS":"VALIDATE_TRIP",new CommandAPDU(0x80,instruction,0,0,b.array(),256)));
            if(!r.id().equals(id)||r.counter()!=counter+1||!r.kind().equals(renew?"RENEW":"TRIP")||r.route()!=route||r.station()!=(renew?0:station)||!r.date().equals(date)||r.allowWallet()!=allow)throw new CardError(PROTOCOL,"Receipt không khớp yêu cầu vé.");
            if(scheduled!=(r.passes()!=null))throw new CardError(PROTOCOL,"Receipt sai phiên bản lịch vé.");
            if(!Objects.equals(requestedStart,r.requestedStart()))throw new CardError(PROTOCOL,"Receipt không khớp ngày bắt đầu đã chọn.");
            if(!Objects.equals(pricing,r.pricing()))throw new CardError(PROTOCOL,"Receipt không khớp báo giá hoặc đối tượng trên thẻ.");
            return r;
        }finally{Arrays.fill(b.array(),(byte)0);if(state!=DISCONNECTED&&state!=PIN_BLOCKED)state=APPLET_SELECTED;}
    }
    public synchronized TravelReceipt trip(UUID id,int counter,int route,int station,java.time.LocalDate date,boolean allowWallet) throws CardError {return writeTravel(id,counter,route,station,date,allowWallet,false,0x64);}
    public synchronized TravelReceipt stationTrip(UUID id,int counter,int route,int station,java.time.LocalDate date,boolean allowWallet) throws CardError {return writeTravel(id,counter,route,station,date,allowWallet,false,0x68);}
    public synchronized TravelReceipt renewPass(UUID id,int counter,int scope,java.time.LocalDate date) throws CardError {return writeTravel(id,counter,scope,0,date,false,true,0x65);}
    public synchronized TravelReceipt renewPass(UUID id,int counter,int scope,java.time.LocalDate date,boolean payFromWallet) throws CardError {return writeTravel(id,counter,scope,0,date,payFromWallet,true,0x65);}
    public synchronized TravelReceipt bookPass(UUID id,int counter,int scope,java.time.LocalDate date,boolean payFromWallet)throws CardError{return writeTravel(id,counter,scope,0,date,payFromWallet,true,0x7B,true);}
    public synchronized TravelReceipt bookPassAt(UUID id,int counter,int scope,java.time.LocalDate date,boolean payFromWallet,java.time.LocalDate start)throws CardError{Objects.requireNonNull(start,"Ngày bắt đầu");return writeTravel(id,counter,scope,0,date,payFromWallet,true,0x7F,true,start);}
    public synchronized TravelReceipt scheduledTrip(UUID id,int counter,int route,int station,java.time.LocalDate date,boolean allowWallet,boolean stationAccess)throws CardError{return writeTravel(id,counter,route,station,date,allowWallet,false,stationAccess?0x7E:0x7C,true);}
    public synchronized TravelReceipt bookPassPriced(UUID id,int counter,int scope,java.time.LocalDate date,boolean wallet,java.time.LocalDate start,FareQuote pricing)throws CardError{return writeTravel(id,counter,scope,0,date,wallet,true,start==null?0x7B:0x7F,true,start,Objects.requireNonNull(pricing));}
    public synchronized TravelReceipt pricedTrip(UUID id,int counter,int route,int station,java.time.LocalDate date,boolean wallet,boolean stationAccess,FareQuote pricing)throws CardError{return writeTravel(id,counter,route,station,date,wallet,false,stationAccess?0x7E:0x7C,true,null,Objects.requireNonNull(pricing));}
    public synchronized TravelReceipt latestStationTrip() throws CardError {
        if(state!=DISCONNECTED&&state!=PIN_BLOCKED)state=APPLET_SELECTED;
        TravelReceipt receipt=decodeTravel(ok("GET_STATION_TRIP_RESULT",ApduCodec.command(0x69)));
        if(!receipt.kind().equals("TRIP"))throw new CardError(PROTOCOL,"Kết quả không phải lượt đi tại trạm.");
        return receipt;
    }
    public synchronized TravelReceipt latestTravel() throws CardError {return decodeTravel(ok("GET_TRAVEL_RESULT",ApduCodec.command(0x66)));}
    public synchronized void disconnect() throws CardError { state = DISCONNECTED;scheduledPasses=false;bookingFeatures=-1;storageFeature=null; transport.disconnect(); }
    private void invalidate() { state = DISCONNECTED;scheduledPasses=false;bookingFeatures=-1;storageFeature=null; try { transport.disconnect(); } catch (CardError ignored) { } }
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
        if (sw == 0x6982) { state = APPLET_SELECTED;
            if(command.getINS()==0x81)throw new CardError(AUTH_REQUIRED,"Thẻ không chấp nhận quyền nạp của quầy. Kiểm tra cấp quyền thẻ và kết nối máy chủ.",sw);
            throw new CardError(AUTH_REQUIRED, "Cần xác thực PIN lại.", sw);
        }
        if(sw==0x6A81&&command.getINS()==0x84){
            String detail="AES-128/RSA-2048 OAEP";
            try{var support=counterCreditSupport();detail=support.component()+" (bước "+support.step()+", mã "+support.reason()+")";}catch(CardError ignored){}
            throw new CardError(PROTOCOL,"Applet đã kết nối nhưng không khởi tạo được "+detail+" để cấp quyền nạp. Kiểm tra hỗ trợ thuật toán của simulator JCIDE. Chưa phát hành hoặc nạp tiền vào thẻ.",sw);
        }
        if(sw==0x6A84&&command.getINS()==0x84)throw new CardError(PROTOCOL,"Applet đã kết nối nhưng simulator không đủ bộ nhớ để cấp quyền nạp. Kiểm tra cấu hình bộ nhớ JCIDE. Chưa phát hành hoặc nạp tiền vào thẻ.",sw);
        if(sw==0x6984||sw==0x6A81||sw==0x6A84)throw storageError(sw);
        if(sw==0x6D00&&command.getCLA()==0x80&&command.getINS()>=0x60&&command.getINS()<=0x69)
            throw new CardError(PROTOCOL,"Applet trên thẻ chưa hỗ trợ lệnh ví/vé tương thích đầu đọc. Cần bản applet mới trên thẻ thử.",sw);
        throw new CardError(PROTOCOL, "Thẻ từ chối lệnh "+name+" (SW="+String.format("%04X",sw)+").", sw);
    }
}
