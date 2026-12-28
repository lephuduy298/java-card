package vn.transport.card;
import javacard.framework.*;
import javacard.security.*;
import javacardx.crypto.Cipher;

/** Protocol 2 with separately authenticated counter credit operations. */
public final class TransportApplet extends Applet {
    private final OwnerPIN pin;
    private CardKeyStore storageKeys;
    private EncryptedRecordStore records;
    private CardFinancialStore finances;
    private boolean financialLoaded;
    private final byte[] profileSet=new byte[16],photoSet=new byte[16],photoManifest0=new byte[96],photoManifest1=new byte[96];
    private short profileGeneration,photoGeneration;
    private void prepareStorageKeys(){
        prepareCreditCrypto();
        try{if(storageKeys==null)storageKeys=new CardKeyStore(incoming,creditMacWork,identity,creditCipher,creditRandom);storageKeys.prepare();if(records==null)records=new EncryptedRecordStore(storageKeys);if(finances==null)finances=new CardFinancialStore(records);}
        catch(CryptoException failure){ISOException.throwIt((short)0x6A81);}
        catch(SystemException failure){ISOException.throwIt((short)0x6A84);}
    }
    private final byte[] incoming,identity,lastOperation;
    private final byte[] profile0,profile1,photo0,photo1;
    private byte profileBank,photoBank,lastKind;
    private short revision,photoLength;
    private final short[] upload;
    private final byte[] uploadId;
    private short profileLength;
    private boolean initialized;
    private boolean pinUnlockPending;
    private final byte[] walletBalance,walletStaging,moneyLimits;
    private short walletCounter;
    private byte lastFinancialKind;
    private final byte[] passState,travelStaging;
    private final byte[] bookingsCache,bookingsStaging;
    private final short[] bookingWork;
    private final byte[] requestedStartStaging;
    private final byte[] pricingStaging;
    private boolean lastFinancialPriced;
    private byte bookingCount;
    private boolean bookingsActive,lastFinancialScheduled;
    private AESKey creditKey;
    private RSAPublicKey issuerKey;
    private Cipher creditCipher,provisionCipher;
    private RandomData creditRandom;
    private MessageDigest creditDigest;
    private boolean creditPortableOaep;
    private final byte[] creditChallenge,creditEnvelope,creditBinding;
    private byte[] creditWork,creditMacWork;
    private final byte[] issuerExponent;
    private boolean creditEnrolled,lastCreditAuthorized;
    private byte creditCryptoStep;
    private short creditCryptoReason;
    private final byte[] maintenanceAuth,maintenanceProof,maintenanceNonce;
    private final short[] maintenanceState;
    private final byte[] maintenanceDomain;
    private boolean pinChangeRequired;
    private final byte[] counterTravelStaging;
    private short counterTravelStagingLength;
    private boolean lastCounterTravel;
    private TransportApplet() {
        pin=new OwnerPIN((byte)5,(byte)6);
        maintenanceAuth=JCSystem.makeTransientByteArray((short)106,JCSystem.CLEAR_ON_DESELECT);
        maintenanceProof=JCSystem.makeTransientByteArray((short)127,JCSystem.CLEAR_ON_DESELECT);
        maintenanceNonce=JCSystem.makeTransientByteArray((short)17,JCSystem.CLEAR_ON_DESELECT);
        maintenanceState=JCSystem.makeTransientShortArray((short)3,JCSystem.CLEAR_ON_DESELECT);
        maintenanceDomain=JCSystem.makeTransientByteArray((short)8,JCSystem.CLEAR_ON_DESELECT);
        counterTravelStaging=JCSystem.makeTransientByteArray((short)173,JCSystem.CLEAR_ON_DESELECT);
        creditChallenge=JCSystem.makeTransientByteArray((short)18,JCSystem.CLEAR_ON_DESELECT);
        creditEnvelope=new byte[256];creditBinding=new byte[32];issuerExponent=new byte[]{1,0,1};
        passState=JCSystem.makeTransientByteArray((short)9,JCSystem.CLEAR_ON_DESELECT);
        travelStaging=JCSystem.makeTransientByteArray((short)49,JCSystem.CLEAR_ON_DESELECT);
        // Financial processing and maintenance proof construction are separate handler phases.
        // Reuse the proof workspace only while no maintenance proof is live.
        bookingsCache=maintenanceProof;
        bookingsStaging=JCSystem.makeTransientByteArray((short)72,JCSystem.CLEAR_ON_DESELECT);
        bookingWork=JCSystem.makeTransientShortArray((short)2,JCSystem.CLEAR_ON_DESELECT);
        requestedStartStaging=JCSystem.makeTransientByteArray((short)4,JCSystem.CLEAR_ON_DESELECT);
        pricingStaging=JCSystem.makeTransientByteArray((short)13,JCSystem.CLEAR_ON_DESELECT);
        walletBalance=JCSystem.makeTransientByteArray((short)4,JCSystem.CLEAR_ON_DESELECT);
        walletStaging=JCSystem.makeTransientByteArray((short)31,JCSystem.CLEAR_ON_DESELECT);
        moneyLimits=new byte[]{0,0x4C,0x4B,0x40,0,(byte)0x98,(byte)0x96,(byte)0x80};
        incoming=JCSystem.makeTransientByteArray((short)255,JCSystem.CLEAR_ON_DESELECT);
        profile0=new byte[256];profile1=new byte[256];
        photo0=new byte[3072];photo1=new byte[3072];
        identity=new byte[32]; lastOperation=new byte[16];
        upload=JCSystem.makeTransientShortArray((short)3,JCSystem.CLEAR_ON_DESELECT);
        uploadId=JCSystem.makeTransientByteArray((short)16,JCSystem.CLEAR_ON_DESELECT); register();
    }
    public static void install(byte[] data,short offset,byte length) { new TransportApplet(); }
    /** Optional crypto providers must not prevent registration or SELECT of a blank card. */
    private void prepareCreditCrypto(){
        try{
            creditCryptoStep=1;
            if(creditWork==null)creditWork=JCSystem.makeTransientByteArray((short)128,JCSystem.CLEAR_ON_DESELECT);
            creditCryptoStep=2;
            if(creditMacWork==null)creditMacWork=JCSystem.makeTransientByteArray((short)48,JCSystem.CLEAR_ON_DESELECT);
            creditCryptoStep=3;
            if(creditKey==null)creditKey=(AESKey)KeyBuilder.buildKey(KeyBuilder.TYPE_AES,KeyBuilder.LENGTH_AES_128,false);
            creditCryptoStep=4;
            if(issuerKey==null)issuerKey=(RSAPublicKey)KeyBuilder.buildKey(KeyBuilder.TYPE_RSA_PUBLIC,KeyBuilder.LENGTH_RSA_2048,false);
            creditCryptoStep=5;
            if(creditCipher==null)creditCipher=Cipher.getInstance(Cipher.ALG_AES_BLOCK_128_ECB_NOPAD,false);
            creditCryptoStep=6;
            if(provisionCipher==null){
                try{provisionCipher=Cipher.getInstance(Cipher.ALG_RSA_PKCS1_OAEP,false);}
                catch(CryptoException unavailable){
                    if(unavailable.getReason()!=CryptoException.NO_SUCH_ALGORITHM)throw unavailable;
                    // Keep RSAES-OAEP on runtimes exposing only the RSA encryption primitive.
                    provisionCipher=Cipher.getInstance(Cipher.ALG_RSA_NOPAD,false);creditPortableOaep=true;
                }
            }
            if(creditPortableOaep){
                creditCryptoStep=8;
                if(creditDigest==null)creditDigest=MessageDigest.getInstance(MessageDigest.ALG_SHA,false);
            }
            creditCryptoStep=7;
            if(creditRandom==null)creditRandom=RandomData.getInstance(RandomData.ALG_SECURE_RANDOM);
            creditCryptoStep=0;creditCryptoReason=0;
        }catch(CryptoException e){creditCryptoReason=e.getReason();ISOException.throwIt((short)0x6A81);}
        catch(SystemException e){creditCryptoReason=e.getReason();ISOException.throwIt((short)0x6A84);}
    }
    public boolean select() { if(storageKeys!=null){storageKeys.clear();storageKeys.discardInactive();}clearMaintenance();pin.reset(); upload[0]=0;creditChallenge[16]=0;creditChallenge[17]=0; return true; }
    public void deselect() { if(storageKeys!=null)storageKeys.clear();clearMaintenance();pin.reset(); upload[0]=0;creditChallenge[16]=0;creditChallenge[17]=0; }
    public void process(APDU apdu) {
        try { dispatch(apdu); }
        catch(ISOException e) { if(storageKeys!=null&&e.getReason()==(short)0x6984){storageKeys.clear();pin.reset();}clearMaintenance();byte ins=instruction(apdu.getBuffer()[1]);if((ins>=0x50&&ins<=0x56)||ins==0x61||ins==0x64||ins==0x65||ins==0x7B||ins==0x7C||ins==0x7F) { pin.reset(); upload[0]=0; } throw e; }
        catch(RuntimeException e) { clearMaintenance();pin.reset(); ISOException.throwIt((short)0x6F00); }
        finally { if(storageKeys!=null){if(!storageKeys.unlocked())pin.reset();if(!pin.isValidated())storageKeys.clear();storageKeys.discardInactive();}wipeFinancial();Util.arrayFillNonAtomic(incoming,(short)0,(short)incoming.length,(byte)0); }
    }
    private byte instruction(byte ins) { return ins>=0x70&&ins<=0x79?(byte)(ins-0x10):ins; }
    private void wipeFinancial(){
        bookingCount=0;bookingsActive=false;lastFinancialKind=0;lastFinancialScheduled=false;lastFinancialPriced=false;lastCreditAuthorized=false;lastCounterTravel=false;
        financialLoaded=false;Util.arrayFillNonAtomic(walletBalance,(short)0,(short)4,(byte)0);Util.arrayFillNonAtomic(passState,(short)0,(short)9,(byte)0);Util.arrayFillNonAtomic(bookingsCache,(short)0,(short)bookingsCache.length,(byte)0);
        Util.arrayFillNonAtomic(walletStaging,(short)0,(short)31,(byte)0);Util.arrayFillNonAtomic(travelStaging,(short)0,(short)49,(byte)0);Util.arrayFillNonAtomic(bookingsStaging,(short)0,(short)72,(byte)0);Util.arrayFillNonAtomic(requestedStartStaging,(short)0,(short)4,(byte)0);Util.arrayFillNonAtomic(pricingStaging,(short)0,(short)13,(byte)0);
        Util.arrayFillNonAtomic(counterTravelStaging,(short)0,(short)173,(byte)0);
    }
    private void loadFinancial(){
        if(financialLoaded)return;finances.verify((byte)3);
        short counter=(short)(((short)(finances.value((byte)3,(short)0)&255)<<8)|(short)(finances.value((byte)3,(short)1)&255));if(counter!=walletCounter)ISOException.throwIt((short)0x6984);
        finances.copy((byte)3,(short)2,walletBalance,(short)0,(short)4);finances.copy((byte)3,(short)6,passState,(short)0,(short)9);finances.copy((byte)3,(short)15,bookingsCache,(short)0,(short)72);
        bookingCount=finances.value((byte)3,(short)87);bookingsActive=finances.value((byte)3,(short)88)!=0;lastFinancialKind=finances.value((byte)3,(short)89);lastFinancialScheduled=finances.value((byte)3,(short)90)!=0;lastFinancialPriced=finances.value((byte)3,(short)91)!=0;lastCreditAuthorized=finances.value((byte)3,(short)92)!=0;lastCounterTravel=finances.value((byte)3,(short)93)!=0;
        if(bookingCount<0||bookingCount>8||lastFinancialKind<0||lastFinancialKind>3)ISOException.throwIt((short)0x6984);financialLoaded=true;
    }
    private void stageFinancial(APDU apdu,byte kind,boolean scheduled,boolean counter){
        byte[] b=apdu.getBuffer();Util.arrayFillNonAtomic(b,(short)0,(short)96,(byte)0);putShort(b,(short)0,(short)(walletCounter+1));
        Util.arrayCopyNonAtomic(kind==1?walletStaging:travelStaging,kind==1?(short)26:(short)34,b,(short)2,(short)4);
        Util.arrayCopyNonAtomic(kind==1?passState:travelStaging,kind==1?(short)0:(short)40,b,(short)6,(short)9);
        Util.arrayCopyNonAtomic(scheduled?bookingsStaging:bookingsCache,(short)0,b,(short)15,(short)72);b[87]=scheduled?(byte)bookingWork[0]:bookingCount;b[88]=scheduled||bookingsActive?(byte)1:(byte)0;b[89]=kind;b[90]=scheduled?(byte)1:(byte)0;b[91]=scheduled&&bookingWork[1]!=0?(byte)1:(byte)0;b[92]=kind==1?(creditChallenge[17]==1?(byte)1:(byte)0):(lastCreditAuthorized?(byte)1:(byte)0);b[93]=kind==1?(lastCounterTravel?(byte)1:(byte)0):(counter?(byte)1:(byte)0);
        finances.stage((byte)3,kind==1?walletStaging:travelStaging,(short)0,b);
    }
    private void stageTravelReceipt(APDU apdu,boolean scheduled){
        byte[] b=apdu.getBuffer();Util.arrayFillNonAtomic(b,(short)0,(short)144,(byte)0);Util.arrayCopyNonAtomic(travelStaging,(short)0,b,(short)0,(short)49);
        if(scheduled){b[49]=(byte)bookingWork[0];Util.arrayCopyNonAtomic(bookingsStaging,(short)0,b,(short)50,(short)72);Util.arrayCopyNonAtomic(requestedStartStaging,(short)0,b,(short)122,(short)4);Util.arrayCopyNonAtomic(pricingStaging,(short)0,b,(short)126,(short)13);b[139]=bookingWork[1]!=0?(byte)1:(byte)0;b[140]=1;}
        finances.stage((byte)5,travelStaging,(short)0,b);
    }
    private void stageMaintenanceReceipt(APDU apdu){if(maintenanceState[0]!=0){Util.arrayCopyNonAtomic(maintenanceProof,(short)0,apdu.getBuffer(),(short)0,(short)127);finances.stage((byte)7,maintenanceAuth,(short)22,apdu.getBuffer());}}
    private void dispatch(APDU apdu) {
        finishPinUnlock();
        if(selectingApplet()) { clearMaintenance();pin.reset();creditChallenge[16]=0;creditChallenge[17]=0; return; }
        byte[] b=apdu.getBuffer();
        if(b[0]!=(byte)0x80) ISOException.throwIt(ISO7816.SW_CLA_NOT_SUPPORTED);
        byte ins=instruction(b[1]);
        boolean secureMaintenance=ins>=(byte)0x86&&ins<=(byte)0x90;
        if(!secureMaintenance)clearMaintenance();
        boolean creditInstruction=ins==(byte)0x80||ins==(byte)0x81||ins==(byte)0x82||ins==(byte)0x83||ins==(byte)0x84||ins==(byte)0x85;
        if(!secureMaintenance&&!creditInstruction&&(ins<0x60||ins>0x69)&&(ins<0x7A||ins>0x7F)&&ins!=0x10&&ins!=0x11&&ins!=0x12&&ins!=0x20&&ins!=0x21&&ins!=0x22&&ins!=0x23&&ins!=0x30&&ins!=0x40&&ins!=0x13&&ins!=0x14&&ins!=0x15&&ins!=0x16&&ins!=0x17&&ins!=0x18&&ins!=0x19&&ins!=0x1A&&ins!=0x1B&&ins!=0x1C&&ins!=0x1D&&(ins<0x50||ins>0x56)) ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        if(ins==0x7D||ins==0x7E) { pin.reset(); upload[0]=0; }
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
        if(secureMaintenance){pin.reset();upload[0]=0;creditChallenge[16]=0;creditChallenge[17]=0;try{counterMaintenance(apdu,ins,length);}catch(RuntimeException e){clearMaintenance();throw e;}return;}
        if(creditInstruction){pin.reset();upload[0]=0;counterCredit(apdu,ins,length);return;}
        if(pinChangeRequired&&(ins==0x30||ins==0x50||(ins>=0x52&&ins<=0x55)||(ins>=0x60&&ins<=0x69)||(ins>=0x7A&&ins<=0x7F)))ISOException.throwIt((short)0x6985);
        if(ins>=0x7A&&ins<=0x7F) { scheduledTravel(apdu,ins,length); return; }
        if(ins>=0x67&&ins<=0x69) { station(apdu,ins,length); return; }
        if(ins>=0x63&&ins<=0x66) { travel(apdu,ins,length); return; }
        if(ins>=0x60&&ins<=0x62) { wallet(apdu,ins,length); return; }
        if(ins==0x1D) { accountProof(apdu,length); return; }
        if(ins==0x40) { initialize(apdu,length); return; }
        if(ins>=0x50&&ins<=0x56) { maintenance(apdu,ins,length); return; }
        if(ins==0x20) { if(!initialized) ISOException.throwIt((short)0x6985); verify(length);try{storageKeys.openPin(b);}catch(RuntimeException failure){pin.reset();throw failure;}return; }
        if(length!=0) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        if(ins==0x21){b[0]=1;b[1]=1;b[2]=initialized?(byte)1:(byte)0;b[3]=initialized?(byte)1:(byte)0;b[4]=7;apdu.setOutgoingAndSend((short)0,(short)5);return;}
        if(ins==0x23){b[0]=1;b[1]=1;apdu.setOutgoingAndSend((short)0,(short)2);return;}
        if(ins==0x22){b[0]=1;b[1]=1;apdu.setOutgoingAndSend((short)0,(short)2);return;}
        if(ins==0x11) { pin.reset(); upload[0]=0;creditChallenge[16]=0;creditChallenge[17]=0; return; }
        if(ins==0x1C) { b[0]=1;b[1]=1;apdu.setOutgoingAndSend((short)0,(short)2);return; }
        if(ins==0x15) { b[0]=3;apdu.setOutgoingAndSend((short)0,(short)1);return; }
        if(ins==0x17) {b[0]=1;b[1]=creditEnrolled?(byte)1:(byte)0;apdu.setOutgoingAndSend((short)0,(short)2);return;}
        if(ins==0x19||ins==0x1B){b[0]=1;b[1]=creditEnrolled?(byte)1:(byte)0;apdu.setOutgoingAndSend((short)0,(short)2);return;}
        if(ins==0x1A){sendCounterTravelProof(apdu);return;}
        if(ins==0x18){
            try{prepareCreditCrypto();}catch(ISOException e){if(e.getReason()!=(short)0x6A81&&e.getReason()!=(short)0x6A84)throw e;}
            b[0]=1;b[1]=creditCryptoStep;putShort(b,(short)2,creditCryptoReason);b[4]=creditPortableOaep?(byte)1:(byte)0;apdu.setOutgoingAndSend((short)0,(short)5);return;
        }
        if(ins==0x10) {
            b[0]=2; b[1]=!initialized?(byte)0:pin.getTriesRemaining()==0?(byte)2:(byte)1;
            b[2]=pin.getTriesRemaining(); b[3]=(byte)255;
            apdu.setOutgoingAndSend((short)0,(short)4); return;
        }
        if(!initialized) ISOException.throwIt((short)0x6985);
        if(ins==0x16) { if(pin.getTriesRemaining()==0)ISOException.throwIt((short)0x6983);b[0]=priority();apdu.setOutgoingAndSend((short)0,(short)1);return; }
        if(ins==0x13) { putShort(b,(short)0,revision); putShort(b,(short)2,photoLength); putShort(b,(short)4,(short)2048); apdu.setOutgoingAndSend((short)0,(short)6); return; }
        if(ins==0x14) { Util.arrayCopyNonAtomic(lastOperation,(short)0,b,(short)0,(short)16); b[16]=lastKind; putShort(b,(short)17,revision); apdu.setOutgoingAndSend((short)0,(short)19); return; }
        if(ins==0x12) {
            b[0]=2; Util.arrayCopyNonAtomic(identity,(short)0,b,(short)1,(short)32);
            apdu.setOutgoingAndSend((short)0,(short)33); return;
        }
        if(!pin.isValidated()) ISOException.throwIt(ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED);
        records.read(profileData(),(short)0,(byte)1,profileGeneration,profileSet,(short)0,(short)0,(short)1,profileLength,b);apdu.setOutgoingAndSend((short)0,profileLength);
    }
    private void wallet(APDU apdu,byte ins,short length) {
        try {
            if(!initialized) ISOException.throwIt((short)0x6985);
            authorized();
            loadFinancial();
            if(ins==0x61) { if(creditEnrolled)ISOException.throwIt((short)0x6982);topUp(apdu,length); return; }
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
        finances.verify((byte)4);finances.copy((byte)4,(short)0,apdu.getBuffer(),(short)0,(short)31);
        apdu.setOutgoingAndSend((short)0,(short)31);
    }
    private void topUp(APDU apdu,short length) {
        if(length!=22) ISOException.throwIt((short)0x6700);
        if(sameFinancialId()) {
            if(lastFinancialKind!=1) ISOException.throwIt((short)0x6985);
            if(number((short)16)!=(short)(walletCounter-1)||!finances.equals((byte)4,(short)18,incoming,(short)18,(short)4)) ISOException.throwIt((short)0x6985);
            sendWalletReceipt(apdu); return;
        }
        stageTopUp();
        stageFinancial(apdu,(byte)1,false,false);Util.arrayCopyNonAtomic(walletStaging,(short)0,apdu.getBuffer(),(short)0,(short)31);finances.stage((byte)4,walletStaging,(short)0,apdu.getBuffer());
        if(creditChallenge[17]==1){Util.arrayCopyNonAtomic(creditWork,(short)0,apdu.getBuffer(),(short)0,(short)80);Util.arrayCopyNonAtomic(creditWork,(short)112,apdu.getBuffer(),(short)80,(short)16);finances.stage((byte)6,walletStaging,(short)0,apdu.getBuffer());}
        JCSystem.beginTransaction();
        try {
            finances.publish((byte)3);finances.publish((byte)4);
            walletCounter++; lastFinancialKind=1; lastFinancialScheduled=false;lastFinancialPriced=false;
            lastCreditAuthorized=creditChallenge[17]==1;
            if(lastCreditAuthorized)finances.publish((byte)6);
            JCSystem.commitTransaction();
        } catch(RuntimeException e) { if(JCSystem.getTransactionDepth()!=0) JCSystem.abortTransaction(); throw e; }
        Util.arrayCopyNonAtomic(walletStaging,(short)26,walletBalance,(short)0,(short)4);
        if(creditChallenge[17]!=1)sendWalletReceipt(apdu);
    }
    private void stageTopUp(){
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
    }
    private boolean sameFinancialId() {
        return lastFinancialKind!=0&&finances.equals(lastFinancialKind==1?(byte)4:(byte)5,(short)0,incoming,(short)0,(short)16);
    }
    /** AES-CMAC subkey doubling (SP 800-38B), in creditMacWork[0..15]. */
    private void creditDouble(){
        short carry=0;
        for(short i=15;i>=0;i--){short n=(short)(creditMacWork[i]&255);creditMacWork[i]=(byte)((n<<1)|carry);carry=(short)(n>>7);}
        creditMacWork[15]^=(byte)(carry*0x87);
    }
    private void creditMac(byte[] data,short length,byte[] output,short at){
        creditMac(data,length,output,at,false);
    }
    private void creditMac(byte[] data,short length,byte[] output,short at,boolean adminData){
        Util.arrayFillNonAtomic(creditMacWork,(short)0,(short)48,(byte)0);
        creditCipher.init(creditKey,Cipher.MODE_ENCRYPT);
        creditCipher.doFinal(creditMacWork,(short)0,(short)16,creditMacWork,(short)0);creditDouble();
        short prefix=adminData?(short)8:(short)0,total=(short)(length+prefix);
        boolean complete=total>0&&total%16==0;if(!complete)creditDouble();
        short blocks=(short)((short)(total+15)/16);if(blocks==0)blocks=1;
        for(short n=0;n<blocks;n++){
            Util.arrayFillNonAtomic(creditMacWork,(short)32,(short)16,(byte)0);
            short start=(short)(n*16),count=(short)(total-start);if(count>16)count=16;
            for(short j=0;j<count;j++){short index=(short)(start+j);creditMacWork[(short)(32+j)]=index<prefix?maintenanceDomain[index]:data[(short)(index-prefix)];}
            if(n==(short)(blocks-1)){if(!complete)creditMacWork[(short)(32+count)]=(byte)0x80;for(short j=0;j<16;j++)creditMacWork[(short)(32+j)]^=creditMacWork[j];}
            for(short j=0;j<16;j++)creditMacWork[(short)(32+j)]^=creditMacWork[(short)(16+j)];
            creditCipher.doFinal(creditMacWork,(short)32,(short)16,creditMacWork,(short)16);
        }
        Util.arrayCopyNonAtomic(creditMacWork,(short)16,output,at,(short)16);
        Util.arrayFillNonAtomic(creditMacWork,(short)0,(short)48,(byte)0);
    }
    private boolean creditTag(byte[] a,short from,byte[] b,short to){short different=0;for(short i=0;i<16;i++)different|=(short)(a[(short)(from+i)]^b[(short)(to+i)]);return different==0;}
    /** MGF1-SHA1 for the fixed RSA-2048 OAEP envelope (RFC 8017 B.2.1). */
    private void creditOaepMask(byte[] oaepWork,short source,short sourceLength,short destination,short count){
        short done=0,block=0;
        while(done<count){
            Util.arrayFillNonAtomic(creditMacWork,(short)0,(short)4,(byte)0);putShort(creditMacWork,(short)2,block);
            creditDigest.reset();creditDigest.update(oaepWork,source,sourceLength);
            creditDigest.doFinal(creditMacWork,(short)0,(short)4,creditMacWork,(short)4);
            short take=(short)(count-done);if(take>20)take=20;
            for(short i=0;i<take;i++)oaepWork[(short)(destination+done+i)]^=creditMacWork[(short)(4+i)];
            done+=take;block++;
        }
    }
    /** RSAES-OAEP SHA1/MGF1-SHA1, empty label, message53, modulus256 (RFC 8017 7.1.1). */
    private void encryptCreditEnvelope(byte[] oaepWork){
        try{
            provisionCipher.init(issuerKey,Cipher.MODE_ENCRYPT);
            short size;
            if(creditPortableOaep){
                // Borrow APDU RAM only for this call; never retain the JCRE buffer reference.
                if(oaepWork.length<256)ISOException.throwIt((short)0x6A84);
                Util.arrayFillNonAtomic(oaepWork,(short)0,(short)256,(byte)0);
                creditDigest.reset();creditDigest.doFinal(creditWork,(short)0,(short)0,oaepWork,(short)21);
                oaepWork[202]=1;Util.arrayCopyNonAtomic(creditWork,(short)0,oaepWork,(short)203,(short)53);
                creditRandom.generateData(oaepWork,(short)1,(short)20);
                creditOaepMask(oaepWork,(short)1,(short)20,(short)21,(short)235);
                creditOaepMask(oaepWork,(short)21,(short)235,(short)1,(short)20);
                size=provisionCipher.doFinal(oaepWork,(short)0,(short)256,creditEnvelope,(short)0);
            }else size=provisionCipher.doFinal(creditWork,(short)0,(short)53,creditEnvelope,(short)0);
            if(size!=256)ISOException.throwIt((short)0x6F00);
        }finally{
            if(creditPortableOaep&&oaepWork.length>=256)Util.arrayFillNonAtomic(oaepWork,(short)0,(short)256,(byte)0);
            Util.arrayFillNonAtomic(creditMacWork,(short)0,(short)48,(byte)0);
        }
    }
    private void sendCreditReceipt(APDU apdu){
        if(lastFinancialKind!=1||!lastCreditAuthorized)ISOException.throwIt((short)0x6A88);
        finances.verify((byte)4);finances.verify((byte)6);byte[] b=apdu.getBuffer();finances.copy((byte)4,(short)0,b,(short)0,(short)31);finances.copy((byte)6,(short)0,b,(short)31,(short)96);apdu.setOutgoingAndSend((short)0,(short)127);
    }
    private void counterCredit(APDU apdu,byte ins,short length){
        byte[] b=apdu.getBuffer();
        if(ins==(byte)0x83){
            if(initialized||creditEnrolled)ISOException.throwIt((short)0x6985);
            if(length!=129||(incoming[0]!=0&&incoming[0]!=1))ISOException.throwIt((short)0x6700);
            if(incoming[0]==1&&creditChallenge[17]!=2)ISOException.throwIt((short)0x6985);
            Util.arrayCopyNonAtomic(incoming,(short)1,creditEnvelope,(short)(incoming[0]*128),(short)128);creditChallenge[17]=incoming[0]==0?(byte)2:(byte)3;return;
        }
        if(ins==(byte)0x84){
            if(initialized||creditEnrolled||creditChallenge[17]!=3)ISOException.throwIt((short)0x6985);
            if(length!=32)ISOException.throwIt((short)0x6700);
            prepareCreditCrypto();
            issuerKey.setModulus(creditEnvelope,(short)0,(short)256);issuerKey.setExponent(issuerExponent,(short)0,(short)3);
            creditWork[0]='T';creditWork[1]='K';creditWork[2]='E';creditWork[3]='Y';creditWork[4]=1;
            try{
                Util.arrayCopyNonAtomic(incoming,(short)0,creditWork,(short)5,(short)32);creditRandom.generateData(creditWork,(short)37,(short)16);
                encryptCreditEnvelope(b);JCSystem.beginTransaction();
                try{creditKey.setKey(creditWork,(short)37);Util.arrayCopy(incoming,(short)0,creditBinding,(short)0,(short)32);creditEnrolled=true;JCSystem.commitTransaction();}
                catch(RuntimeException e){if(JCSystem.getTransactionDepth()!=0)JCSystem.abortTransaction();throw e;}
            }
            finally{Util.arrayFillNonAtomic(creditWork,(short)0,(short)128,(byte)0);creditChallenge[17]=0;}
            return;
        }
        if(!creditEnrolled)ISOException.throwIt((short)0x6985);
        if(ins==(byte)0x85){if(length!=1||(incoming[0]!=0&&incoming[0]!=1))ISOException.throwIt((short)0x6700);Util.arrayCopyNonAtomic(creditEnvelope,(short)(incoming[0]*128),b,(short)0,(short)128);apdu.setOutgoingAndSend((short)0,(short)128);return;}
        if(!initialized)ISOException.throwIt((short)0x6985);
        if(ins==(byte)0x82){if(length!=0)ISOException.throwIt((short)0x6700);loadFinancial();sendCreditReceipt(apdu);return;}
        if(pin.getTriesRemaining()==0)ISOException.throwIt((short)0x6983);
        loadFinancial();
        if(ins==(byte)0x80){
            if(length!=0)ISOException.throwIt((short)0x6700);
            creditRandom.generateData(creditChallenge,(short)0,(short)16);creditChallenge[16]=1;
            b[0]=1;b[1]=1;putShort(b,(short)2,walletCounter);Util.arrayCopyNonAtomic(walletBalance,(short)0,b,(short)4,(short)4);Util.arrayCopyNonAtomic(creditChallenge,(short)0,b,(short)8,(short)16);apdu.setOutgoingAndSend((short)0,(short)24);return;
        }
        try{
            if(length!=96)ISOException.throwIt((short)0x6700);
            creditMac(incoming,(short)80,creditWork,(short)112);
            if(!creditTag(incoming,(short)80,creditWork,(short)112))ISOException.throwIt((short)0x6982);
            if(incoming[0]!='T'||incoming[1]!='P'||incoming[2]!='U'||incoming[3]!='P'||incoming[4]!=1||incoming[5]!=1||!equalBytes(incoming,(short)6,identity,(short)0,(short)16))ISOException.throwIt((short)0x6982);
            if(creditChallenge[16]!=1||!creditTag(incoming,(short)48,creditChallenge,(short)0)||number((short)38)!=walletCounter||!equalBytes(incoming,(short)40,walletBalance,(short)0,(short)4))ISOException.throwIt((short)0x6985);
            Util.arrayCopyNonAtomic(incoming,(short)0,creditWork,(short)0,(short)80);
            Util.arrayCopyNonAtomic(incoming,(short)22,incoming,(short)0,(short)16);Util.arrayCopyNonAtomic(incoming,(short)38,incoming,(short)16,(short)2);Util.arrayCopyNonAtomic(incoming,(short)44,incoming,(short)18,(short)4);
            // Stage the same legacy receipt before signing, without committing a balance yet.
            if(sameFinancialId())ISOException.throwIt((short)0x6985);stageTopUp();
            creditWork[3]='R';Util.arrayCopyNonAtomic(walletStaging,(short)0,creditWork,(short)80,(short)31);creditWork[111]=0;
            creditMac(creditWork,(short)112,creditWork,(short)112);creditWork[3]='P';
            creditChallenge[17]=1;topUp(apdu,(short)22);sendCreditReceipt(apdu);
        }finally{creditChallenge[16]=0;creditChallenge[17]=0;Util.arrayFillNonAtomic(creditWork,(short)0,(short)128,(byte)0);}
    }
    private void sendTravelReceipt(APDU apdu) {
        finances.verify((byte)5);byte[] b=apdu.getBuffer();finances.copy((byte)5,(short)0,b,(short)0,(short)49);short size=49;
        if(lastFinancialScheduled){short count=(short)(finances.value((byte)5,(short)49)&255);if(count>8)ISOException.throwIt((short)0x6984);b[size++]=(byte)count;finances.copy((byte)5,(short)50,b,size,(short)(count*9));size+=(short)(count*9);
            if(finances.value((byte)5,(short)122)!=0){finances.copy((byte)5,(short)122,b,size,(short)4);size+=4;}if(lastFinancialPriced){finances.copy((byte)5,(short)126,b,size,(short)13);size+=13;}}
        apdu.setOutgoingAndSend((short)0,size);
    }
    /** Public travel-only operations. Never authorize profile, top-up or renewal. */
    private void station(APDU apdu,byte ins,short length) {
        if(!initialized) ISOException.throwIt((short)0x6985);
        if(pin.getTriesRemaining()==0) ISOException.throwIt((short)0x6983);
        loadFinancial();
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
            loadFinancial();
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
        plusDays(travelStaging,(short)45,days);
    }
    private void plusDays(byte[] value,short at,short days) {
        short year=(short)(((short)(value[at]&255)<<8)|(short)(value[(short)(at+1)]&255));
        short month=(short)(value[(short)(at+2)]&255),day=(short)(value[(short)(at+3)]&255);
        for(short i=0;i<days;i++) {
            day++;
            if(day>monthDays(year,month)) { day=1; month++; }
            if(month>12) { month=1; year++; }
        }
        if(year>2099) ISOException.throwIt((short)0x6A80);
        putShort(value,at,year); value[(short)(at+2)]=(byte)month; value[(short)(at+3)]=(byte)day;
    }
    private byte passReason() {
        if(passState[0]==0) return 2;
        if(passState[0]!=3&&passState[0]!=incoming[18]) return 4;
        if(above(passState,(short)1,incoming,(short)20)) return 5;
        if(above(incoming,(short)20,passState,(short)5)) return 3;
        return 0;
    }
    private byte priority() {
        short at=profileField((byte)4);if(at<0)ISOException.throwIt((short)0x6984);return records.value(profileData(),at);
    }
    private byte[] profileData(){return profileBank==0?profile0:profile1;}
    private short profileField(byte tag){
        byte[] data=profileData();records.verify(data,(short)0,(byte)1,profileGeneration,profileSet,(short)0,(short)0,(short)1,profileLength);
        short at=0;while(at<profileLength){if((short)(at+3)>profileLength||records.value(data,(short)(at+1))!=0)ISOException.throwIt((short)0x6984);short size=(short)(records.value(data,(short)(at+2))&255);if((short)(at+3+size)>profileLength)ISOException.throwIt((short)0x6984);if(records.value(data,at)==tag)return (short)(at+3);at+=(short)(3+size);}return -1;
    }
    private void fare() {
        short amount=(short)(incoming[18]==1?8000:15000);
        byte category=priority();
        if(category==3) amount=0;
        else if(category==1||category==2) amount=(short)(amount/2);
        putShort(travelStaging,(short)28,amount);
        debitTravelCharge();
    }
    private void monthlyFee() {
        putShort(travelStaging,(short)26,(short)(incoming[18]==1?3:incoming[18]==2?4:6));
        putShort(travelStaging,(short)28,incoming[18]==1?(short)0x0D40:incoming[18]==2?(short)0x93E0:(short)0xDDD0);
        debitTravelCharge();
    }
    private void debitTravelCharge() {
        if(above(travelStaging,(short)26,walletBalance,(short)0)) { travelStaging[38]=2; travelStaging[39]=1; return; }
        short borrow=0;
        for(short i=3;i>=0;i--) {
            short difference=(short)((walletBalance[i]&255)-(travelStaging[(short)(26+i)]&255)-borrow);
            travelStaging[(short)(34+i)]=(byte)difference; borrow=(short)(difference<0?1:0);
        }
    }
    private void travelWrite(APDU apdu,byte ins,short length) {
        if(bookingsActive) ISOException.throwIt((short)0x6985);
        boolean renewal=ins==0x65;
        if(renewal?(length!=23&&length!=24):length!=25) ISOException.throwIt((short)0x6700);
        byte walletPayment=renewal?(length==24?incoming[23]:(byte)0):incoming[24];
        if(walletPayment<0||walletPayment>1) ISOException.throwIt((short)0x6A80);
        byte kind=(byte)(renewal?3:2);
        if(sameFinancialId()) {
            finances.verify((byte)5);boolean matches=lastFinancialKind==kind&&number((short)16)==(short)(walletCounter-1)&&incoming[18]==finances.value((byte)5,(short)19);
            if(renewal) matches=matches&&walletPayment==finances.value((byte)5,(short)25)&&finances.equals((byte)5,(short)21,incoming,(short)19,(short)4);
            else matches=matches&&incoming[19]==finances.value((byte)5,(short)20)&&incoming[24]==finances.value((byte)5,(short)25)&&finances.equals((byte)5,(short)21,incoming,(short)20,(short)4);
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
        travelStaging[20]=renewal?(byte)0:incoming[19]; travelStaging[25]=walletPayment;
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
                if(walletPayment==1) {
                    monthlyFee();
                    if(travelStaging[38]==2) Util.arrayCopyNonAtomic(passState,(short)0,travelStaging,(short)40,(short)9);
                }
            }
        } else {
            byte reason=passReason();
            if(reason!=0) {
                if(incoming[24]==0) { travelStaging[38]=2; travelStaging[39]=reason; }
                else fare();
            }
        }
        stageFinancial(apdu,kind,false,false);stageTravelReceipt(apdu,false);
        JCSystem.beginTransaction();
        try {
            finances.publish((byte)3);finances.publish((byte)5);
            walletCounter++; lastFinancialKind=kind; lastFinancialScheduled=false;lastFinancialPriced=false;lastCounterTravel=false; JCSystem.commitTransaction();
        } catch(RuntimeException e) { if(JCSystem.getTransactionDepth()!=0) JCSystem.abortTransaction(); throw e; }
        Util.arrayCopyNonAtomic(travelStaging,(short)34,walletBalance,(short)0,(short)4);Util.arrayCopyNonAtomic(travelStaging,(short)40,passState,(short)0,(short)9);
        sendTravelReceipt(apdu);
    }
    private byte[] bookings() { return bookingsCache; }
    private short sendBookings(byte[] b,short at) {
        short count=0;byte[] source=passState;
        if(bookingsActive){count=(short)(bookingCount&255);source=bookings();}
        else if(passState[0]!=0)count=1;
        b[at]=(byte)count;
        if(count>0) Util.arrayCopyNonAtomic(source,(short)0,b,(short)(at+1),(short)(count*9));
        return (short)(at+1+count*9);
    }
    private void prepareBookings() {
        Util.arrayFillNonAtomic(bookingsStaging,(short)0,(short)72,(byte)0);
        byte[] source=passState;bookingWork[0]=0;
        if(bookingsActive){bookingWork[0]=(short)(bookingCount&255);source=bookings();}
        else if(passState[0]!=0)bookingWork[0]=1;
        if(bookingWork[0]>0) Util.arrayCopyNonAtomic(source,(short)0,bookingsStaging,(short)0,(short)(bookingWork[0]*9));
    }
    private void scheduledTravel(APDU apdu,byte ins,short length) {
        boolean write=ins==0x7B||ins==0x7C||ins==0x7E||ins==0x7F;
        try {
            if(!initialized) ISOException.throwIt((short)0x6985);
            if(ins==0x7D||ins==0x7E) { if(pin.getTriesRemaining()==0) ISOException.throwIt((short)0x6983); }
            else authorized();
            loadFinancial();
            if(write) { writeBooking(apdu,ins==0x7B||ins==0x7F,length); return; }
            if(length!=0) ISOException.throwIt((short)0x6700);
            byte[] b=apdu.getBuffer();short at=0;
            if(ins==0x7D) { putShort(b,(short)0,walletCounter);Util.arrayCopyNonAtomic(walletBalance,(short)0,b,(short)2,(short)4);at=6; }
            short size=sendBookings(b,at);apdu.setOutgoingAndSend((short)0,size);
        } finally { if(write) { pin.reset();upload[0]=0; } }
    }
    private byte scheduledReason() {
        if(bookingWork[0]==0)return 2;
        boolean found=false,future=false;
        for(short i=0;i<bookingWork[0];i++) {
            short at=(short)(i*9);
            if((bookingsStaging[at]&incoming[18])!=0) {
                found=true;
                if(above(bookingsStaging,(short)(at+1),incoming,(short)20))future=true;
                else if(!above(incoming,(short)20,bookingsStaging,(short)(at+5)))return 0;
            }
        }
        return found?(future?(byte)5:(byte)3):(byte)4;
    }
    private void appendBooking() {
        Util.arrayCopyNonAtomic(incoming,(short)19,travelStaging,(short)41,(short)4);
        if(requestedStartStaging[0]!=0){
            if(above(incoming,(short)19,requestedStartStaging,(short)0))ISOException.throwIt((short)0x6A80);
            Util.arrayCopyNonAtomic(requestedStartStaging,(short)0,travelStaging,(short)41,(short)4);
        }else{
        for(short i=0;i<bookingWork[0];i++) {
            short at=(short)(i*9);
            if((bookingsStaging[at]&incoming[18])!=0&&!above(travelStaging,(short)41,bookingsStaging,(short)(at+5))) {
                Util.arrayCopyNonAtomic(bookingsStaging,(short)(at+5),travelStaging,(short)41,(short)4);plusDays(travelStaging,(short)41,(short)1);
            }
        }
        }
        Util.arrayCopyNonAtomic(travelStaging,(short)41,travelStaging,(short)45,(short)4);extendEnd((short)29);
        for(short i=0;i<bookingWork[0];i++){
            short at=(short)(i*9);
            if((bookingsStaging[at]&incoming[18])!=0&&!above(travelStaging,(short)41,bookingsStaging,(short)(at+5))&&!above(bookingsStaging,(short)(at+1),travelStaging,(short)45))ISOException.throwIt((short)0x6A80);
        }
        short count=0,merge=-1;
        for(short i=0;i<bookingWork[0];i++) {
            short at=(short)(i*9);
            if(!above(incoming,(short)19,bookingsStaging,(short)(at+5))) {
            Util.arrayCopyNonAtomic(bookingsStaging,at,bookingsStaging,(short)(count*9),(short)9);
            at=(short)(count*9);
            if(bookingsStaging[at]==incoming[18]&&above(travelStaging,(short)41,bookingsStaging,(short)(at+5))) {
                Util.arrayCopyNonAtomic(bookingsStaging,(short)(at+5),incoming,(short)32,(short)4);
                plusDays(incoming,(short)32,(short)1);
                if(equalBytes(incoming,(short)32,travelStaging,(short)41,(short)4))merge=at;
            }
            count++;
            }
        }
        if(merge>=0)Util.arrayCopyNonAtomic(travelStaging,(short)45,bookingsStaging,(short)(merge+5),(short)4);
        else {
            if(count==8) { travelStaging[38]=2;travelStaging[39]=7;return; }
            short at=(short)(count*9);bookingsStaging[at]=incoming[18];
            Util.arrayCopyNonAtomic(travelStaging,(short)41,bookingsStaging,(short)(at+1),(short)8);count++;
        }
        bookingWork[0]=count;
    }
    private boolean replayBooking(APDU apdu,boolean renewal,byte kind,byte payment) {
        if(sameFinancialId()) {
            finances.verify((byte)5);boolean matches=lastFinancialScheduled&&lastFinancialKind==kind&&number((short)16)==(short)(walletCounter-1)&&incoming[18]==finances.value((byte)5,(short)19)&&payment==finances.value((byte)5,(short)25);
            matches=matches&&finances.equals((byte)5,(short)122,requestedStartStaging,(short)0,(short)4);
            matches=matches&&(lastFinancialPriced==(bookingWork[1]!=0));
            if(bookingWork[1]!=0)matches=matches&&finances.equals((byte)5,(short)126,pricingStaging,(short)0,(short)12);
            matches=matches&&finances.equals((byte)5,(short)21,incoming,(short)(renewal?19:20),(short)4);
            if(!renewal)matches=matches&&incoming[19]==finances.value((byte)5,(short)20);
            if(!matches)ISOException.throwIt((short)0x6985);sendTravelReceipt(apdu);return true;
        }
        return false;
    }
    private void validateBooking(boolean renewal) {
        boolean nonzero=false;for(short i=0;i<16;i++)if(incoming[i]!=0)nonzero=true;
        if(!nonzero||incoming[18]<1||incoming[18]>(renewal?3:2)||(!renewal&&(incoming[19]<1||incoming[19]>3)))ISOException.throwIt((short)0x6A80);
        travelDate((short)(renewal?19:20));
        if(walletCounter==32767||number((short)16)!=walletCounter)ISOException.throwIt((short)0x6985);
    }
    private void stageBooking(boolean renewal,byte kind,byte payment) {
        prepareBookings();Util.arrayFillNonAtomic(travelStaging,(short)0,(short)49,(byte)0);
        Util.arrayCopyNonAtomic(incoming,(short)0,travelStaging,(short)0,(short)16);putShort(travelStaging,(short)16,(short)(walletCounter+1));
        travelStaging[18]=kind;travelStaging[19]=incoming[18];travelStaging[20]=renewal?(byte)0:incoming[19];travelStaging[25]=payment;
        Util.arrayCopyNonAtomic(incoming,(short)(renewal?19:20),travelStaging,(short)21,(short)4);
        Util.arrayCopyNonAtomic(walletBalance,(short)0,travelStaging,(short)30,(short)4);Util.arrayCopyNonAtomic(walletBalance,(short)0,travelStaging,(short)34,(short)4);travelStaging[38]=1;
        if(renewal) { appendBooking();if(travelStaging[38]==1&&payment==1)scheduledFare(true);if(travelStaging[38]==2)prepareBookings(); }
        else { byte reason=scheduledReason();if(reason!=0) { if(payment==1)scheduledFare(false);else { travelStaging[38]=2;travelStaging[39]=reason; } } }
        Util.arrayFillNonAtomic(travelStaging,(short)40,(short)9,(byte)0);
        if(bookingWork[0]>0)Util.arrayCopyNonAtomic(bookingsStaging,(short)0,travelStaging,(short)40,(short)9);
    }
    private void commitBooking(APDU apdu,byte kind) {
        boolean counter=maintenanceState[0]==6;if(counter)prepareCounterTravelProof();
        stageFinancial(apdu,kind,true,counter);stageTravelReceipt(apdu,true);
        if(counter){Util.arrayCopyNonAtomic(maintenanceAuth,(short)0,apdu.getBuffer(),(short)0,(short)106);finances.stage((byte)8,travelStaging,(short)0,apdu.getBuffer());}
        JCSystem.beginTransaction();
        try {
            finances.publish((byte)3);finances.publish((byte)5);lastFinancialPriced=bookingWork[1]!=0;
            bookingCount=(byte)bookingWork[0];bookingsActive=true;
            walletCounter++;lastFinancialKind=kind;lastFinancialScheduled=true;lastCounterTravel=counter;
            if(counter)finances.publish((byte)8);
            JCSystem.commitTransaction();
        }catch(RuntimeException e){if(JCSystem.getTransactionDepth()!=0)JCSystem.abortTransaction();throw e;}
        Util.arrayCopyNonAtomic(travelStaging,(short)34,walletBalance,(short)0,(short)4);Util.arrayCopyNonAtomic(travelStaging,(short)40,passState,(short)0,(short)9);Util.arrayCopyNonAtomic(bookingsStaging,(short)0,bookingsCache,(short)0,(short)72);
        if(counter)sendCounterTravelProof(apdu);else sendTravelReceipt(apdu);
    }
    private void writeBooking(APDU apdu,boolean renewal,short length) {
        loadFinancial();
        boolean custom=instruction(apdu.getBuffer()[1])==0x7F;
        short expected=25;if(renewal){expected=24;if(custom)expected=28;}
        if(length!=expected&&length!=(short)(expected+12))ISOException.throwIt((short)0x6700);
        bookingWork[1]=(short)(length==expected?0:1);Util.arrayFillNonAtomic(pricingStaging,(short)0,(short)13,(byte)0);
        if(bookingWork[1]!=0)readPrice(expected);
        byte kind=renewal?(byte)3:(byte)2,payment=renewal?incoming[23]:incoming[24];
        if(payment<0||payment>1)ISOException.throwIt((short)0x6A80);
        Util.arrayFillNonAtomic(requestedStartStaging,(short)0,(short)4,(byte)0);
        if(custom){travelDate((short)24);Util.arrayCopyNonAtomic(incoming,(short)24,requestedStartStaging,(short)0,(short)4);}
        if(replayBooking(apdu,renewal,kind,payment))return;
        validateBooking(renewal);stageBooking(renewal,kind,payment);commitBooking(apdu,kind);
    }
    private void readPrice(short at) {
        Util.arrayCopyNonAtomic(incoming,at,pricingStaging,(short)0,(short)12);
        boolean version=false,base=false;for(short i=0;i<4;i++){if(pricingStaging[i]!=0)version=true;if(pricingStaging[(short)(i+4)]!=0)base=true;}
        if(!version||pricingStaging[0]<0||!base||above(pricingStaging,(short)4,moneyLimits,(short)4)||pricingStaging[8]!=0)ISOException.throwIt((short)0x6A80);
        for(short i=8;i<12;i++)if(pricingStaging[i]<0||pricingStaging[i]>100)ISOException.throwIt((short)0x6A80);
        pricingStaging[12]=priority();
    }
    private void scheduledFare(boolean monthly) {
        if(bookingWork[1]==0){if(monthly)monthlyFee();else fare();return;}
        quotedCharge();debitTravelCharge();
    }
    private void quotedCharge() {
        short category=(short)(pricingStaging[12]&255),factor=(short)(100-(pricingStaging[(short)(8+category)]&255)),carry=0;
        for(short i=3;i>=0;i--){short value=(short)((pricingStaging[(short)(4+i)]&255)*factor+carry);travelStaging[(short)(26+i)]=(byte)value;carry=(short)(value>>8);}
        carry=99;for(short i=3;i>=0;i--){short value=(short)((travelStaging[(short)(26+i)]&255)+carry);travelStaging[(short)(26+i)]=(byte)value;carry=(short)(value>>8);}
        short remainder=0;for(short i=0;i<4;i++){short value=(short)(remainder*256+(travelStaging[(short)(26+i)]&255));travelStaging[(short)(26+i)]=(byte)(value/100);remainder=(short)(value%100);}
    }
    private void verify(short length) {
        if(pin.getTriesRemaining()==0) ISOException.throwIt((short)0x6983);
        boolean format=length==6;
        for(short i=0;i<length;i++) if(incoming[i]<'0'||incoming[i]>'9') format=false;
        if(!pin.check(incoming,(short)0,format?(byte)6:(byte)0)) ISOException.throwIt((short)(0x63C0|pin.getTriesRemaining()));
    }
    private void initialize(APDU apdu,short length) {
        if(initialized) ISOException.throwIt((short)0x6985);
        if(length<47) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        if(creditEnrolled&&!equalBytes(incoming,(short)0,creditBinding,(short)0,(short)32))ISOException.throwIt((short)0x6985);
        short codeLen=(short)(incoming[32]&0xFF),nameOffset=(short)(34+codeLen);
        if(codeLen<1||codeLen>24||nameOffset>=length) ISOException.throwIt((short)0x6A80);
        short nameLen=(short)(incoming[(short)(33+codeLen)]&0xFF),dateOffset=(short)(nameOffset+nameLen);
        if(nameLen<1||nameLen>120||((short)(dateOffset+11)!=length&&(short)(dateOffset+22)!=length)) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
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
        if(length==(short)(dateOffset+22))checkPhone((short)(dateOffset+11));
        for(short i=(short)(dateOffset+5);i<(short)(dateOffset+11);i++) if(incoming[i]<'0'||incoming[i]>'9') ISOException.throwIt((short)0x6A80);
        prepareStorageKeys();storageKeys.create(apdu.getBuffer(),length,(short)(dateOffset+5));
        Util.arrayCopyNonAtomic(incoming,(short)0,identity,(short)0,(short)32);
        byte[] plain=apdu.getBuffer();
        short encoded=stage(plain,(byte)1,(short)33,codeLen,(short)0);encoded=stage(plain,(byte)2,nameOffset,nameLen,encoded);encoded=stage(plain,(byte)3,dateOffset,(short)4,encoded);encoded=stage(plain,(byte)4,(short)(dateOffset+4),(short)1,encoded);
        if(length==(short)(dateOffset+22))encoded=stage(plain,(byte)5,(short)(dateOffset+12),(short)10,encoded);
        records.write(profile0,(short)0,(byte)1,(short)1,incoming,(short)16,(short)0,(short)1,plain,encoded);
        Util.arrayFillNonAtomic(plain,(short)0,(short)16,(byte)0);records.write(photoManifest0,(short)0,(byte)9,(short)1,incoming,(short)16,(short)0,(short)1,plain,(short)16);
        Util.arrayFillNonAtomic(plain,(short)0,(short)96,(byte)0);finances.stage((byte)3,incoming,(short)16,plain);
        JCSystem.beginTransaction();
        try {
            Util.arrayCopy(incoming,(short)0,identity,(short)0,(short)32);
            Util.arrayCopy(incoming,(short)16,profileSet,(short)0,(short)16);Util.arrayCopy(incoming,(short)16,photoSet,(short)0,(short)16);profileGeneration=1;photoGeneration=1;
            profileLength=encoded; pin.update(incoming,(short)(dateOffset+5),(byte)6);storageKeys.publishInitial();finances.publish((byte)3); initialized=true; revision=1;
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
        if(maintenanceState[0]!=0)finances.publish((byte)7);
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
        if(ins==0x53) { chunkPhoto(apdu,length); return; }
        if(ins==0x54) { commitPhoto(apdu,length); return; }
        try {
            authorized(); upload[0]=0; header(length,(short)18);
            if(ins==0x50) updateProfile(apdu,length);
            else if(ins==0x51) updatePin(apdu,length);
            else beginPhoto(length);
        } finally { pin.reset(); }
    }
    private void clearMaintenance(){
        maintenanceState[0]=0;maintenanceState[1]=0;maintenanceState[2]=0;maintenanceNonce[16]=0;
        Util.arrayFillNonAtomic(maintenanceAuth,(short)0,(short)106,(byte)0);
    }
    private void sendCounterTravelProof(APDU apdu){
        if(!initialized||!creditEnrolled)ISOException.throwIt((short)0x6A88);loadFinancial();if(!lastCounterTravel||lastFinancialKind!=3)ISOException.throwIt((short)0x6A88);
        finances.verify((byte)5);finances.verify((byte)8);finances.copy((byte)5,(short)0,travelStaging,(short)0,(short)49);finances.copy((byte)5,(short)50,bookingsStaging,(short)0,(short)72);finances.copy((byte)5,(short)122,requestedStartStaging,(short)0,(short)4);finances.copy((byte)5,(short)126,pricingStaging,(short)0,(short)13);finances.copy((byte)8,(short)0,maintenanceAuth,(short)0,(short)106);
        encodeCounterTravelProof(travelStaging,bookingsStaging,(short)(bookingCount&255),requestedStartStaging,pricingStaging,lastFinancialPriced,maintenanceAuth);
        Util.arrayCopyNonAtomic(counterTravelStaging,(short)0,apdu.getBuffer(),(short)0,counterTravelStagingLength);apdu.setOutgoingAndSend((short)0,counterTravelStagingLength);
    }
    private void prepareCounterTravelProof(){
        encodeCounterTravelProof(travelStaging,bookingsStaging,bookingWork[0],requestedStartStaging,pricingStaging,bookingWork[1]!=0,maintenanceAuth);
    }
    private void encodeCounterTravelProof(byte[] receipt,byte[] periods,short count,byte[] start,byte[] prices,boolean priced,byte[] authorization){
        short at=1;Util.arrayCopyNonAtomic(receipt,(short)0,counterTravelStaging,at,(short)49);at+=49;
        counterTravelStaging[at++]=(byte)count;short size=(short)(count*9);
        if(size>0){Util.arrayCopyNonAtomic(periods,(short)0,counterTravelStaging,at,size);at+=size;}
        if(start[0]!=0){Util.arrayCopyNonAtomic(start,(short)0,counterTravelStaging,at,(short)4);at+=4;}
        if(priced){Util.arrayCopyNonAtomic(prices,(short)0,counterTravelStaging,at,(short)13);at+=13;}
        short receiptLength=(short)(at-1);counterTravelStaging[0]=(byte)receiptLength;
        creditMac(authorization,(short)106,counterTravelStaging,at);
        incoming[0]='T';incoming[1]='P';incoming[2]='V';incoming[3]='R';incoming[4]=1;
        Util.arrayCopyNonAtomic(authorization,(short)0,incoming,(short)5,(short)106);incoming[111]=(byte)receiptLength;
        Util.arrayCopyNonAtomic(counterTravelStaging,(short)1,incoming,(short)112,receiptLength);
        creditMac(incoming,(short)(112+receiptLength),counterTravelStaging,(short)(at+16));counterTravelStagingLength=(short)(at+32);
    }
    private void prepareMaintenanceProof(short length,boolean reset){
        Util.arrayCopyNonAtomic(maintenanceAuth,(short)0,maintenanceProof,(short)0,(short)106);
        putShort(maintenanceProof,(short)106,(short)(revision+1));putShort(maintenanceProof,(short)108,length);
        maintenanceProof[110]=reset||pinChangeRequired?(byte)1:(byte)0;maintenanceProof[3]='R';
        creditMac(maintenanceProof,(short)111,maintenanceProof,(short)111);maintenanceProof[3]='P';
    }
    private void maintenanceHash(byte[] data,short size){
        maintenanceDomain[0]='T';maintenanceDomain[1]='M';maintenanceDomain[2]='A';maintenanceDomain[3]='D';maintenanceDomain[4]=1;maintenanceDomain[5]=(byte)maintenanceState[0];putShort(maintenanceDomain,(short)6,size);
        creditMac(data,size,maintenanceProof,(short)0,true);
        if(!creditTag(maintenanceProof,(short)0,maintenanceAuth,(short)42))ISOException.throwIt((short)0x6982);
    }
    private void sendMaintenanceProof(APDU apdu){
        if(!finances.has((byte)7))ISOException.throwIt((short)0x6A88);finances.verify((byte)7);
        if(!finances.equals((byte)7,(short)22,lastOperation,(short)0,(short)16)||revision!=(short)(((short)(finances.value((byte)7,(short)106)&255)<<8)|(short)(finances.value((byte)7,(short)107)&255)))ISOException.throwIt((short)0x6A88);
        finances.copy((byte)7,(short)0,apdu.getBuffer(),(short)0,(short)127);apdu.setOutgoingAndSend((short)0,(short)127);
    }
    /** Issuer-authorized administration. Never creates a customer PIN-validated session. */
    private void counterMaintenance(APDU apdu,byte ins,short length){
        byte[] b=apdu.getBuffer();
        if(ins==(byte)0x86){if(length!=0)ISOException.throwIt((short)0x6700);clearMaintenance();b[0]=1;b[1]=creditEnrolled?(byte)1:(byte)0;apdu.setOutgoingAndSend((short)0,(short)2);return;}
        if(!initialized||!creditEnrolled)ISOException.throwIt((short)0x6985);
        if(ins==(byte)0x8D){if(length!=0)ISOException.throwIt((short)0x6700);clearMaintenance();sendMaintenanceProof(apdu);return;}
        if(ins==(byte)0x87){
            if(length!=0||revision==32767)ISOException.throwIt((short)0x6985);clearMaintenance();
            creditRandom.generateData(maintenanceNonce,(short)0,(short)16);maintenanceNonce[16]=1;
            b[0]=1;b[1]=1;putShort(b,(short)2,revision);putShort(b,(short)4,photoLength);b[6]=pinChangeRequired?(byte)1:(byte)0;
            Util.arrayCopyNonAtomic(maintenanceNonce,(short)0,b,(short)7,(short)16);apdu.setOutgoingAndSend((short)0,(short)23);return;
        }
        if(ins==(byte)0x88){
            if(length!=122||incoming[0]!='T'||incoming[1]!='M'||incoming[2]!='A'||incoming[3]!='P'||incoming[4]!=1)ISOException.throwIt((short)0x6A80);
            creditMac(incoming,(short)106,maintenanceProof,(short)0);
            if(!creditTag(incoming,(short)106,maintenanceProof,(short)0))ISOException.throwIt((short)0x6982);
            if(maintenanceNonce[16]!=1||!creditTag(incoming,(short)74,maintenanceNonce,(short)0)||!equalBytes(identity,(short)0,incoming,(short)6,(short)16)||number((short)38)!=revision)ISOException.throwIt((short)0x6985);
            boolean nonzero=false;for(short i=22;i<38;i++)if(incoming[i]!=0)nonzero=true;
            if(!nonzero||equalBytes(incoming,(short)22,lastOperation,(short)0,(short)16))ISOException.throwIt((short)0x6985);
            short kind=incoming[5],size=number((short)40);
            for(short reserved=58;reserved<74;reserved++)if(incoming[reserved]!=0)ISOException.throwIt((short)0x6A80);
            if(!((kind==1&&size>=7&&size<=137)||(kind==2&&size>=1&&size<=2048)||((kind==4||kind==5||kind==7)&&size==0)||(kind==6&&(size==36||size==40))||(kind==8&&size>=5&&size<=77)))ISOException.throwIt((short)0x6A80);
            maintenanceNonce[16]=0;Util.arrayCopyNonAtomic(incoming,(short)0,maintenanceAuth,(short)0,(short)106);
            maintenanceState[0]=kind;maintenanceState[1]=size;maintenanceState[2]=0;return;
        }
        if(maintenanceState[0]==0||revision!=(short)(((short)(maintenanceAuth[38]&255)<<8)|(short)(maintenanceAuth[39]&255)))ISOException.throwIt((short)0x6985);
        if(ins==(byte)0x90){
            try{restoreLostCard(apdu,length);sendMaintenanceProof(apdu);}finally{clearMaintenance();pin.reset();}return;
        }
        if(ins==(byte)0x8E||ins==(byte)0x8F){
            try{
                if(pinChangeRequired)ISOException.throwIt((short)0x6985);if(pin.getTriesRemaining()==0)ISOException.throwIt((short)0x6983);
                if(ins==(byte)0x8E){
                    if(maintenanceState[0]!=5||length!=0)ISOException.throwIt((short)0x6985);maintenanceHash(incoming,(short)0);
                    loadFinancial();b[0]=1;b[1]=priority();b[2]=3;putShort(b,(short)3,walletCounter);Util.arrayCopyNonAtomic(walletBalance,(short)0,b,(short)5,(short)4);short end=sendBookings(b,(short)9);apdu.setOutgoingAndSend((short)0,end);
                }else{
                    if(maintenanceState[0]!=6||length!=maintenanceState[1]||(length!=36&&length!=40)||(incoming[23]!=0&&incoming[23]!=1)||!equalBytes(incoming,(short)0,maintenanceAuth,(short)22,(short)16)||sameFinancialId())ISOException.throwIt((short)0x6985);
                    maintenanceHash(incoming,length);b[1]=length==40?(byte)0x7F:(byte)0x7B;writeBooking(apdu,true,length);
                }
            }finally{clearMaintenance();pin.reset();}return;
        }
        if(ins==(byte)0x8B){
            if(maintenanceState[0]!=2||length<3||number((short)0)!=maintenanceState[2]||(short)(maintenanceState[2]+length-2)>maintenanceState[1])ISOException.throwIt((short)0x6A80);
            writePhotoChunks(apdu,maintenanceState[2],(short)(length-2),maintenanceState[1],maintenanceAuth,(short)22);maintenanceState[2]+=(short)(length-2);return;
        }
        try{
            if(ins==(byte)0x89){
                if(maintenanceState[0]!=1||length!=maintenanceState[1])ISOException.throwIt((short)0x6985);
                maintenanceHash(incoming,length);prepareMaintenanceProof(photoLength,false);
                Util.arrayCopyNonAtomic(incoming,(short)0,incoming,(short)18,length);Util.arrayCopyNonAtomic(maintenanceAuth,(short)22,incoming,(short)0,(short)18);updateProfile(apdu,(short)(length+18));
            }else if(ins==(byte)0x8A){
                if(length!=0||(maintenanceState[0]!=4&&maintenanceState[0]!=7))ISOException.throwIt((short)0x6985);
                if(maintenanceState[0]==7){
                    unlockPin(apdu);
                }else{
                maintenanceHash(incoming,(short)0);prepareMaintenanceProof(photoLength,true);Util.arrayFillNonAtomic(incoming,(short)0,(short)6,(byte)'1');
                storageKeys.preparePin(apdu.getBuffer(),(short)6,(short)0,true);
                stageMaintenanceReceipt(apdu);
                JCSystem.beginTransaction();
                try{pin.update(incoming,(short)0,(byte)6);storageKeys.publishPin();pinChangeRequired=true;receipt((byte)4,maintenanceAuthId());JCSystem.commitTransaction();}
                catch(RuntimeException e){if(JCSystem.getTransactionDepth()!=0)JCSystem.abortTransaction();throw e;}
                }
            }else if(ins==(byte)0x8C){
                if(maintenanceState[0]!=2||length!=0||maintenanceState[2]!=maintenanceState[1])ISOException.throwIt((short)0x6985);
                verifyPhotoContent(apdu);preparePhotoManifest(apdu,maintenanceState[1],maintenanceAuth,(short)22);prepareMaintenanceProof(maintenanceState[1],false);
                stageMaintenanceReceipt(apdu);
                JCSystem.beginTransaction();
                try{photoBank=(byte)(1-photoBank);photoLength=maintenanceState[1];photoGeneration=(short)(revision+1);Util.arrayCopy(maintenanceAuth,(short)22,photoSet,(short)0,(short)16);receipt((byte)2,maintenanceAuthId());JCSystem.commitTransaction();}
                catch(RuntimeException e){if(JCSystem.getTransactionDepth()!=0)JCSystem.abortTransaction();throw e;}
            }else ISOException.throwIt((short)0x6D00);
            sendMaintenanceProof(apdu);
        }finally{clearMaintenance();pin.reset();}
    }
    /** Restore only an untouched, newly issued chip. The exact amount and bookings are issuer-bound. */
    private void restoreLostCard(APDU apdu,short length){
        if(maintenanceState[0]!=8||length!=maintenanceState[1]||length<5||revision!=1||walletCounter!=0||photoLength!=0)ISOException.throwIt((short)0x6985);
        short count=(short)(incoming[4]&255);
        if(count>8||length!=(short)(5+count*9)||above(incoming,(short)0,moneyLimits,(short)4))ISOException.throwIt((short)0x6A80);
        for(short i=0;i<count;i++){short at=(short)(5+i*9);if(incoming[at]<1||incoming[at]>3)ISOException.throwIt((short)0x6A80);travelDate((short)(at+1));travelDate((short)(at+5));}
        maintenanceHash(incoming,length);prepareMaintenanceProof((short)0,true);stageMaintenanceReceipt(apdu);
        byte[] b=apdu.getBuffer();Util.arrayFillNonAtomic(b,(short)0,(short)96,(byte)0);putShort(b,(short)0,(short)1);
        Util.arrayCopyNonAtomic(incoming,(short)0,b,(short)2,(short)4);
        if(count>0){Util.arrayCopyNonAtomic(incoming,(short)5,b,(short)6,(short)9);Util.arrayCopyNonAtomic(incoming,(short)5,b,(short)15,(short)(count*9));}
        b[87]=(byte)count;b[88]=1;
        finances.stage((byte)3,maintenanceAuth,(short)22,b);
        JCSystem.beginTransaction();
        try{finances.publish((byte)3);walletCounter=1;pinChangeRequired=true;receipt((byte)8,maintenanceAuthId());JCSystem.commitTransaction();}
        catch(RuntimeException e){if(JCSystem.getTransactionDepth()!=0)JCSystem.abortTransaction();throw e;}
        financialLoaded=false;
    }
    private byte[] maintenanceAuthId(){Util.arrayCopyNonAtomic(maintenanceAuth,(short)22,uploadId,(short)0,(short)16);return uploadId;}
    // OwnerPIN retry changes do not participate in Java Card transactions. Complete a committed
    // unlock before any later command, including SELECT or reading its durable result.
    private void finishPinUnlock(){if(pinUnlockPending){pin.resetAndUnblock();pinUnlockPending=false;}}
    private void unlockPin(APDU apdu){
        maintenanceHash(incoming,(short)0);prepareMaintenanceProof(photoLength,false);stageMaintenanceReceipt(apdu);
        JCSystem.beginTransaction();
        try{pinUnlockPending=true;receipt((byte)7,maintenanceAuthId());JCSystem.commitTransaction();}
        catch(RuntimeException e){if(JCSystem.getTransactionDepth()!=0)JCSystem.abortTransaction();throw e;}
        finishPinUnlock();
    }
    private short photoChunkCount(short length){return (short)((short)(length+175)/176);}
    private short photoChunkLength(short total,short index){short left=(short)(total-index*176);return left>176?(short)176:left;}
    private void writePhotoChunks(APDU apdu,short offset,short length,short total,byte[] uuid,short uuidAt){
        byte[] bank=photoBank==0?photo1:photo0,plain=apdu.getBuffer();short consumed=0,count=photoChunkCount(total);
        try{while(consumed<length){short index=(short)(offset/176),within=(short)(offset%176),take=(short)(176-within);if(take>(short)(length-consumed))take=(short)(length-consumed);
            if(within>0)records.read(bank,(short)(index*256),(byte)2,(short)(revision+1),uuid,uuidAt,index,count,within,plain);
            else Util.arrayFillNonAtomic(plain,(short)0,(short)192,(byte)0);
            Util.arrayCopyNonAtomic(incoming,(short)(2+consumed),plain,within,take);
            records.write(bank,(short)(index*256),(byte)2,(short)(revision+1),uuid,uuidAt,index,count,plain,(short)(within+take));consumed+=take;offset+=take;
        }}finally{Util.arrayFillNonAtomic(plain,(short)0,(short)256,(byte)0);}
    }
    private void preparePhotoManifest(APDU apdu,short total,byte[] uuid,short uuidAt){
        byte[] bank=photoBank==0?photo1:photo0,plain=apdu.getBuffer();short count=photoChunkCount(total);
        for(short index=0;index<count;index++)records.verify(bank,(short)(index*256),(byte)2,(short)(revision+1),uuid,uuidAt,index,count,photoChunkLength(total,index));
        Util.arrayFillNonAtomic(plain,(short)0,(short)16,(byte)0);putShort(plain,(short)0,total);putShort(plain,(short)2,count);
        records.write(photoBank==0?photoManifest1:photoManifest0,(short)0,(byte)9,(short)(revision+1),uuid,uuidAt,(short)0,(short)1,plain,(short)16);
    }
    private void verifyPhotoManifest(byte[] plain){
        try{records.read(photoBank==0?photoManifest0:photoManifest1,(short)0,(byte)9,photoGeneration,photoSet,(short)0,(short)0,(short)1,(short)16,plain);
            if(Util.getShort(plain,(short)0)!=photoLength||Util.getShort(plain,(short)2)!=photoChunkCount(photoLength))ISOException.throwIt((short)0x6984);
            for(short i=4;i<16;i++)if(plain[i]!=0)ISOException.throwIt((short)0x6984);
        }finally{Util.arrayFillNonAtomic(plain,(short)0,(short)192,(byte)0);}
    }
    /** Authority content MAC across decrypted photo chunks; save its state across storage crypto. */
    private void verifyPhotoContent(APDU apdu){
        byte[] plain=apdu.getBuffer();short total=maintenanceState[1],count=photoChunkCount(total);
        maintenanceDomain[0]='T';maintenanceDomain[1]='M';maintenanceDomain[2]='A';maintenanceDomain[3]='D';maintenanceDomain[4]=1;maintenanceDomain[5]=2;putShort(maintenanceDomain,(short)6,total);
        // Open the system package before initializing the authority MAC workspace.
        storageKeys.openSystem();creditCipher.init(creditKey,Cipher.MODE_ENCRYPT);Util.arrayFillNonAtomic(creditMacWork,(short)0,(short)48,(byte)0);creditCipher.doFinal(creditMacWork,(short)0,(short)16,creditMacWork,(short)0);creditDouble();
        short filled=contentFeed(maintenanceDomain,(short)8,(short)0);
        try{for(short index=0;index<count;index++){
            Util.arrayCopyNonAtomic(creditMacWork,(short)0,maintenanceProof,(short)0,(short)48);
            short length=photoChunkLength(total,index);records.read(photoBank==0?photo1:photo0,(short)(index*256),(byte)2,(short)(revision+1),maintenanceAuth,(short)22,index,count,length,plain);
            Util.arrayCopyNonAtomic(maintenanceProof,(short)0,creditMacWork,(short)0,(short)48);filled=contentFeed(plain,length,filled);
        }
            if(filled!=16){creditMacWork[(short)(32+filled++)]=(byte)0x80;while(filled<16)creditMacWork[(short)(32+filled++)]=0;creditDouble();}
            for(short i=0;i<16;i++)creditMacWork[(short)(32+i)]^=creditMacWork[i];contentBlock();
            if(!creditTag(creditMacWork,(short)16,maintenanceAuth,(short)42))ISOException.throwIt((short)0x6982);
        }finally{Util.arrayFillNonAtomic(plain,(short)0,(short)256,(byte)0);Util.arrayFillNonAtomic(creditMacWork,(short)0,(short)48,(byte)0);Util.arrayFillNonAtomic(maintenanceProof,(short)0,(short)48,(byte)0);}
    }
    private void contentBlock(){
        for(short i=0;i<16;i++)creditMacWork[(short)(32+i)]^=creditMacWork[(short)(16+i)];creditCipher.init(creditKey,Cipher.MODE_ENCRYPT);creditCipher.doFinal(creditMacWork,(short)32,(short)16,creditMacWork,(short)16);
    }
    private short contentFeed(byte[] bytes,short length,short filled){
        for(short i=0;i<length;i++){if(filled==16){contentBlock();filled=0;}creditMacWork[(short)(32+filled++)]=bytes[i];}return filled;
    }
    private void readPhoto(APDU apdu,short length) {
        authorized(); if(length!=3) ISOException.throwIt((short)0x6700);
        short offset=number((short)0),count=(short)(incoming[2]&255);
        if(offset<0||count<1||count>220||offset>photoLength||count>(short)(photoLength-offset)) ISOException.throwIt((short)0x6A80);
        byte[] output=apdu.getBuffer();verifyPhotoManifest(output);short copied=0;
        try{while(copied<count){short index=(short)(offset/176),within=(short)(offset%176),plain=photoChunkLength(photoLength,index),take=(short)(plain-within);if(take>(short)(count-copied))take=(short)(count-copied);
            records.read(photoBank==0?photo0:photo1,(short)(index*256),(byte)2,photoGeneration,photoSet,(short)0,index,photoChunkCount(photoLength),plain,incoming);Util.arrayCopyNonAtomic(incoming,within,output,copied,take);offset+=take;copied+=take;}}
        catch(RuntimeException failure){Util.arrayFillNonAtomic(output,(short)0,(short)256,(byte)0);throw failure;}
        apdu.setOutgoingAndSend((short)0,count);
    }
    private void chunkPhoto(APDU apdu,short length) {
        if(upload[0]!=1) ISOException.throwIt((short)0x6982);
        if(length<3||number((short)0)!=upload[2]||(short)(upload[2]+length-2)>upload[1]) ISOException.throwIt((short)0x6A80);
        writePhotoChunks(apdu,upload[2],(short)(length-2),upload[1],uploadId,(short)0);upload[2]+=(short)(length-2);
    }
    private void commitPhoto(APDU apdu,short length) {
        if(upload[0]!=1) ISOException.throwIt((short)0x6982);
        if(length!=16||upload[1]!=upload[2]) ISOException.throwIt((short)0x6985);
        checkUploadId();
        preparePhotoManifest(apdu,upload[1],uploadId,(short)0);
        JCSystem.beginTransaction();
        try { photoBank=(byte)(1-photoBank); photoLength=upload[1];photoGeneration=(short)(revision+1);Util.arrayCopy(uploadId,(short)0,photoSet,(short)0,(short)16); receipt((byte)2,uploadId); JCSystem.commitTransaction(); }
        catch(RuntimeException e) { if(JCSystem.getTransactionDepth()!=0) JCSystem.abortTransaction(); throw e; }
        finally { upload[0]=0; pin.reset(); }
    }
    private void updateProfile(APDU apdu,short length) {
        if(length<25) ISOException.throwIt((short)0x6700);
        short nameLength=(short)(incoming[18]&255),at=(short)(19+nameLength);
        if(nameLength<1||nameLength>120||((short)(at+5)!=length&&(short)(at+16)!=length)) ISOException.throwIt((short)0x6A80);
        utf8((short)19,nameLength); date(at);
        if(length==(short)(at+16))checkPhone((short)(at+5));
        short oldPhone=phoneOffset();byte[] data=profileData(),plain=apdu.getBuffer(),next=(profileBank==0?profile1:profile0);
        short code=(short)(records.value(data,(short)2)&255),out=(short)(code+3);if(code<1||code>24)ISOException.throwIt((short)0x6984);
        for(short i=0;i<out;i++)plain[i]=records.value(data,i);
        if(oldPhone>=0)for(short i=0;i<10;i++)creditWork[i]=records.value(data,(short)(oldPhone+i));
        try{out=stage(plain,(byte)2,(short)19,nameLength,out);out=stage(plain,(byte)3,at,(short)4,out);out=stage(plain,(byte)4,(short)(at+4),(short)1,out);
            if(length==(short)(at+16))out=stage(plain,(byte)5,(short)(at+6),(short)10,out);
            else if(oldPhone>=0){plain[out++]=5;plain[out++]=0;plain[out++]=10;Util.arrayCopyNonAtomic(creditWork,(short)0,plain,out,(short)10);out+=10;}
            records.write(next,(short)0,(byte)1,(short)(revision+1),incoming,(short)0,(short)0,(short)1,plain,out);
        }finally{Util.arrayFillNonAtomic(creditWork,(short)0,(short)128,(byte)0);}
        stageMaintenanceReceipt(apdu);
        JCSystem.beginTransaction();
        try { profileBank=(byte)(1-profileBank);profileGeneration=(short)(revision+1);Util.arrayCopy(incoming,(short)0,profileSet,(short)0,(short)16); profileLength=out; receipt((byte)1,incoming); JCSystem.commitTransaction(); }
        catch(RuntimeException e) { if(JCSystem.getTransactionDepth()!=0) JCSystem.abortTransaction(); throw e; }
    }
    private short phoneOffset(){
        short at=profileField((byte)5);if(at>=0&&records.value(profileData(),(short)(at-1))!=10)ISOException.throwIt((short)0x6984);return at;
    }
    private void checkPhone(short at){
        if(incoming[at]!=10||incoming[(short)(at+1)]!='0')ISOException.throwIt((short)0x6A80);
        byte prefix=incoming[(short)(at+2)];if(prefix!='3'&&prefix!='5'&&prefix!='7'&&prefix!='8'&&prefix!='9')ISOException.throwIt((short)0x6A80);
        for(short i=(short)(at+1);i<(short)(at+11);i++)if(incoming[i]<'0'||incoming[i]>'9')ISOException.throwIt((short)0x6A80);
    }
    /** Purpose-bound account proof. The issuer validates its one-time challenge. */
    private void accountProof(APDU apdu,short length){
        if(!initialized||!creditEnrolled||pinChangeRequired)ISOException.throwIt((short)0x6985);authorized();
        if(length!=80||incoming[0]!='T'||incoming[1]!='A'||incoming[2]!='C'||incoming[3]!='Q'||incoming[4]!=1||incoming[5]<1||incoming[5]>3)ISOException.throwIt((short)0x6A80);
        short phone=phoneOffset();if(phone<0||!equalBytes(identity,(short)0,incoming,(short)6,(short)16))ISOException.throwIt((short)0x6985);
        short difference=0;for(short i=0;i<10;i++)difference|=(short)(records.value(profileData(),(short)(phone+i))^incoming[(short)(70+i)]);if(difference!=0)ISOException.throwIt((short)0x6985);
        incoming[3]='R';byte[] output=apdu.getBuffer();Util.arrayCopyNonAtomic(incoming,(short)0,output,(short)0,(short)80);creditMac(incoming,(short)80,output,(short)80);apdu.setOutgoingAndSend((short)0,(short)96);
    }
    private void checkUploadId() { for(short i=0;i<16;i++) if(incoming[i]!=uploadId[i]) ISOException.throwIt((short)0x6985); }
    private void checkNewPin() { for(short i=18;i<24;i++) if(incoming[i]<'0'||incoming[i]>'9') ISOException.throwIt((short)0x6A80); }
    private void updatePin(APDU apdu,short length) {
        if(length!=24) ISOException.throwIt((short)0x6700);
        checkNewPin();
        if(pinChangeRequired){boolean same=true;for(short i=18;i<24;i++)if(incoming[i]!='1')same=false;if(same)ISOException.throwIt((short)0x6A80);}
        storageKeys.preparePin(apdu.getBuffer(),length,(short)18,false);
        JCSystem.beginTransaction();
        try { pin.update(incoming,(short)18,(byte)6);storageKeys.publishPin();pinChangeRequired=false; receipt((byte)3,incoming); JCSystem.commitTransaction(); }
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
