package vn.transport.card;

import javacard.framework.*;
import javacard.security.*;
import javacardx.crypto.Cipher;

/** P1 instrumentation only. Compiled into an ignored test CAP, never a product class. */
final class CardStorageBudget {
    private final byte[] input,mac;
    private final Cipher ecb;
    private final OwnerPIN pin;
    private MessageDigest sha;
    private Cipher cbc;
    private AESKey enc,keyMac,systemEnc,systemMac;
    private byte[] reserve,root;
    private byte[] profileSlots,photoSlots,financeSlots,walletSlots,travelSlots,creditSlots,maintenanceSlots,counterSlots,manifestSlots,pinSlots,systemSlot;
    private byte active;
    private final short benchmarkRounds;
    private static final byte[] AES={0x2b,0x7e,0x15,0x16,0x28,(byte)0xae,(byte)0xd2,(byte)0xa6,(byte)0xab,(byte)0xf7,0x15,(byte)0x88,0x09,(byte)0xcf,0x4f,0x3c};
    private static final byte[] BLOCK={0x6b,(byte)0xc1,(byte)0xbe,(byte)0xe2,0x2e,0x40,(byte)0x9f,(byte)0x96,(byte)0xe9,0x3d,0x7e,0x11,0x73,(byte)0x93,0x17,0x2a};
    private static final byte[] OLD={49,50,51,52,53,54},NEW={54,53,52,51,50,49};
    private static final byte[] DOMAIN={'T','R','E','C',1,0,0,0},HANDLE={16,17,18,19,20,21,22,23,24,25,26,27,28,29,30,31};
    CardStorageBudget(byte[] incoming,byte[] creditWork,byte[] macWork,Cipher existingEcb,OwnerPIN owner,short rounds){
        if(incoming==null||creditWork==null||macWork==null||existingEcb==null)ISOException.throwIt((short)0x6985);
        input=incoming;mac=macWork;ecb=existingEcb;pin=owner;benchmarkRounds=rounds;
    }
    private void put(byte[] b,short at,short value){b[at]=(byte)(value>>8);b[(short)(at+1)]=(byte)value;}
    short run(APDU apdu,short length){
        if(length!=1)ISOException.throwIt((short)0x6700);
        byte action=input[0],status=1;short reason=0,count=0;byte[] b=apdu.getBuffer();
        try{
            if(action==1)sha=MessageDigest.getInstance((byte)4,false);
            else if(action==2)cbc=Cipher.getInstance(Cipher.ALG_AES_BLOCK_128_CBC_NOPAD,false);
            else if(action==3)enc=(AESKey)KeyBuilder.buildKey(KeyBuilder.TYPE_AES_TRANSIENT_DESELECT,KeyBuilder.LENGTH_AES_128,false);
            else if(action==4)keyMac=(AESKey)KeyBuilder.buildKey(KeyBuilder.TYPE_AES_TRANSIENT_DESELECT,KeyBuilder.LENGTH_AES_128,false);
            else if(action==5)systemEnc=(AESKey)KeyBuilder.buildKey(KeyBuilder.TYPE_AES,KeyBuilder.LENGTH_AES_128,false);
            else if(action==6)systemMac=(AESKey)KeyBuilder.buildKey(KeyBuilder.TYPE_AES,KeyBuilder.LENGTH_AES_128,false);
            else if(action==7){
                enc.setKey(AES,(short)0);keyMac.setKey(AES,(short)0);systemEnc.setKey(AES,(short)0);systemMac.setKey(AES,(short)0);
                sha.doFinal(BLOCK,(short)0,(short)16,b,(short)8);
                cbc.init(enc,Cipher.MODE_ENCRYPT,AES,(short)0,(short)16);cbc.doFinal(BLOCK,(short)0,(short)16,b,(short)8);
                cbc.init(enc,Cipher.MODE_DECRYPT,AES,(short)0,(short)16);cbc.doFinal(b,(short)8,(short)16,b,(short)32);
                cbc.init(systemEnc,Cipher.MODE_ENCRYPT,AES,(short)0,(short)16);cbc.doFinal(BLOCK,(short)0,(short)16,b,(short)8);
                cbc.init(systemEnc,Cipher.MODE_DECRYPT,AES,(short)0,(short)16);cbc.doFinal(b,(short)8,(short)16,b,(short)32);
                ecb.init(keyMac,Cipher.MODE_ENCRYPT);ecb.doFinal(BLOCK,(short)0,(short)16,b,(short)8);
                ecb.init(systemMac,Cipher.MODE_ENCRYPT);ecb.doFinal(BLOCK,(short)0,(short)16,b,(short)8);
            }else if(action==8){
                // APDU tail models live raw K while incoming is the PBKDF2 workspace.
                Util.arrayFillNonAtomic(b,(short)224,(short)32,(byte)0x5A);
                pbkdf2(benchmarkRounds);Util.arrayCopyNonAtomic(input,(short)150,b,(short)8,(short)32);count=32;
                for(short i=224;i<256;i++)if(b[i]!=(byte)0x5A)ISOException.throwIt((short)0x6F01);
                Util.arrayFillNonAtomic(b,(short)224,(short)32,(byte)0);
            }else if(action==9){
                for(short i=0;i<176;i++)input[i]=(byte)i;
                Util.arrayFillNonAtomic(input,(short)176,(short)16,(byte)16);
                enc.setKey(AES,(short)0);cbc.init(enc,Cipher.MODE_ENCRYPT,AES,(short)0,(short)16);
                count=cbc.doFinal(input,(short)0,(short)192,b,(short)8);
            }else if(action==10){cmac();Util.arrayCopyNonAtomic(mac,(short)16,b,(short)8,(short)16);count=16;}
            else if(action==11){
                for(short i=0;i<32;i++)input[i]=(byte)(0xA0+i);
                Util.arrayFillNonAtomic(input,(short)32,(short)16,(byte)16);
                cbc.init(systemEnc,Cipher.MODE_ENCRYPT,AES,(short)0,(short)16);count=cbc.doFinal(input,(short)0,(short)48,b,(short)8);
            }else if(action==12){
                // Reserve the complete proposed ciphertext banks in EEPROM (9392 payload bytes).
                profileSlots=new byte[512];photoSlots=new byte[6144];financeSlots=new byte[416];walletSlots=new byte[192];
                travelSlots=new byte[448];creditSlots=new byte[352];maintenanceSlots=new byte[384];counterSlots=new byte[352];
                manifestSlots=new byte[192];pinSlots=new byte[224];systemSlot=new byte[112];root=new byte[64];
            }else if(action==13){
                pin.update(OLD,(short)0,(byte)6);Util.arrayFillNonAtomic(input,(short)0,(short)64,(byte)0x5A);
                JCSystem.beginTransaction();
                try{pin.update(NEW,(short)0,(byte)6);Util.arrayCopy(input,(short)0,root,(short)0,(short)64);active=1;put(b,(short)8,JCSystem.getUnusedCommitCapacity());JCSystem.abortTransaction();}
                catch(RuntimeException failure){if(JCSystem.getTransactionDepth()!=0)JCSystem.abortTransaction();throw failure;}
                if(active!=0||!pin.check(OLD,(short)0,(byte)6))ISOException.throwIt((short)0x6F02);
                for(short i=0;i<64;i++)if(root[i]!=0)ISOException.throwIt((short)0x6F02);
                pin.reset();count=2;
            }else if(action==14){reserve=JCSystem.makeTransientByteArray((short)64,JCSystem.CLEAR_ON_DESELECT);}
            else if(action==15){if(enc.isInitialized()||keyMac.isInitialized())ISOException.throwIt((short)0x6F03);}
            else if(action==16){
                Util.arrayFillNonAtomic(b,(short)0,(short)32,(byte)0);b[0]=1;b[1]=2;b[2]=1;
                put(b,(short)6,(short)1);put(b,(short)10,(short)12);put(b,(short)12,(short)176);put(b,(short)14,(short)192);Util.arrayCopyNonAtomic(HANDLE,(short)0,b,(short)16,(short)16);
                Util.arrayCopyNonAtomic(AES,(short)0,b,(short)32,(short)16);
                for(short i=0;i<176;i++)input[i]=(byte)i;
                Util.arrayFillNonAtomic(input,(short)176,(short)16,(byte)16);
                cbc.init(enc,Cipher.MODE_ENCRYPT,b,(short)32,(short)16);cbc.doFinal(input,(short)0,(short)192,b,(short)48);
                cmacStart();short filled=cmacUpdate(DOMAIN,(short)0,(short)8,(short)0);filled=cmacUpdate(HANDLE,(short)0,(short)16,filled);filled=cmacUpdate(b,(short)0,(short)240,filled);cmacFinish(filled);
                Util.arrayCopyNonAtomic(mac,(short)16,b,(short)240,(short)16);
                sha.doFinal(b,(short)0,(short)256,input,(short)0);Util.arrayCopyNonAtomic(input,(short)0,b,(short)8,(short)32);count=32;
            }else if(action==17){
                Util.arrayFillNonAtomic(input,(short)0,(short)255,(byte)0x5A);Util.arrayFillNonAtomic(mac,(short)0,(short)48,(byte)0x5A);
                ISOException.throwIt((short)0x6982);
            }
            else ISOException.throwIt((short)0x6A86);
        }catch(CryptoException failure){status=2;reason=failure.getReason();}
        catch(SystemException failure){status=3;reason=failure.getReason();}
        catch(ISOException failure){status=4;reason=failure.getReason();}
        finally{Util.arrayFillNonAtomic(input,(short)0,(short)input.length,(byte)0);Util.arrayFillNonAtomic(mac,(short)0,(short)mac.length,(byte)0);if(sha!=null)sha.reset();}
        b[0]=action;b[1]=status;put(b,(short)2,reason);put(b,(short)4,JCSystem.getAvailableMemory(JCSystem.MEMORY_TYPE_TRANSIENT_DESELECT));put(b,(short)6,JCSystem.getUnusedCommitCapacity());
        return (short)(8+count);
    }
    private void hmac(short message,short length,short target){
        Util.arrayFillNonAtomic(input,(short)22,(short)64,(byte)0x36);
        for(short i=0;i<6;i++)input[(short)(22+i)]^=input[i];
        sha.reset();sha.update(input,(short)22,(short)64);sha.doFinal(input,message,length,input,(short)86);
        for(short i=22;i<86;i++)input[i]^=(byte)(0x36^0x5C);
        sha.update(input,(short)22,(short)64);sha.doFinal(input,(short)86,(short)32,input,target);
    }
    private void pbkdf2(short rounds){
        Util.arrayCopyNonAtomic(OLD,(short)0,input,(short)0,(short)6);
        for(short i=0;i<16;i++){input[(short)(6+i)]=(byte)i;input[(short)(182+i)]=(byte)i;}
        Util.arrayFillNonAtomic(input,(short)198,(short)4,(byte)0);input[201]=1;
        hmac((short)182,(short)20,(short)118);Util.arrayCopyNonAtomic(input,(short)118,input,(short)150,(short)32);
        for(short n=1;n<rounds;n++){hmac((short)118,(short)32,(short)118);for(short i=0;i<32;i++)input[(short)(150+i)]^=input[(short)(118+i)];}
    }
    private void cmac(){
        cmacStart();cmacFinish(cmacUpdate(BLOCK,(short)0,(short)16,(short)0));
    }
    private void cmacStart(){
        keyMac.setKey(AES,(short)0);ecb.init(keyMac,Cipher.MODE_ENCRYPT);
        Util.arrayFillNonAtomic(mac,(short)0,(short)48,(byte)0);ecb.doFinal(mac,(short)0,(short)16,mac,(short)0);
        doubleSubkey();
    }
    private void doubleSubkey(){
        short carry=0;for(short i=15;i>=0;i--){short v=(short)(mac[i]&255);mac[i]=(byte)((v<<1)|carry);carry=(short)(v>>7);}if(carry!=0)mac[15]^=(byte)0x87;
    }
    private void macBlock(){
        for(short i=0;i<16;i++)mac[(short)(32+i)]^=mac[(short)(16+i)];
        ecb.doFinal(mac,(short)32,(short)16,mac,(short)16);
    }
    private short cmacUpdate(byte[] bytes,short at,short length,short filled){
        for(short i=0;i<length;i++){if(filled==16){macBlock();filled=0;}mac[(short)(32+filled++)]=bytes[(short)(at+i)];}return filled;
    }
    private void cmacFinish(short filled){
        if(filled!=16){mac[(short)(32+filled++)]=(byte)0x80;while(filled<16)mac[(short)(32+filled++)]=0;doubleSubkey();}
        for(short i=0;i<16;i++)mac[(short)(32+i)]^=mac[i];macBlock();
    }
}
