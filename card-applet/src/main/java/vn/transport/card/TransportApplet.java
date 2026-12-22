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
    private final byte[] walletBalance,walletReceipt,walletStaging,moneyLimits;
    private short walletCounter;
    private byte lastFinancialKind;
    private final byte[] passState,travelReceipt,travelStaging;
    private TransportApplet() {
        pin=new OwnerPIN((byte)5,(byte)6);
        passState=new byte[9]; travelReceipt=new byte[49];
        travelStaging=JCSystem.makeTransientByteArray((short)49,JCSystem.CLEAR_ON_DESELECT);
        walletBalance=new byte[4]; walletReceipt=new byte[31];
        walletStaging=JCSystem.makeTransientByteArray((short)31,JCSystem.CLEAR_ON_DESELECT);
        moneyLimits=new byte[]{0,0x4C,0x4B,0x40,0,(byte)0x98,(byte)0x96,(byte)0x80};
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
        catch(ISOException e) { if((apdu.getBuffer()[1]>=0x50&&apdu.getBuffer()[1]<=0x56)||apdu.getBuffer()[1]==0x61||apdu.getBuffer()[1]==0x64||apdu.getBuffer()[1]==0x65) { pin.reset(); upload[0]=0; } throw e; }
        catch(RuntimeException e) { pin.reset(); ISOException.throwIt((short)0x6F00); }
        finally { Util.arrayFillNonAtomic(incoming,(short)0,(short)incoming.length,(byte)0); }
    }
    private void dispatch(APDU apdu) {
        if(selectingApplet()) { pin.reset(); return; }
        byte[] b=apdu.getBuffer();
        if(b[0]!=(byte)0x80) ISOException.throwIt(ISO7816.SW_CLA_NOT_SUPPORTED);
        byte ins=b[1];
        if((ins<0x60||ins>0x69)&&ins!=0x10&&ins!=0x11&&ins!=0x12&&ins!=0x20&&ins!=0x30&&ins!=0x40&&ins!=0x13&&ins!=0x14&&(ins<0x50||ins>0x56)) ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        if(ins>=0x67&&ins<=0x69) { pin.reset(); upload[0]=0; }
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
        if(ins>=0x67&&ins<=0x69) { station(apdu,ins,length); return; }
        if(ins>=0x63&&ins<=0x66) { travel(apdu,ins,length); return; }
        if(ins>=0x60&&ins<=0x62) { wallet(apdu,ins,length); return; }
        if(ins==0x40) { initialize(length); return; }
        if(ins>=0x50&&ins<=0x56) { maintenance(apdu,ins,length); return; }
        if(ins==0x20) { if(!initialized) ISOException.throwIt((short)0x6985); verify(length); return; }
        if(length!=0) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        if(ins==0x11) { pin.reset(); upload[0]=0; return; }
        if(ins==0x10) {
            b[0]=2; b[1]=!initialized?(byte)0:pin.getTriesRemaining()==0?(byte)2:(byte)1;
            b[2]=pin.getTriesRemaining(); b[3]=31;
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
    private void wallet(APDU apdu,byte ins,short length) {
        try {
            if(!initialized) ISOException.throwIt((short)0x6985);
            authorized();
            if(ins==0x61) { topUp(apdu,length); return; }
            if(length!=0) ISOException.throwIt((short)0x6700);
            byte[] b=apdu.getBuffer();
            if(ins==0x60) {
                putShort(b,(short)0,walletCounter);
                Util.arrayCopyNonAtomic(walletBalance,(short)0,b,(short)2,(short)4);
                apdu.setOutgoingAndSend((short)0,(short)6);
            } else {
                if(lastFinancialKind!=1) ISOException.throwIt((short)0x6A88);
                sendWalletReceipt(apdu);
            }
        } finally { if(ins==0x61) { pin.reset(); upload[0]=0; } }
    }
    private boolean equalBytes(byte[] a,short from,byte[] b,short to,short count) {
        for(short i=0;i<count;i++) if(a[(short)(from+i)]!=b[(short)(to+i)]) return false;
        return true;
    }
    private boolean above(byte[] a,short from,byte[] b,short to) {
        for(short i=0;i<4;i++) {
            short left=(short)(a[(short)(from+i)]&255),right=(short)(b[(short)(to+i)]&255);
            if(left!=right) return left>right;
        }
        return false;
    }
    private void sendWalletReceipt(APDU apdu) {
        Util.arrayCopyNonAtomic(walletReceipt,(short)0,apdu.getBuffer(),(short)0,(short)31);
        apdu.setOutgoingAndSend((short)0,(short)31);
    }
    private void topUp(APDU apdu,short length) {
        if(length!=22) ISOException.throwIt((short)0x6700);
        if(sameFinancialId()) {
            if(lastFinancialKind!=1) ISOException.throwIt((short)0x6985);
            if(number((short)16)!=(short)(walletCounter-1)||!equalBytes(incoming,(short)18,walletReceipt,(short)18,(short)4)) ISOException.throwIt((short)0x6985);
            sendWalletReceipt(apdu); return;
        }
        boolean idNonzero=false,amountNonzero=false;
        for(short i=0;i<16;i++) if(incoming[i]!=0) idNonzero=true;
        for(short i=18;i<22;i++) if(incoming[i]!=0) amountNonzero=true;
        if(!idNonzero||!amountNonzero||above(incoming,(short)18,moneyLimits,(short)0)) ISOException.throwIt((short)0x6A80);
        if(walletCounter==32767||number((short)16)!=walletCounter) ISOException.throwIt((short)0x6985);
        Util.arrayCopyNonAtomic(incoming,(short)0,walletStaging,(short)0,(short)22);
        putShort(walletStaging,(short)16,(short)(walletCounter+1));
        Util.arrayCopyNonAtomic(walletBalance,(short)0,walletStaging,(short)22,(short)4);
        short carry=0;
        for(short i=3;i>=0;i--) {
            short sum=(short)((walletBalance[i]&255)+(incoming[(short)(18+i)]&255)+carry);
            walletStaging[(short)(26+i)]=(byte)sum; carry=(short)(sum>>8);
        }
        walletStaging[30]=above(walletStaging,(short)26,moneyLimits,(short)4)?(byte)2:(byte)1;
        if(walletStaging[30]==2) Util.arrayCopyNonAtomic(walletBalance,(short)0,walletStaging,(short)26,(short)4);
        JCSystem.beginTransaction();
        try {
            Util.arrayCopy(walletStaging,(short)0,walletReceipt,(short)0,(short)31);
            Util.arrayCopy(walletStaging,(short)26,walletBalance,(short)0,(short)4);
            walletCounter++; lastFinancialKind=1; JCSystem.commitTransaction();
        } catch(RuntimeException e) { if(JCSystem.getTransactionDepth()!=0) JCSystem.abortTransaction(); throw e; }
        sendWalletReceipt(apdu);
    }
    private boolean sameFinancialId() {
        return lastFinancialKind!=0&&equalBytes(incoming,(short)0,lastFinancialKind==1?walletReceipt:travelReceipt,(short)0,(short)16);
    }
    private void sendTravelReceipt(APDU apdu) {
        Util.arrayCopyNonAtomic(travelReceipt,(short)0,apdu.getBuffer(),(short)0,(short)49);
        apdu.setOutgoingAndSend((short)0,(short)49);
    }
    /** Public travel-only operations. Never authorize profile, top-up or renewal. */
    private void station(APDU apdu,byte ins,short length) {
        if(!initialized) ISOException.throwIt((short)0x6985);
        if(pin.getTriesRemaining()==0) ISOException.throwIt((short)0x6983);
        if(ins==0x68) { travelWrite(apdu,(byte)0x64,length); return; }
        if(length!=0) ISOException.throwIt((short)0x6700);
        if(ins==0x67) {
            byte[] b=apdu.getBuffer();
            putShort(b,(short)0,walletCounter);
            Util.arrayCopyNonAtomic(walletBalance,(short)0,b,(short)2,(short)4);
            Util.arrayCopyNonAtomic(passState,(short)0,b,(short)6,(short)9);
            apdu.setOutgoingAndSend((short)0,(short)15);
        } else {
            if(lastFinancialKind!=2) ISOException.throwIt((short)0x6A88);
            sendTravelReceipt(apdu);
        }
    }
    private void travel(APDU apdu,byte ins,short length) {
        try {
            if(!initialized) ISOException.throwIt((short)0x6985);
            authorized();
            if(ins==0x64||ins==0x65) { travelWrite(apdu,ins,length); return; }
            if(length!=0) ISOException.throwIt((short)0x6700);
            if(ins==0x63) {
                Util.arrayCopyNonAtomic(passState,(short)0,apdu.getBuffer(),(short)0,(short)9);
                apdu.setOutgoingAndSend((short)0,(short)9);
            } else {
                if(lastFinancialKind!=2&&lastFinancialKind!=3) ISOException.throwIt((short)0x6A88);
                sendTravelReceipt(apdu);
            }
        } finally { if(ins==0x64||ins==0x65) { pin.reset(); upload[0]=0; } }
    }
    private short monthDays(short year,short month) {
        if(month==2) return (short)(year%4==0?29:28);
        return (short)((month==4||month==6||month==9||month==11)?30:31);
    }
    private void travelDate(short at) {
        short year=number(at),month=(short)(incoming[(short)(at+2)]&255),day=(short)(incoming[(short)(at+3)]&255);
        if(year<2000||year>2099||month<1||month>12||day<1||day>monthDays(year,month)) ISOException.throwIt((short)0x6A80);
    }
    private void extendEnd(short days) {
        short year=(short)(((short)(travelStaging[45]&255)<<8)|(short)(travelStaging[46]&255));
        short month=(short)(travelStaging[47]&255),day=(short)(travelStaging[48]&255);
        for(short i=0;i<days;i++) {
            day++;
            if(day>monthDays(year,month)) { day=1; month++; }
            if(month>12) { month=1; year++; }
        }
        if(year>2099) ISOException.throwIt((short)0x6A80);
        putShort(travelStaging,(short)45,year); travelStaging[47]=(byte)month; travelStaging[48]=(byte)day;
    }
    private byte passReason() {
        if(passState[0]==0) return 2;
        if(passState[0]!=3&&passState[0]!=incoming[18]) return 4;
        if(above(passState,(short)1,incoming,(short)20)) return 5;
        if(above(incoming,(short)20,passState,(short)5)) return 3;
        return 0;
    }
    private byte priority() {
        short at=0;
        while(at<profileLength) {
            short size=(short)(profile[(short)(at+2)]&255);
            if(profile[at]==4) return profile[(short)(at+3)];
            at=(short)(at+3+size);
        }
        ISOException.throwIt((short)0x6985); return 0;
    }
    private void fare() {
        short amount=(short)(incoming[18]==1?8000:15000);
        byte category=priority();
        if(category==3) amount=0;
        else if(category==1||category==2) amount=(short)(amount/2);
        putShort(travelStaging,(short)28,amount);
        if(above(travelStaging,(short)26,walletBalance,(short)0)) { travelStaging[38]=2; travelStaging[39]=1; return; }
        short borrow=0;
        for(short i=3;i>=0;i--) {
            short difference=(short)((walletBalance[i]&255)-(travelStaging[(short)(26+i)]&255)-borrow);
            travelStaging[(short)(34+i)]=(byte)difference; borrow=(short)(difference<0?1:0);
        }
    }
    private void travelWrite(APDU apdu,byte ins,short length) {
        boolean renewal=ins==0x65;
        if(length!=(renewal?23:25)) ISOException.throwIt((short)0x6700);
        byte kind=(byte)(renewal?3:2);
        if(sameFinancialId()) {
            boolean matches=lastFinancialKind==kind&&number((short)16)==(short)(walletCounter-1)&&incoming[18]==travelReceipt[19];
            if(renewal) matches=matches&&equalBytes(incoming,(short)19,travelReceipt,(short)21,(short)4);
            else matches=matches&&incoming[19]==travelReceipt[20]&&incoming[24]==travelReceipt[25]&&equalBytes(incoming,(short)20,travelReceipt,(short)21,(short)4);
            if(!matches) ISOException.throwIt((short)0x6985);
            sendTravelReceipt(apdu); return;
        }
        boolean nonzero=false;
        for(short i=0;i<16;i++) if(incoming[i]!=0) nonzero=true;
        if(!nonzero||incoming[18]<1||incoming[18]>(renewal?3:2)) ISOException.throwIt((short)0x6A80);
        if(!renewal&&(incoming[19]<1||incoming[19]>3||incoming[24]<0||incoming[24]>1)) ISOException.throwIt((short)0x6A80);
        travelDate((short)(renewal?19:20));
        if(walletCounter==32767||number((short)16)!=walletCounter) ISOException.throwIt((short)0x6985);
        Util.arrayFillNonAtomic(travelStaging,(short)0,(short)49,(byte)0);
        Util.arrayCopyNonAtomic(incoming,(short)0,travelStaging,(short)0,(short)16);
        putShort(travelStaging,(short)16,(short)(walletCounter+1)); travelStaging[18]=kind; travelStaging[19]=incoming[18];
        travelStaging[20]=renewal?(byte)0:incoming[19]; travelStaging[25]=renewal?(byte)0:incoming[24];
        Util.arrayCopyNonAtomic(incoming,(short)(renewal?19:20),travelStaging,(short)21,(short)4);
        Util.arrayCopyNonAtomic(walletBalance,(short)0,travelStaging,(short)30,(short)4);
        Util.arrayCopyNonAtomic(walletBalance,(short)0,travelStaging,(short)34,(short)4);
        Util.arrayCopyNonAtomic(passState,(short)0,travelStaging,(short)40,(short)9); travelStaging[38]=1;
        if(renewal) {
            boolean active=passState[0]!=0&&!above(incoming,(short)19,passState,(short)5);
            if(active&&passState[0]!=incoming[18]) { travelStaging[38]=2; travelStaging[39]=6; }
            else {
                if(!active) {
                    travelStaging[40]=incoming[18];
                    Util.arrayCopyNonAtomic(incoming,(short)19,travelStaging,(short)41,(short)4);
                    Util.arrayCopyNonAtomic(incoming,(short)19,travelStaging,(short)45,(short)4);
                }
                extendEnd((short)(active?30:29));
            }
        } else {
            byte reason=passReason();
            if(reason!=0) {
                if(incoming[24]==0) { travelStaging[38]=2; travelStaging[39]=reason; }
                else fare();
            }
        }
        JCSystem.beginTransaction();
        try {
            Util.arrayCopy(travelStaging,(short)0,travelReceipt,(short)0,(short)49);
            Util.arrayCopy(travelStaging,(short)34,walletBalance,(short)0,(short)4);
            Util.arrayCopy(travelStaging,(short)40,passState,(short)0,(short)9);
            walletCounter++; lastFinancialKind=kind; JCSystem.commitTransaction();
        } catch(RuntimeException e) { if(JCSystem.getTransactionDepth()!=0) JCSystem.abortTransaction(); throw e; }
        sendTravelReceipt(apdu);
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
