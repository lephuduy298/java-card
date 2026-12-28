package vn.transport.desktop.card.codec;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;
import javax.smartcardio.*;
import vn.transport.desktop.model.*;
import vn.transport.desktop.card.client.CardError;
import static vn.transport.desktop.card.client.CardError.Kind.PROTOCOL;
public final class ApduCodec {
    private ApduCodec() { }
    public static byte[] aid() {
        Properties p = new Properties();
        try (InputStream in = ApduCodec.class.getResourceAsStream("/stage-1.properties")) {
            if (in == null) throw new IOException("Missing protocol configuration");
            p.load(in); return HexFormat.of().parseHex(p.getProperty("applet.aid"));
        } catch (IOException | IllegalArgumentException e) { throw new IllegalStateException("Invalid protocol configuration", e); }
    }
    public static CommandAPDU select() { return new CommandAPDU(0, 0xA4, 4, 0, aid(), 256); }
    public static CommandAPDU command(int ins) { return new CommandAPDU(0x80, ins, 0, 0, 256); }
    public static CardStatus status(byte[] data) throws CardError {
        if (data.length != 4 || (data[0] != 1 && data[0] != 2) || data[1]<0 || data[1]>2
                || (data[0]==1 && data[1]==0) || data[2]<0 || data[2]>5
                || (data[0]==1?data[3]!=1:data[3]!=3&&data[3]!=7&&data[3]!=15&&data[3]!=31&&data[3]!=63&&data[3]!=127&&data[3]!=(byte)255) || ((data[1]==2)!=(data[2]==0)))
            throw malformed();
        return new CardStatus(data[0], data[1], data[2], data[3]&255);
    }
    public static Profile profile(byte[] data) throws CardError {
        Map<Integer, byte[]> fields = new HashMap<>();
        ByteBuffer b = ByteBuffer.wrap(data);
        while (b.hasRemaining()) {
            if (b.remaining() < 3) throw malformed();
            int tag = b.get() & 255, length = b.getShort() & 65535;
            int limit = tag==1?24:tag==2?120:tag==3?4:tag==4?1:tag==5?10:0;
            if (length == 0 || length > limit || length > b.remaining() || fields.containsKey(tag)) throw malformed();
            byte[] value = new byte[length]; b.get(value);
            fields.put(tag,value);
        }
        if(!fields.containsKey(1)||!fields.containsKey(2)||(fields.size()!=2&&fields.size()!=4&&fields.size()!=5)) throw malformed();
        java.time.LocalDate birth=null; int priority=-1;
        if(fields.size()>=4) {
            byte[] date=fields.get(3), p=fields.get(4);
            if(date.length!=4||p.length!=1||p[0]<0||p[0]>3) throw malformed();
            try { birth=java.time.LocalDate.of(((date[0]&255)<<8)|(date[1]&255),date[2]&255,date[3]&255); }
            catch(java.time.DateTimeException e) { throw malformed(); }
            priority=p[0];
        }
        String phone=fields.containsKey(5)?utf8(fields.get(5)):null;
        if(phone!=null&&!phone.matches("0[35789][0-9]{8}"))throw malformed();
        return new Profile(utf8(fields.get(1)),utf8(fields.get(2)),birth,priority,phone);
    }
    private static String utf8(byte[] data) throws CardError {
        try { return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString(); }
        catch(CharacterCodingException e) { throw malformed(); }
    }
    public static CardIdentity identity(byte[] data) throws CardError {
        if(data.length!=33||data[0]!=2) throw malformed();
        ByteBuffer b=ByteBuffer.wrap(data,17,16);
        return new CardIdentity(HexFormat.of().formatHex(data,1,17),new UUID(b.getLong(),b.getLong()));
    }
    public static byte[] initialization(String handle,UUID issuance,String code,String name,java.time.LocalDate birth,int priority,char[] pin) throws CardError {
        return initialization(handle,issuance,code,name,birth,priority,pin,null);
    }
    public static byte[] initialization(String handle,UUID issuance,String code,String name,java.time.LocalDate birth,int priority,char[] pin,String phone) throws CardError {
        if(phone!=null&&!phone.matches("0[35789][0-9]{8}"))throw malformed();
        byte[] h,c,n;
        try { h=HexFormat.of().parseHex(handle); c=code.getBytes(StandardCharsets.US_ASCII); n=name.getBytes(StandardCharsets.UTF_8); }
        catch(RuntimeException ex) { throw malformed(); }
        if(h.length!=16||!code.matches("[A-Z0-9]{1,24}")||n.length<1||n.length>120||birth==null||priority<0||priority>3||pin.length!=6) throw malformed();
        ByteBuffer b=ByteBuffer.allocate(32+2+c.length+n.length+11+(phone==null?0:11));
        b.put(h).putLong(issuance.getMostSignificantBits()).putLong(issuance.getLeastSignificantBits()).put((byte)c.length).put(c).put((byte)n.length).put(n)
            .putShort((short)birth.getYear()).put((byte)birth.getMonthValue()).put((byte)birth.getDayOfMonth()).put((byte)priority);
        for(char digit:pin) { if(digit<'0'||digit>'9') throw malformed(); b.put((byte)digit); }
        if(phone!=null)b.put((byte)10).put(phone.getBytes(StandardCharsets.US_ASCII));
        return b.array();
    }
    private static CardError malformed() { return new CardError(PROTOCOL, "Phản hồi thẻ sai định dạng hoặc phiên bản."); }
}
