import java.nio.ByteBuffer;
import java.time.LocalDate;
import java.util.*;

/** Source behavior only; does not establish Java Card converter or JCIDE compatibility. */
public final class TravelChecks {
    static final byte[] EMPTY=new byte[0];
    static int sequence;
    static UUID id() { return new UUID(73,++sequence); }
    static byte[] date(String value) { LocalDate d=LocalDate.parse(value); return ByteBuffer.allocate(4).putShort((short)d.getYear()).put((byte)d.getMonthValue()).put((byte)d.getDayOfMonth()).array(); }
    static byte[] request(UUID id,int counter,int route,int station,String day,int allow,boolean renewal) {
        ByteBuffer b=ByteBuffer.allocate(renewal?23:25).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).putShort((short)counter).put((byte)route);
        if(!renewal)b.put((byte)station);
        b.put(date(day)); if(!renewal)b.put((byte)allow); return b.array();
    }
    static byte[] write(int ins,byte[] body,int sw) { AppletChecks.correct(); return MaintenanceChecks.cmd(ins,body,sw); }
    static byte[] trip(int counter,int route,String day,int allow) { return write(0x64,request(id(),counter,route,1,day,allow,false),0x9000); }
    static byte[] renew(int counter,int scope,String day) { return write(0x65,request(id(),counter,scope,0,day,0,true),0x9000); }
    static void eq(boolean yes,String message) { if(!yes)throw new AssertionError(message); }
    static int money(byte[] r,int at) { return ByteBuffer.wrap(r).getInt(at); }
    static void result(byte[] r,int counter,int kind,int charge,int before,int after,int success,int reason) {
        eq(r.length==49,"receipt length");eq(ByteBuffer.wrap(r).getShort(16)==counter,"counter");eq(r[18]==kind,"kind");
        eq(money(r,26)==charge&&money(r,30)==before&&money(r,34)==after,"money");eq(r[38]==success&&r[39]==reason,"result/reason: "+r[38]+"/"+r[39]);
    }
    static void pass(byte[] r,int scope,String start,String end) {
        eq(r[40]==scope,"pass scope");eq(Arrays.equals(Arrays.copyOfRange(r,41,45),date(start)),"pass start");eq(Arrays.equals(Arrays.copyOfRange(r,45,49),date(end)),"pass end");
    }
    static void priority(int p) {
        AppletChecks.blank(); byte[] b=HexFormat.of().parseHex(AppletChecks.initialize("An").substring(10));b[b.length-7]=(byte)p;
        MaintenanceChecks.cmd(0x40,b,0x9000);
    }
    static void policies() {
        for(int p=0;p<4;p++) {
            priority(p);WalletChecks.top(id(),0,100000,0x9000);
            int fare=p==3?0:p==0?8000:4000;
            result(trip(1,1,"2026-12-02",1),2,2,fare,100000,100000-fare,1,0);
            int rail=p==3?0:p==0?15000:7500;
            result(trip(2,2,"2026-12-02",1),3,2,rail,100000-fare,100000-fare-rail,1,0);
        }
        AppletChecks.install();result(trip(0,1,"2026-12-02",0),1,2,0,0,0,2,2);
        result(trip(1,1,"2026-12-02",1),2,2,8000,0,0,2,1);
        WalletChecks.wallet(2,0);
    }
    static void passes() {
        AppletChecks.install();byte[] r=renew(0,1,"2026-12-02"); result(r,1,3,0,0,0,1,0); pass(r,1,"2026-12-02","2026-12-31");
        AppletChecks.correct();eq(Arrays.equals(MaintenanceChecks.cmd(0x63,EMPTY,0x9000),Arrays.copyOfRange(r,40,49)),"get pass");
        result(trip(1,1,"2026-12-01",0),2,2,0,0,0,2,5);
        result(trip(2,1,"2026-12-02",0),3,2,0,0,0,1,0);
        result(trip(3,1,"2026-12-31",0),4,2,0,0,0,1,0);
        result(trip(4,1,"2027-01-01",0),5,2,0,0,0,2,3);
        result(trip(5,2,"2026-12-02",0),6,2,0,0,0,2,4);
        r=renew(6,2,"2026-12-02");result(r,7,3,0,0,0,2,6);pass(r,1,"2026-12-02","2026-12-31");
        r=renew(7,1,"2026-12-01");pass(r,1,"2026-12-02","2027-01-30");
        r=renew(8,3,"2027-01-31");pass(r,3,"2027-01-31","2027-03-01");result(trip(9,2,"2027-02-28",0),10,2,0,0,0,1,0);
        AppletChecks.install();pass(renew(0,1,"2000-02-01"),1,"2000-02-01","2000-03-01");
        AppletChecks.install();pass(renew(0,1,"2099-12-02"),1,"2099-12-02","2099-12-31");
        write(0x65,request(id(),1,1,0,"2099-12-02",0,true),0x6A80);WalletChecks.wallet(1,0);
        AppletChecks.install();write(0x65,request(id(),0,1,0,"2099-12-03",0,true),0x6A80);WalletChecks.wallet(0,0);
    }
    static void replayAndAuth() {
        AppletChecks.blank();MaintenanceChecks.cmd(0x63,EMPTY,0x6985);MaintenanceChecks.cmd(0x66,EMPTY,0x6985);
        AppletChecks.install();MaintenanceChecks.cmd(0x63,EMPTY,0x6982);MaintenanceChecks.cmd(0x64,new byte[25],0x6982);
        AppletChecks.correct();eq(Arrays.equals(MaintenanceChecks.cmd(0x63,EMPTY,0x9000),new byte[9]),"empty pass");MaintenanceChecks.cmd(0x66,EMPTY,0x6A88);
        UUID uuid=id();byte[] body=request(uuid,0,1,2,"2026-12-02",0,false),r=write(0x64,body,0x9000);
        eq(r[19]==1&&r[20]==2&&r[25]==0&&Arrays.equals(Arrays.copyOfRange(r,21,25),date("2026-12-02")),"request fields");
        MaintenanceChecks.cmd(0x63,EMPTY,0x6982);eq(Arrays.equals(r,write(0x64,body,0x9000)),"exact trip replay");
        byte[] altered=body.clone();altered[24]=1;write(0x64,altered,0x6985);
        write(0x65,request(uuid,0,1,0,"2026-12-02",0,true),0x6985);WalletChecks.top(uuid,0,1,0x6985);
        AppletChecks.correct();MaintenanceChecks.cmd(0x62,EMPTY,0x6A88);eq(Arrays.equals(r,MaintenanceChecks.cmd(0x66,EMPTY,0x9000)),"read keeps PIN");
        AppletChecks.card.deselect();AppletChecks.card.select();MaintenanceChecks.cmd(0x66,EMPTY,0x6982);AppletChecks.correct();eq(Arrays.equals(r,MaintenanceChecks.cmd(0x66,EMPTY,0x9000)),"persistent travel result");
        WalletChecks.top(id(),1,20000,0x9000);AppletChecks.correct();MaintenanceChecks.cmd(0x66,EMPTY,0x6A88);
        UUID topId=id();WalletChecks.top(topId,2,1,0x9000);write(0x64,request(topId,2,1,1,"2026-12-02",1,false),0x6985);
        UUID renewId=id();body=request(renewId,3,2,0,"2026-12-02",0,true);r=write(0x65,body,0x9000);eq(Arrays.equals(r,write(0x65,body,0x9000)),"renew replay");WalletChecks.wallet(4,20001);
        write(0x64,request(id(),3,1,1,"2026-12-02",1,false),0x6985);
        for(int index:new int[]{18,19,24}) { body=request(id(),4,1,1,"2026-12-02",1,false);body[index]=(byte)(index==24?2:0);write(0x64,body,0x6A80);MaintenanceChecks.cmd(0x63,EMPTY,0x6982); }
        write(0x64,request(new UUID(0,0),4,1,1,"2026-12-02",1,false),0x6A80);
        body=request(id(),4,1,1,"2026-12-02",1,false);body[22]=2;body[23]=30;write(0x64,body,0x6A80);
        write(0x64,request(id(),4,1,1,"1999-12-31",1,false),0x6A80);
        write(0x64,new byte[24],0x6700);WalletChecks.wallet(4,20001);
        AppletChecks.correct();MaintenanceChecks.cmd(0x52,MaintenanceChecks.header(id(),1,new byte[]{0,1}),0x9000);
        MaintenanceChecks.cmd(0x64,request(id(),4,1,1,"2026-12-02",1,false),0x6982);MaintenanceChecks.cmd(0x53,new byte[]{0,0,1},0x6982);
    }
    static void fallbackAndCalendar() {
        AppletChecks.install();WalletChecks.top(id(),0,100000,0x9000);
        byte[] r=renew(1,1,"2026-12-02");result(r,2,3,0,100000,100000,1,0);
        r=trip(2,1,"2026-12-31",1);result(r,3,2,0,100000,100000,1,0);pass(r,1,"2026-12-02","2026-12-31");
        r=trip(3,2,"2026-12-31",1);result(r,4,2,15000,100000,85000,1,0);pass(r,1,"2026-12-02","2026-12-31");
        r=trip(4,1,"2027-01-01",0);result(r,5,2,0,85000,85000,2,3);
        r=trip(5,1,"2027-01-01",1);result(r,6,2,8000,85000,77000,1,0);
        for(String[] dates:new String[][]{{"2001-02-01","2001-03-02"},{"2024-02-29","2024-03-29"},{"2026-04-30","2026-05-29"},{"2026-12-31","2027-01-29"}}) {
            AppletChecks.install();pass(renew(0,3,dates[0]),3,dates[0],dates[1]);
        }
        AppletChecks.install();byte[] body=request(id(),0,1,3,"2026-12-02",0,false);
        AppletChecks.correct();AppletChecks.send("8064010019"+HexFormat.of().formatHex(body),0x6A86);MaintenanceChecks.cmd(0x63,EMPTY,0x6982);
        result(write(0x64,body,0x9000),1,2,0,0,0,2,2);
        write(0x65,request(id(),1,0,0,"2026-12-02",0,true),0x6A80);
        write(0x65,request(id(),1,4,0,"2026-12-02",0,true),0x6A80);
        WalletChecks.wallet(1,0);
    }
    public static void main(String[] args) {
        policies();passes();replayAndAuth();fallbackAndCalendar();System.out.println("PASS: travel source checks "+AppletChecks.checks+" APDUs (not JCIDE evidence)");
    }
}
