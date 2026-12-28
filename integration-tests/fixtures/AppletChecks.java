import java.util.*;
import java.nio.charset.StandardCharsets;
import javacard.framework.*;
import vn.transport.card.TransportApplet;

public final class AppletChecks {
    static TransportApplet card;
    static int checks;
    static void blank() { TransportApplet.install(new byte[0],(short)0,(byte)0); card=(TransportApplet)Applet.installed; card.select(); }
    static void install() { blank(); send(initialize("Nguyễn Văn An"),0x9000); }
    static String initialize(String name) {
        var b=java.nio.ByteBuffer.allocate(255);
        b.put(HexFormat.of().parseHex("112233445566778899AABBCCDDEEFF00"));
        b.putLong(1).putLong(2);
        byte[] code="DEMO000001".getBytes(StandardCharsets.US_ASCII),n=name.getBytes(StandardCharsets.UTF_8);
        b.put((byte)code.length).put(code).put((byte)n.length).put(n).putShort((short)2000).put((byte)2).put((byte)29).put((byte)0).put("123456".getBytes(StandardCharsets.US_ASCII));
        byte[] body=Arrays.copyOf(b.array(),b.position());
        return "80400000"+String.format("%02X",body.length)+HexFormat.of().formatHex(body);
    }
    static byte[] send(String hex, int expected) { return send(hex,expected,2); }
    static byte[] send(String hex, int expected, int chunk) {
        APDU a=new APDU(HexFormat.of().parseHex(hex),chunk); int sw=0x9000;
        try { card.process(a); } catch (ISOException e) { sw=e.sw & 65535; }
        if(sw!=expected) throw new AssertionError("Expected " + Integer.toHexString(expected)+" got "+Integer.toHexString(sw));
        checks++; return a.response;
    }
    static void tries(int n) { if(send("8010000000",0x9000)[2]!=n) throw new AssertionError("tries " +n); }
    static void correct() { send("8020000006313233343536",0x9000); }
    static void wrong(int left) { send("8020000006303030303030",0x63C0|left); }
    public static void main(String[] args) {
        blank();
        if(!Arrays.equals(send("8010000000",0x9000),new byte[]{2,0,5,(byte)255})) throw new AssertionError("Uninitialized status");
        send("8030000000",0x6985); send("8020000006313233343536",0x6985); send("8012000000",0x6985);
        send("8040000001FF",0x6700);
        send(initialize("Nguyễn Văn An"),0x9000,1);
        send(initialize("Other"),0x6985);
        if(send("8012000000",0x9000).length!=33) throw new AssertionError("Identity");
        send("8030000000",0x6982);
        install();
        card.selecting=true; send("00A4040007F05452414E0101",0x9000); card.selecting=false;
        tries(5); send("8030000000",0x6982); correct();
        String profile=new String(send("8030000000",0x9000),StandardCharsets.UTF_8);
        if(!profile.contains("DEMO000001") || !profile.contains("Nguyễn Văn An")) throw new AssertionError("UTF-8 profile");
        wrong(4); send("8030000000",0x6982); wrong(3); correct(); tries(5);
        send("8011000000",0x9000); send("8030000000",0x6982);
        correct(); card.deselect(); card.select(); send("8030000000",0x6982);
        wrong(4); wrong(3); wrong(2); card.deselect(); card.select(); tries(2);
        wrong(1); wrong(0); send("8020000006313233343536",0x6983); tries(0);
        card.deselect(); card.select(); send("8020000006313233343536",0x6983);
        install(); correct(); send("80200000023132",0x63C4); send("8030000000",0x6982);
        send("8020000006313233343561",0x63C3); send("8020000000",0x63C2);
        send("802000000731323334353637",0x63C1); send("8020000006313233343536",0x9000); tries(5);
        send("801000000131",0x6700); send("801000000231",0x6700); send("8099000000",0x6D00); send("0010000000",0x6E00);
        correct(); send("8020010006313233343536",0x6A86); send("8030000000",0x6982); tries(5);
        send("8020000006313233343536",0x9000,1); send("8030000000",0x9000);
        System.out.println("PASS: "+checks+" applet checks against source (behavioral doubles; not JCIDE evidence)");
    }
}
