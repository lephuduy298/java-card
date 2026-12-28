package vn.transport.card;
import javacard.framework.*;
import javacard.security.*;
import javacardx.crypto.Cipher;

/** Internal storage keys. No APDU dispatch or retained APDU reference. */
final class CardKeyStore {
    private final byte[] input,mac,identity;
    private final byte[] pin0=new byte[112],pin1=new byte[112],system=new byte[112];
    private AESKey enc,tag,systemEnc,systemTag;
    private Cipher cbc;
    private final Cipher ecb;
    private MessageDigest sha;
    private final RandomData random;
    private byte active;
    private short generation;
    private static final byte[] DOMAIN={'T','K','E','Y',1,0,0,0};
    private static final byte[] RECORD_DOMAIN={'T','R','E','C',1,0,0,0};
    CardKeyStore(byte[] scratch,byte[] macScratch,byte[] cardIdentity,Cipher sharedEcb,RandomData rng){
        input=scratch;mac=macScratch;identity=cardIdentity;ecb=sharedEcb;random=rng;
    }
    void prepare(){
        if(sha==null)sha=MessageDigest.getInstance((byte)4,false);
        if(cbc==null)cbc=Cipher.getInstance(Cipher.ALG_AES_BLOCK_128_CBC_NOPAD,false);
        if(enc==null)enc=(AESKey)KeyBuilder.buildKey(KeyBuilder.TYPE_AES_TRANSIENT_DESELECT,KeyBuilder.LENGTH_AES_128,false);
        if(tag==null)tag=(AESKey)KeyBuilder.buildKey(KeyBuilder.TYPE_AES_TRANSIENT_DESELECT,KeyBuilder.LENGTH_AES_128,false);
        if(systemEnc==null)systemEnc=(AESKey)KeyBuilder.buildKey(KeyBuilder.TYPE_AES,KeyBuilder.LENGTH_AES_128,false);
        if(systemTag==null)systemTag=(AESKey)KeyBuilder.buildKey(KeyBuilder.TYPE_AES,KeyBuilder.LENGTH_AES_128,false);
    }
    private byte[] selected(){return active==0?pin0:pin1;}
    private byte[] inactive(){return active==0?pin1:pin0;}
    boolean unlocked(){return enc!=null&&tag!=null&&enc.isInitialized()&&tag.isInitialized();}
    /** Internal handlers only; never validates OwnerPIN. Does not overwrite incoming. */
    void openSystem(){
        if(unlocked())return;
        try{
            validate(system,(byte)2,(short)1);authenticate(system,systemTag,identity);short difference=0;
            for(short i=0;i<16;i++)difference|=(short)(mac[(short)(16+i)]^system[(short)(96+i)]);require(difference==0);
            cbc.init(systemEnc,Cipher.MODE_DECRYPT,system,(short)32,(short)16);require(cbc.doFinal(system,(short)48,(short)48,mac,(short)0)==48);
            difference=0;for(short i=32;i<48;i++)difference|=(short)(mac[i]^16);require(difference==0);
            enc.setKey(mac,(short)0);tag.setKey(mac,(short)16);
        }catch(RuntimeException failure){clear();throw failure;}
        finally{Util.arrayFillNonAtomic(mac,(short)0,(short)48,(byte)0);}
    }
    void recordIv(byte[] output,short at){random.generateData(output,at,(short)16);}
    void recordEncrypt(byte[] plain,short length,byte[] record,short at){cbc.init(enc,Cipher.MODE_ENCRYPT,record,(short)(at+32),(short)16);require(cbc.doFinal(plain,(short)0,length,record,(short)(at+48))==length);}
    void recordDecrypt(byte[] record,short at,short length,byte[] out){cbc.init(enc,Cipher.MODE_DECRYPT,record,(short)(at+32),(short)16);require(cbc.doFinal(record,(short)(at+48),length,out,(short)0)==length);}
    byte recordByte(byte[] record,short at,short index){
        short block=(short)(index/16),iv=block==0?(short)(at+32):(short)(at+32+block*16);
        cbc.init(enc,Cipher.MODE_DECRYPT,record,iv,(short)16);require(cbc.doFinal(record,(short)(at+48+block*16),(short)16,mac,(short)0)==16);
        byte value=mac[(short)(index%16)];Util.arrayFillNonAtomic(mac,(short)0,(short)48,(byte)0);return value;
    }
    void recordCopy(byte[] record,short from,byte[] out,short at,short length){
        try{short copied=0;while(copied<length){short index=(short)(from+copied),block=(short)(index/16),within=(short)(index%16),take=(short)(16-within);if(take>(short)(length-copied))take=(short)(length-copied);
            cbc.init(enc,Cipher.MODE_DECRYPT,record,block==0?(short)32:(short)(32+block*16),(short)16);require(cbc.doFinal(record,(short)(48+block*16),(short)16,mac,(short)0)==16);
            Util.arrayCopyNonAtomic(mac,within,out,(short)(at+copied),take);copied+=take;
        }}finally{Util.arrayFillNonAtomic(mac,(short)0,(short)48,(byte)0);}
    }
    void recordTag(byte[] record,short at,short length,boolean write){
        ecb.init(tag,Cipher.MODE_ENCRYPT);Util.arrayFillNonAtomic(mac,(short)0,(short)48,(byte)0);ecb.doFinal(mac,(short)0,(short)16,mac,(short)0);twice();
        short filled=feed(RECORD_DOMAIN,(short)0,(short)8,(short)0);filled=feed(identity,(short)0,(short)16,filled);filled=feed(record,at,length,filled);
        if(filled!=16){mac[(short)(32+filled++)]=(byte)0x80;while(filled<16)mac[(short)(32+filled++)]=0;twice();}
        for(short i=0;i<16;i++)mac[(short)(32+i)]^=mac[i];block();
        short difference=0;
        if(write)Util.arrayCopyNonAtomic(mac,(short)16,record,(short)(at+length),(short)16);
        else for(short i=0;i<16;i++)difference|=(short)(mac[(short)(16+i)]^record[(short)(at+length+i)]);
        Util.arrayFillNonAtomic(mac,(short)0,(short)48,(byte)0);require(difference==0);
    }
    /** Erase superseded or aborted envelopes after publication, and on recovery SELECT. */
    void discardInactive(){
        if(JCSystem.getTransactionDepth()!=0)return;
        if(generation==0){erase(pin0);erase(pin1);erase(system);}else erase(inactive());
    }
    private void erase(byte[] slot){for(short i=0;i<112;i++)if(slot[i]!=0){Util.arrayFillNonAtomic(slot,(short)0,(short)112,(byte)0);return;}}
    private void require(boolean condition){if(!condition)ISOException.throwIt((short)0x6984);}
    private void backup(byte[] work,short length){if(work.length<256||length>224)ISOException.throwIt((short)0x6A84);Util.arrayCopyNonAtomic(input,(short)0,work,(short)0,length);}
    private void restore(byte[] work,short length){Util.arrayFillNonAtomic(input,(short)0,(short)255,(byte)0);Util.arrayCopyNonAtomic(work,(short)0,input,(short)0,length);Util.arrayFillNonAtomic(work,(short)0,(short)256,(byte)0);Util.arrayFillNonAtomic(mac,(short)0,(short)48,(byte)0);sha.reset();}
    void clear(){if(enc!=null)enc.clearKey();if(tag!=null)tag.clearKey();Util.arrayFillNonAtomic(mac,(short)0,(short)48,(byte)0);if(sha!=null)sha.reset();}
    void create(byte[] work,short length,short pinOffset){
        require(generation==0);backup(work,length);
        try{
            random.generateData(work,(short)224,(short)32);
            random.generateData(input,(short)0,(short)32);systemEnc.setKey(input,(short)0);systemTag.setKey(input,(short)16);
            header(system,(byte)2,(short)1);wrap(system,systemEnc,systemTag,work,work);
            header(pin0,(byte)1,(short)1);derive(work,pinOffset,pin0);wrap(pin0,enc,tag,work,work);
        }finally{clear();restore(work,length);}
    }
    /** Call in the same transaction as issuance/PIN publication. */
    void publishInitial(){require(generation==0&&JCSystem.getTransactionDepth()!=0);active=0;generation=1;}
    void openPin(byte[] work){
        require(generation>0);backup(work,(short)6);
        try{byte[] envelope=selected();validate(envelope,(byte)1,generation);derive(work,(short)0,envelope);open(envelope,enc,tag);}
        catch(RuntimeException failure){clear();throw failure;}
        finally{restore(work,(short)6);}
    }
    void preparePin(byte[] work,short length,short pinOffset,boolean administrative){
        require(generation>0);if(generation==32767)ISOException.throwIt((short)0x6985);backup(work,length);
        try{
            if(administrative){validate(system,(byte)2,(short)1);open(system,systemEnc,systemTag);}
            require(enc.isInitialized()&&tag.isInitialized());
            enc.getKey(work,(short)224);tag.getKey(work,(short)240);
            byte[] next=inactive();header(next,(byte)1,(short)(generation+1));derive(work,pinOffset,next);wrap(next,enc,tag,work,identity);
        }finally{clear();restore(work,length);}
    }
    /** Must share the OwnerPIN/result transaction. Inactive envelope was written first. */
    void publishPin(){require(JCSystem.getTransactionDepth()!=0);active=(byte)(1-active);generation++;}
    private void header(byte[] out,byte kind,short version){
        Util.arrayFillNonAtomic(out,(short)0,(short)112,(byte)0);out[0]=1;out[1]=kind;out[2]=1;out[3]=kind==1?(byte)1:(byte)0;
        out[6]=(byte)(version>>8);out[7]=(byte)version;out[13]=32;out[15]=48;
        if(kind==1){out[10]=0x27;out[11]=0x10;random.generateData(out,(short)16,(short)16);}
        random.generateData(out,(short)32,(short)16);
    }
    private void validate(byte[] data,byte kind,short version){
        require(data[0]==1&&data[1]==kind&&data[2]==1&&data[3]==(kind==1?1:0));
        require(data[4]==0&&data[5]==0&&data[6]==(byte)(version>>8)&&data[7]==(byte)version);
        require(data[8]==0&&data[9]==0&&data[10]==(kind==1?(byte)0x27:0)&&data[11]==(kind==1?(byte)0x10:0));
        require(data[12]==0&&data[13]==32&&data[14]==0&&data[15]==48);
        if(kind==2)for(short i=16;i<32;i++)require(data[i]==0);
    }
    private void wrap(byte[] out,AESKey encryption,AESKey authentication,byte[] work,byte[] handle){
        Util.arrayCopyNonAtomic(work,(short)224,input,(short)0,(short)32);Util.arrayFillNonAtomic(input,(short)32,(short)16,(byte)16);
        cbc.init(encryption,Cipher.MODE_ENCRYPT,out,(short)32,(short)16);require(cbc.doFinal(input,(short)0,(short)48,out,(short)48)==48);
        authenticate(out,authentication,handle);Util.arrayCopyNonAtomic(mac,(short)16,out,(short)96,(short)16);
    }
    private void open(byte[] envelope,AESKey encryption,AESKey authentication){
        authenticate(envelope,authentication,identity);short difference=0;
        for(short i=0;i<16;i++)difference|=(short)(mac[(short)(16+i)]^envelope[(short)(96+i)]);require(difference==0);
        cbc.init(encryption,Cipher.MODE_DECRYPT,envelope,(short)32,(short)16);require(cbc.doFinal(envelope,(short)48,(short)48,input,(short)0)==48);
        difference=0;for(short i=32;i<48;i++)difference|=(short)(input[i]^16);require(difference==0);
        enc.setKey(input,(short)0);tag.setKey(input,(short)16);
    }
    private void hmac(short message,short length){
        Util.arrayFillNonAtomic(input,(short)22,(short)64,(byte)0x36);for(short i=0;i<6;i++)input[(short)(22+i)]^=input[i];
        sha.reset();sha.update(input,(short)22,(short)64);sha.doFinal(input,message,length,input,(short)86);
        for(short i=22;i<86;i++)input[i]^=(byte)(0x36^0x5C);
        sha.update(input,(short)22,(short)64);sha.doFinal(input,(short)86,(short)32,input,(short)118);
    }
    private void derive(byte[] work,short pinOffset,byte[] envelope){
        Util.arrayCopyNonAtomic(work,pinOffset,input,(short)0,(short)6);
        Util.arrayCopyNonAtomic(envelope,(short)16,input,(short)6,(short)16);Util.arrayCopyNonAtomic(envelope,(short)16,input,(short)182,(short)16);
        Util.arrayFillNonAtomic(input,(short)198,(short)4,(byte)0);input[201]=1;
        hmac((short)182,(short)20);Util.arrayCopyNonAtomic(input,(short)118,input,(short)150,(short)32);
        for(short n=1;n<10000;n++){hmac((short)118,(short)32);for(short i=0;i<32;i++)input[(short)(150+i)]^=input[(short)(118+i)];}
        enc.setKey(input,(short)150);tag.setKey(input,(short)166);
    }
    private void twice(){short carry=0;for(short i=15;i>=0;i--){short value=(short)(mac[i]&255);mac[i]=(byte)((value<<1)|carry);carry=(short)(value>>7);}if(carry!=0)mac[15]^=(byte)0x87;}
    private void block(){for(short i=0;i<16;i++)mac[(short)(32+i)]^=mac[(short)(16+i)];ecb.doFinal(mac,(short)32,(short)16,mac,(short)16);}
    private short feed(byte[] bytes,short at,short length,short filled){for(short i=0;i<length;i++){if(filled==16){block();filled=0;}mac[(short)(32+filled++)]=bytes[(short)(at+i)];}return filled;}
    private void authenticate(byte[] envelope,AESKey key,byte[] handle){
        ecb.init(key,Cipher.MODE_ENCRYPT);Util.arrayFillNonAtomic(mac,(short)0,(short)48,(byte)0);ecb.doFinal(mac,(short)0,(short)16,mac,(short)0);twice();
        short filled=feed(DOMAIN,(short)0,(short)8,(short)0);filled=feed(handle,(short)0,(short)16,filled);filled=feed(envelope,(short)0,(short)96,filled);
        if(filled!=16){mac[(short)(32+filled++)]=(byte)0x80;while(filled<16)mac[(short)(32+filled++)]=0;twice();}
        for(short i=0;i<16;i++)mac[(short)(32+i)]^=mac[i];block();
    }
}
