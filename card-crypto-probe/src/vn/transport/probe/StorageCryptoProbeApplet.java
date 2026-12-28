package vn.transport.probe;

import javacard.framework.*;
import javacard.security.*;
import javacardx.crypto.Cipher;

/** Separate AID and public vectors only. Does not reference TransportApplet. */
public final class StorageCryptoProbeApplet extends Applet {
    private final byte[] scratch;
    private final OwnerPIN testPin;
    private ProbeCrypto crypto;
    private AESKey transientKey;
    private RandomData random;
    private static final byte[] PIN_OLD={1,2,3,4,5,6},PIN_NEW={6,5,4,3,2,1};
    private static final byte[] BENCH_PIN={49,50,51,52,53,54};
    private static final byte[] SALT={0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15};
    private static final byte[] AES_KEY={(byte)0x2b,0x7e,0x15,0x16,0x28,(byte)0xae,(byte)0xd2,(byte)0xa6,(byte)0xab,(byte)0xf7,0x15,(byte)0x88,0x09,(byte)0xcf,0x4f,0x3c};
    private static final byte[] BLOCK={0x6b,(byte)0xc1,(byte)0xbe,(byte)0xe2,0x2e,0x40,(byte)0x9f,(byte)0x96,(byte)0xe9,0x3d,0x7e,0x11,0x73,(byte)0x93,0x17,0x2a};
    private static final byte[] CBC_EXPECTED={0x76,0x49,(byte)0xab,(byte)0xac,(byte)0x81,0x19,(byte)0xb2,0x46,(byte)0xce,(byte)0xe9,(byte)0x8e,(byte)0x9b,0x12,(byte)0xe9,0x19,0x7d};
    private static final byte[] SHA_EXPECTED={(byte)0xba,0x78,0x16,(byte)0xbf,(byte)0x8f,0x01,(byte)0xcf,(byte)0xea,0x41,0x41,0x40,(byte)0xde,0x5d,(byte)0xae,0x22,0x23,(byte)0xb0,0x03,0x61,(byte)0xa3,(byte)0x96,0x17,0x7a,(byte)0x9c,(byte)0xb4,0x10,(byte)0xff,0x61,(byte)0xf2,0x00,0x15,(byte)0xad};
    private static final byte[] CMAC_EMPTY={(byte)0xbb,0x1d,0x69,0x29,(byte)0xe9,0x59,0x37,0x28,0x7f,(byte)0xa3,0x7d,0x12,(byte)0x9b,0x75,0x67,0x46};
    private static final byte[] CMAC_BLOCK={0x07,0x0a,0x16,(byte)0xb4,0x6b,0x4d,0x41,0x44,(byte)0xf7,(byte)0x9b,(byte)0xdd,(byte)0x9d,(byte)0xd0,0x4a,0x28,0x7c};
    private static final byte[] HMAC_EXPECTED={(byte)0xb0,0x34,0x4c,0x61,(byte)0xd8,(byte)0xdb,0x38,0x53,0x5c,(byte)0xa8,(byte)0xaf,(byte)0xce,(byte)0xaf,0x0b,(byte)0xf1,0x2b,(byte)0x88,0x1d,(byte)0xc2,0x00,(byte)0xc9,(byte)0x83,0x3d,(byte)0xa7,0x26,(byte)0xe9,0x37,0x6c,0x2e,0x32,(byte)0xcf,(byte)0xf7};
    private static final byte[] PBKDF_EXPECTED={(byte)0xca,(byte)0x9e,(byte)0xe5,0x54,0x0d,(byte)0xdc,(byte)0xcc,0x4f,(byte)0x93,0x74,0x27,0x7e,(byte)0x99,(byte)0xb0,0x30,0x26,0x32,(byte)0xa1,0x3e,0x03,0x3b,(byte)0x8f,(byte)0x8d,0x35,(byte)0x87,(byte)0xc6,(byte)0x96,0x64,(byte)0xe6,0x6b,(byte)0xb6,(byte)0xf3};
    private StorageCryptoProbeApplet() {
        scratch=JCSystem.makeTransientByteArray((short)160,JCSystem.CLEAR_ON_DESELECT);
        testPin=new OwnerPIN((byte)5,(byte)6);register();
    }
    public static void install(byte[] data,short at,byte length){new StorageCryptoProbeApplet();}
    private void prepare(){if(crypto==null)crypto=new ProbeCrypto();}
    private void expect(byte[] actual,byte[] expected,short length){
        for(short i=0;i<length;i++)if(actual[i]!=expected[i])ISOException.throwIt((short)0x6F01);
    }
    private void run(byte test) {
        prepare();
        if(test==1){scratch[0]=97;scratch[1]=98;scratch[2]=99;crypto.sha256(scratch,(short)0,(short)3,scratch,(short)0);expect(scratch,SHA_EXPECTED,(short)32);return;}
        if(test==2){
            crypto.cbc(AES_KEY,SALT,Cipher.MODE_ENCRYPT,BLOCK,(short)16,scratch);expect(scratch,CBC_EXPECTED,(short)16);
            crypto.cbc(AES_KEY,SALT,Cipher.MODE_DECRYPT,CBC_EXPECTED,(short)16,scratch);expect(scratch,BLOCK,(short)16);return;
        }
        if(test==3){
            crypto.cmac(AES_KEY,BLOCK,(short)0,scratch);expect(scratch,CMAC_EMPTY,(short)16);
            crypto.cmac(AES_KEY,BLOCK,(short)16,scratch);expect(scratch,CMAC_BLOCK,(short)16);return;
        }
        if(test==4){
            Util.arrayFillNonAtomic(scratch,(short)0,(short)20,(byte)0x0b);
            // HMAC test output is separate from its public key and message.
            crypto.hmac(scratch,(short)20,HMAC_MESSAGE,(short)8,scratch);expect(scratch,HMAC_EXPECTED,(short)32);
            crypto.pbkdf2(BENCH_PIN,SALT,(short)2,scratch);expect(scratch,PBKDF_EXPECTED,(short)32);return;
        }
        if(test==5){
            if(random==null)random=RandomData.getInstance(RandomData.ALG_SECURE_RANDOM);
            random.generateData(scratch,(short)0,(short)32);
            if(transientKey==null)transientKey=(AESKey)KeyBuilder.buildKey(KeyBuilder.TYPE_AES_TRANSIENT_DESELECT,KeyBuilder.LENGTH_AES_128,false);
            transientKey.setKey(scratch,(short)0);if(!transientKey.isInitialized())ISOException.throwIt((short)0x6F01);
            transientKey.clearKey();if(transientKey.isInitialized())ISOException.throwIt((short)0x6F01);return;
        }
        if(test==6){
            testPin.update(PIN_OLD,(short)0,(byte)6);
            JCSystem.beginTransaction();
            try{testPin.update(PIN_NEW,(short)0,(byte)6);JCSystem.abortTransaction();}
            catch(RuntimeException e){if(JCSystem.getTransactionDepth()!=0)JCSystem.abortTransaction();throw e;}
            boolean rolledBack=testPin.check(PIN_OLD,(short)0,(byte)6);
            testPin.update(PIN_OLD,(short)0,(byte)6);testPin.reset();
            if(!rolledBack)ISOException.throwIt((short)0x6F02);return;
        }
        ISOException.throwIt((short)0x6A86);
    }
    // Allocated once, never per HMAC iteration; this is a public RFC 4231 vector.
    private static final byte[] HMAC_MESSAGE={72,105,32,84,104,101,114,101};
    private void putShort(byte[] b,short offset,short value){b[offset]=(byte)(value>>8);b[(short)(offset+1)]=(byte)value;}
    public void process(APDU apdu) {
        if(selectingApplet())return;
        byte[] b=apdu.getBuffer();
        if(b[0]!=(byte)0x80)ISOException.throwIt((short)0x6E00);
        if(b[3]!=0)ISOException.throwIt((short)0x6A86);
        byte ins=b[1];
        if(ins==0x10){
            if(b[2]!=0)ISOException.throwIt((short)0x6A86);
            if(b[4]!=0)ISOException.throwIt((short)0x6700);
            b[0]=1;b[1]=0x50;b[2]=0x52;b[3]=0x42;b[4]=6;
            putShort(b,(short)5,JCSystem.getAvailableMemory(JCSystem.MEMORY_TYPE_PERSISTENT));
            putShort(b,(short)7,JCSystem.getAvailableMemory(JCSystem.MEMORY_TYPE_TRANSIENT_DESELECT));
            putShort(b,(short)9,JCSystem.getUnusedCommitCapacity());
            apdu.setOutgoingAndSend((short)0,(short)11);return;
        }
        if(ins==0x22||ins==0x23){
            if(b[2]!=0)ISOException.throwIt((short)0x6A86);
            if(b[4]!=0)ISOException.throwIt((short)0x6700);
            if(ins==0x22){
                if(transientKey==null)transientKey=(AESKey)KeyBuilder.buildKey(KeyBuilder.TYPE_AES_TRANSIENT_DESELECT,KeyBuilder.LENGTH_AES_128,false);
                transientKey.setKey(AES_KEY,(short)0);scratch[159]=0x5A;
            }
            b[0]=scratch[159];b[1]=transientKey!=null&&transientKey.isInitialized()?(byte)1:(byte)0;
            apdu.setOutgoingAndSend((short)0,(short)2);return;
        }
        if(ins!=0x20&&ins!=0x21)ISOException.throwIt((short)0x6D00);
        byte test=b[2],status=1;short reason=0,rounds=0;
        if(ins==0x20){if(test<1||test>6)ISOException.throwIt((short)0x6A86);if(b[4]!=0)ISOException.throwIt((short)0x6700);}
        else{
            if(test!=0)ISOException.throwIt((short)0x6A86);
            if(b[4]!=2)ISOException.throwIt((short)0x6700);
            short received=apdu.setIncomingAndReceive();
            while(received<2){short next=apdu.receiveBytes((short)(5+received));if(next<=0)ISOException.throwIt((short)0x6700);received+=next;}
            if(received!=2)ISOException.throwIt((short)0x6700);
            rounds=(short)(((short)(b[5]&255)<<8)|(short)(b[6]&255));
            if(rounds<1||rounds>10000)ISOException.throwIt((short)0x6A80);
        }
        try{
            if(ins==0x20)run(test);
            else{prepare();crypto.pbkdf2(BENCH_PIN,SALT,rounds,scratch);}
        }catch(CryptoException e){status=2;reason=e.getReason();}
        catch(SystemException e){status=3;reason=e.getReason();}
        catch(ISOException e){status=4;reason=e.getReason();}
        finally{if(crypto!=null)crypto.clear();}
        b[0]=1;b[1]=test;b[2]=status;putShort(b,(short)3,reason);
        short size=5;
        if(ins==0x21&&status==1){Util.arrayCopyNonAtomic(scratch,(short)0,b,(short)5,(short)32);size=37;}
        Util.arrayFillNonAtomic(scratch,(short)0,(short)scratch.length,(byte)0);
        apdu.setOutgoingAndSend((short)0,size);
    }
}
