import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.UUID;

/** Real applet source under the Java Card behavioral harness, not JCIDE evidence. */
public final class WalletChecks {
    static byte[] cmd(int ins, byte[] body, int sw) { return MaintenanceChecks.cmd(ins,body,sw); }
    static byte[] request(UUID id, int counter, long amount) {
        return ByteBuffer.allocate(22).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)counter).putInt((int)amount).array();
    }
    static void check(boolean ok, String message) { if(!ok) throw new AssertionError(message); }
    static void wallet(int counter, int balance) {
        AppletChecks.correct();
        check(Arrays.equals(cmd(0x60,new byte[0],0x9000),ByteBuffer.allocate(6).putShort((short)counter).putInt(balance).array()),"wallet state");
    }
    static byte[] top(UUID id, int counter, long amount, int sw) {
        AppletChecks.correct(); return cmd(0x61,request(id,counter,amount),sw);
    }
    static void receipt(byte[] actual, UUID id, int counter, int amount, int before, int after, int result) {
        byte[] expected=ByteBuffer.allocate(31).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)counter).putInt(amount).putInt(before).putInt(after).put((byte)result).array();
        check(Arrays.equals(actual,expected),"receipt fields");
    }
    public static void main(String[] args) {
        UUID id=new UUID(1,2), second=new UUID(3,4), rejected=new UUID(5,6);
        AppletChecks.blank(); cmd(0x60,new byte[0],0x6985); cmd(0x61,request(id,0,1),0x6985); cmd(0x62,new byte[0],0x6985);
        AppletChecks.install();
        check((AppletChecks.send("8010000000",0x9000)[3]&4)!=0,"wallet capability");
        cmd(0x60,new byte[0],0x6982); cmd(0x61,request(id,0,1),0x6982); cmd(0x62,new byte[0],0x6982);
        wallet(0,0); cmd(0x62,new byte[0],0x6A88);
        top(id,0,0,0x6A80); cmd(0x60,new byte[0],0x6982);
        top(id,0,5000001,0x6A80); top(id,0,0xFFFFFFFFL,0x6A80); top(new UUID(0,0),0,1,0x6A80); top(id,1,1,0x6985);
        AppletChecks.correct(); cmd(0x61,new byte[21],0x6700); cmd(0x60,new byte[0],0x6982);
        AppletChecks.correct(); AppletChecks.send("8061010016"+java.util.HexFormat.of().formatHex(request(id,0,1)),0x6A86); cmd(0x60,new byte[0],0x6982);
        byte[] first=top(id,0,5000000,0x9000); receipt(first,id,1,5000000,0,5000000,1);
        cmd(0x60,new byte[0],0x6982); cmd(0x62,new byte[0],0x6982);
        check(Arrays.equals(first,top(id,0,5000000,0x9000)),"exact replay"); wallet(1,5000000);
        top(id,0,1,0x6985); top(id,1,5000000,0x6985); wallet(1,5000000);
        receipt(top(second,1,5000000,0x9000),second,2,5000000,5000000,10000000,1);
        byte[] rejection=top(rejected,2,1,0x9000); receipt(rejection,rejected,3,1,10000000,10000000,2);
        check(Arrays.equals(rejection,top(rejected,2,1,0x9000)),"rejection replay"); wallet(3,10000000);
        AppletChecks.card.deselect(); AppletChecks.card.select(); cmd(0x62,new byte[0],0x6982); AppletChecks.correct();
        check(Arrays.equals(rejection,cmd(0x62,new byte[0],0x9000)),"receipt survives deselect");
        top(id,0,5000000,0x6985); wallet(3,10000000);
        // Any TOP_UP attempt must close a previously authorized photo upload too.
        AppletChecks.correct(); cmd(0x52,MaintenanceChecks.header(new UUID(10,11),1,new byte[]{0,1}),0x9000);
        cmd(0x61,request(new UUID(12,13),3,1),0x6982); cmd(0x53,new byte[]{0,0,1},0x6982);
        // Exercise carry across every money byte and the unsigned short boundary.
        AppletChecks.install(); receipt(top(id,0,65535,0x9000),id,1,65535,0,65535,1);
        receipt(top(second,1,1,0x9000),second,2,1,65535,65536,1); wallet(2,65536);
        // Counter must stop at 32767; replay still succeeds at the boundary.
        AppletChecks.install(); byte[] last=null; UUID lastId=null;
        // Set up the boundary directly: each VERIFY now correctly runs the full PIN KDF.
        // The carry paths are exercised above; repeating every intermediate counter adds no boundary coverage.
        try{var count=AppletChecks.card.getClass().getDeclaredField("walletCounter");count.setAccessible(true);count.setShort(AppletChecks.card,(short)32765);
            Object store=StorageKeyChecks.get(AppletChecks.card,"finances");byte[] plain=new byte[260];ByteBuffer.wrap(plain).putShort((short)32765).putInt(32765);
            var stage=store.getClass().getDeclaredMethod("stage",byte.class,byte[].class,short.class,byte[].class);stage.setAccessible(true);stage.invoke(store,(byte)3,new byte[16],(short)0,plain);
            var publish=store.getClass().getDeclaredMethod("publish",byte.class);publish.setAccessible(true);javacard.framework.JCSystem.beginTransaction();publish.invoke(store,(byte)3);javacard.framework.JCSystem.commitTransaction();
        }catch(Exception failure){throw new AssertionError(failure);}
        for(int n=32765;n<32767;n++) { lastId=new UUID(42,n+1); last=top(lastId,n,1,0x9000); }
        wallet(32767,32767); check(Arrays.equals(last,top(lastId,32766,1,0x9000)),"replay at max counter");
        top(new UUID(43,1),32767,1,0x6985); wallet(32767,32767);
        System.out.println("PASS: wallet source checks "+AppletChecks.checks+" APDUs (not JCIDE evidence)");
    }
}
