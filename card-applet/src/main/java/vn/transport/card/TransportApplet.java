package vn.transport.card;
import javacard.framework.*;

/** Protocol 2: development issuance and maintenance, without AES/device signatures. */
public final class TransportApplet extends Applet {
    private final OwnerPIN pin;
    private final byte[] incoming,identity,lastOperation;
    private final byte[] profile0,profile1,photo0,photo1;
    private byte[] profile;
    private byte profileBank,photoBank,lastKind;
    private short revision,photoLength;
    private final short[] upload;
    private final byte[] uploadId;
    private short profileLength;
    private boolean initialized;
    private TransportApplet() {
        pin=new OwnerPIN((byte)5,(byte)6);
        incoming=JCSystem.makeTransientByteArray((short)255,JCSystem.CLEAR_ON_DESELECT);
        profile0=new byte[180];profile1=new byte[180];profile=profile0;
        photo0=new byte[2048];photo1=new byte[2048];
        identity=new byte[32]; lastOperation=new byte[16];
        upload=JCSystem.makeTransientShortArray((short)3,JCSystem.CLEAR_ON_DESELECT);
        uploadId=JCSystem.makeTransientByteArray((short)16,JCSystem.CLEAR_ON_DESELECT); register();
    }
    public static void install(byte[] data,short offset,byte length) { new TransportApplet(); }
    public boolean select() { pin.reset(); upload[0]=0; return true; }
    public void deselect() { pin.reset(); upload[0]=0; }
    public void process(APDU apdu) {
        try { dispatch(apdu); }
        catch(ISOException e) { if(apdu.getBuffer()[1]>=0x50&&apdu.getBuffer()[1]<=0x56) { pin.reset(); upload[0]=0; } throw e; }
        catch(RuntimeException e) { pin.reset(); ISOException.throwIt((short)0x6F00); }
        finally { Util.arrayFillNonAtomic(incoming,(short)0,(short)incoming.length,(byte)0); }
    }
    private void dispatch(APDU apdu) {
        if(selectingApplet()) { pin.reset(); return; }
        byte[] b=apdu.getBuffer();
        if(b[0]!=(byte)0x80) ISOException.throwIt(ISO7816.SW_CLA_NOT_SUPPORTED);
        byte ins=b[1];
        if(ins!=0x10&&ins!=0x11&&ins!=0x12&&ins!=0x20&&ins!=0x30&&ins!=0x40&&ins!=0x13&&ins!=0x14&&(ins<0x50||ins>0x56)) ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        if(ins==0x20) { pin.reset(); upload[0]=0; }
        if(b[2]!=0||b[3]!=0) ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
        short length=(short)(b[4]&0xFF),got=apdu.setIncomingAndReceive(),total=0;
        while(got>0) {
            if((short)(total+got)>length) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
            Util.arrayCopyNonAtomic(b,(short)5,incoming,total,got); total+=got;
            if(total==length) break;
            got=apdu.receiveBytes((short)5);
        }
        if(total!=length) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        if(ins==0x40) { initialize(length); return; }
        if(ins>=0x50&&ins<=0x56) { maintenance(apdu,ins,length); return; }
        if(ins==0x20) { if(!initialized) ISOException.throwIt((short)0x6985); verify(length); return; }
        if(length!=0) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        if(ins==0x11) { pin.reset(); upload[0]=0; return; }
        if(ins==0x10) {
            b[0]=2; b[1]=!initialized?(byte)0:pin.getTriesRemaining()==0?(byte)2:(byte)1;
            b[2]=pin.getTriesRemaining(); b[3]=3;
            apdu.setOutgoingAndSend((short)0,(short)4); return;
        }
        if(!initialized) ISOException.throwIt((short)0x6985);
        if(ins==0x13) { putShort(b,(short)0,revision); putShort(b,(short)2,photoLength); putShort(b,(short)4,(short)2048); apdu.setOutgoingAndSend((short)0,(short)6); return; }
        if(ins==0x14) { Util.arrayCopyNonAtomic(lastOperation,(short)0,b,(short)0,(short)16); b[16]=lastKind; putShort(b,(short)17,revision); apdu.setOutgoingAndSend((short)0,(short)19); return; }
        if(ins==0x12) {
            b[0]=2; Util.arrayCopyNonAtomic(identity,(short)0,b,(short)1,(short)32);
            apdu.setOutgoingAndSend((short)0,(short)33); return;
        }
        if(!pin.isValidated()) ISOException.throwIt(ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED);
        Util.arrayCopyNonAtomic(profile,(short)0,b,(short)0,profileLength); apdu.setOutgoingAndSend((short)0,profileLength);
    }
    private void verify(short length) {
        if(pin.getTriesRemaining()==0) ISOException.throwIt((short)0x6983);
        boolean format=length==6;
        for(short i=0;i<length;i++) if(incoming[i]<'0'||incoming[i]>'9') format=false;
        if(!pin.check(incoming,(short)0,format?(byte)6:(byte)0)) ISOException.throwIt((short)(0x63C0|pin.getTriesRemaining()));
    }
    private void initialize(short length) {
        if(initialized) ISOException.throwIt((short)0x6985);
        if(length<47) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        short codeLen=(short)(incoming[32]&0xFF),nameOffset=(short)(34+codeLen);
        if(codeLen<1||codeLen>24||nameOffset>=length) ISOException.throwIt((short)0x6A80);
        short nameLen=(short)(incoming[(short)(33+codeLen)]&0xFF),dateOffset=(short)(nameOffset+nameLen);
        if(nameLen<1||nameLen>120||(short)(dateOffset+11)!=length) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        boolean handleNonzero=false;
        for(short i=0;i<16;i++) if(incoming[i]!=0) handleNonzero=true;
        if(!handleNonzero) ISOException.throwIt((short)0x6A80);
        for(short i=33;i<(short)(33+codeLen);i++) if((incoming[i]<'A'||incoming[i]>'Z')&&(incoming[i]<'0'||incoming[i]>'9')) ISOException.throwIt((short)0x6A80);
        utf8(nameOffset,nameLen);
        short year=(short)(((short)(incoming[dateOffset]&0xFF)<<8)|(short)(incoming[(short)(dateOffset+1)]&0xFF));
        short month=(short)(incoming[(short)(dateOffset+2)]&0xFF),day=(short)(incoming[(short)(dateOffset+3)]&0xFF),maxDay=31;
        if(year<1900||year>2099||month<1||month>12) ISOException.throwIt((short)0x6A80);
        if(month==4||month==6||month==9||month==11) maxDay=30;
        if(month==2) maxDay=(short)((year%4==0&&(year%100!=0||year%400==0))?29:28);
        if(day<1||day>maxDay||incoming[(short)(dateOffset+4)]<0||incoming[(short)(dateOffset+4)]>3) ISOException.throwIt((short)0x6A80);
        for(short i=(short)(dateOffset+5);i<length;i++) if(incoming[i]<'0'||incoming[i]>'9') ISOException.throwIt((short)0x6A80);
        JCSystem.beginTransaction();
        try {
            Util.arrayCopy(incoming,(short)0,identity,(short)0,(short)32);
            short at=field((byte)1,(short)33,codeLen,(short)0);
            at=field((byte)2,nameOffset,nameLen,at);
            at=field((byte)3,dateOffset,(short)4,at);
            at=field((byte)4,(short)(dateOffset+4),(short)1,at);
            profileLength=at; pin.update(incoming,(short)(dateOffset+5),(byte)6); initialized=true; revision=1;
            JCSystem.commitTransaction();
        } catch(RuntimeException e) { if(JCSystem.getTransactionDepth()!=0) JCSystem.abortTransaction(); throw e; }
        pin.reset();
    }
    private short number(short at) { return (short)(((short)(incoming[at]&255)<<8)|(short)(incoming[(short)(at+1)]&255)); }
    private void putShort(byte[] b,short at,short n) { b[at]=(byte)(n>>8); b[(short)(at+1)]=(byte)n; }
    private void authorized() { if(!pin.isValidated()) ISOException.throwIt((short)0x6982); }
    private void header(short length,short minimum) {
        if(length<minimum) ISOException.throwIt((short)0x6700);
        if(revision==32767||number((short)16)!=revision) ISOException.throwIt((short)0x6985);
        boolean nonzero=false,different=false;
        for(short i=0;i<16;i++) { if(incoming[i]!=0) nonzero=true; if(incoming[i]!=lastOperation[i]) different=true; }
        if(!nonzero||!different) ISOException.throwIt((short)0x6985);
    }
    private void receipt(byte kind,byte[] id) {
        Util.arrayCopy(id,(short)0,lastOperation,(short)0,(short)16); lastKind=kind; revision++;
    }
    private void date(short at) {
        short y=number(at),m=(short)(incoming[(short)(at+2)]&255),d=(short)(incoming[(short)(at+3)]&255),max=31;
        if(y<1900||y>2099||m<1||m>12) ISOException.throwIt((short)0x6A80);
        if(m==4||m==6||m==9||m==11) max=30;
        if(m==2) max=(short)((y%4==0&&(y%100!=0||y%400==0))?29:28);
        if(d<1||d>max||incoming[(short)(at+4)]<0||incoming[(short)(at+4)]>3) ISOException.throwIt((short)0x6A80);
    }
    private void maintenance(APDU apdu,byte ins,short length) {
        if(!initialized) ISOException.throwIt((short)0x6985);
        if(ins==0x55) { readPhoto(apdu,length); return; }
        if(ins==0x56) { if(length!=0) ISOException.throwIt((short)0x6700); upload[0]=0; pin.reset(); return; }
        if(ins==0x53) { chunkPhoto(length); return; }
        if(ins==0x54) { commitPhoto(length); return; }
        try {
            authorized(); upload[0]=0; header(length,(short)18);
            if(ins==0x50) updateProfile(length);
            else if(ins==0x51) updatePin(length);
            else beginPhoto(length);
        } finally { pin.reset(); }
    }
    private void readPhoto(APDU apdu,short length) {
        authorized(); if(length!=3) ISOException.throwIt((short)0x6700);
        short offset=number((short)0),count=(short)(incoming[2]&255);
        if(offset<0||count<1||count>220||offset>photoLength||count>(short)(photoLength-offset)) ISOException.throwIt((short)0x6A80);
        Util.arrayCopyNonAtomic((photoBank==0?photo0:photo1),offset,apdu.getBuffer(),(short)0,count);
        apdu.setOutgoingAndSend((short)0,count);
    }
    private void chunkPhoto(short length) {
        if(upload[0]!=1) ISOException.throwIt((short)0x6982);
        if(length<3||number((short)0)!=upload[2]||(short)(upload[2]+length-2)>upload[1]) ISOException.throwIt((short)0x6A80);
        Util.arrayCopyNonAtomic(incoming,(short)2,(photoBank==0?photo1:photo0),upload[2],(short)(length-2)); upload[2]+=(short)(length-2);
    }
    private void commitPhoto(short length) {
        if(upload[0]!=1) ISOException.throwIt((short)0x6982);
        if(length!=16||upload[1]!=upload[2]) ISOException.throwIt((short)0x6985);
        checkUploadId();
        JCSystem.beginTransaction();
        try { photoBank=(byte)(1-photoBank); photoLength=upload[1]; receipt((byte)2,uploadId); JCSystem.commitTransaction(); }
        catch(RuntimeException e) { if(JCSystem.getTransactionDepth()!=0) JCSystem.abortTransaction(); throw e; }
        finally { upload[0]=0; pin.reset(); }
    }
    private void updateProfile(short length) {
        if(length<25) ISOException.throwIt((short)0x6700);
        short nameLength=(short)(incoming[18]&255),at=(short)(19+nameLength);
        if(nameLength<1||nameLength>120||(short)(at+5)!=length) ISOException.throwIt((short)0x6A80);
        utf8((short)19,nameLength); date(at);
        byte[] next=(profileBank==0?profile1:profile0);
        short code=(short)(profile[2]&255),out=(short)(code+3);
        Util.arrayCopyNonAtomic(profile,(short)0,next,(short)0,out);
        out=stage(next,(byte)2,(short)19,nameLength,out); out=stage(next,(byte)3,at,(short)4,out); out=stage(next,(byte)4,(short)(at+4),(short)1,out);
        JCSystem.beginTransaction();
        try { profileBank=(byte)(1-profileBank); profile=next; profileLength=out; receipt((byte)1,incoming); JCSystem.commitTransaction(); }
        catch(RuntimeException e) { if(JCSystem.getTransactionDepth()!=0) JCSystem.abortTransaction(); throw e; }
    }
    private void checkUploadId() { for(short i=0;i<16;i++) if(incoming[i]!=uploadId[i]) ISOException.throwIt((short)0x6985); }
    private void checkNewPin() { for(short i=18;i<24;i++) if(incoming[i]<'0'||incoming[i]>'9') ISOException.throwIt((short)0x6A80); }
    private void updatePin(short length) {
        if(length!=24) ISOException.throwIt((short)0x6700);
        checkNewPin();
        JCSystem.beginTransaction();
        try { pin.update(incoming,(short)18,(byte)6); receipt((byte)3,incoming); JCSystem.commitTransaction(); }
        catch(RuntimeException e) { if(JCSystem.getTransactionDepth()!=0) JCSystem.abortTransaction(); throw e; }
    }
    private void beginPhoto(short length) {
        if(length!=20||number((short)18)<1||number((short)18)>2048) ISOException.throwIt((short)0x6A80);
        Util.arrayCopyNonAtomic(incoming,(short)0,uploadId,(short)0,(short)16); upload[1]=number((short)18); upload[2]=0; upload[0]=1;
    }
    private short stage(byte[] target,byte tag,short from,short length,short at) {
        target[at++]=tag; target[at++]=0; target[at++]=(byte)length;
        Util.arrayCopyNonAtomic(incoming,from,target,at,length); return (short)(at+length);
    }
    private short field(byte tag,short from,short length,short at) {
        profile[at++]=tag; profile[at++]=0; profile[at++]=(byte)length;
        Util.arrayCopy(incoming,from,profile,at,length); return (short)(at+length);
    }
    private void utf8(short offset,short length) {
        short end=(short)(offset+length),at=offset;
        while(at<end) {
            short first=(short)(incoming[at++]&0xFF),count=0,low=0x80,high=0xBF;
            if(first>=0x20&&first<=0x7E) continue;
            if(first>=0xC2&&first<=0xDF) count=1;
            else if(first>=0xE0&&first<=0xEF) { count=2; if(first==0xE0) low=0xA0; if(first==0xED) high=0x9F; }
            else if(first>=0xF0&&first<=0xF4) { count=3; if(first==0xF0) low=0x90; if(first==0xF4) high=0x8F; }
            else ISOException.throwIt((short)0x6A80);
            if((short)(at+count)>end) ISOException.throwIt((short)0x6A80);
            for(short i=0;i<count;i++) { short next=(short)(incoming[at++]&0xFF); if(next<(i==0?low:0x80)||next>(i==0?high:0xBF)) ISOException.throwIt((short)0x6A80); }
        }
    }
}
