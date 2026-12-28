package vn.transport.card;
import javacard.framework.*;
/** P1 v1 records. Plaintext is accepted/output only through caller-owned transient RAM. */
final class EncryptedRecordStore {
    private final CardKeyStore keys;
    EncryptedRecordStore(CardKeyStore keyStore){keys=keyStore;}
    private void require(boolean condition){if(!condition)ISOException.throwIt((short)0x6984);}
    private short number(byte[] data,short at){return Util.getShort(data,at);}
    void write(byte[] bank,short at,byte type,short generation,byte[] uuid,short uuidAt,short index,short count,byte[] plain,short length){
        require(length>=0&&length<=180&&generation!=0&&index>=0&&count>0&&index<count);
        short cipher=(short)((length/16+1)*16);require(at>=0&&(short)(at+64+cipher)<=bank.length&&plain.length>=cipher);
        try{
            keys.openSystem();Util.arrayFillNonAtomic(bank,at,capacity(type),(byte)0);
            bank[at]=1;bank[(short)(at+1)]=type;bank[(short)(at+2)]=1;Util.setShort(bank,(short)(at+6),generation);
            Util.setShort(bank,(short)(at+8),index);Util.setShort(bank,(short)(at+10),count);Util.setShort(bank,(short)(at+12),length);Util.setShort(bank,(short)(at+14),cipher);
            Util.arrayCopyNonAtomic(uuid,uuidAt,bank,(short)(at+16),(short)16);keys.recordIv(bank,(short)(at+32));
            Util.arrayFillNonAtomic(plain,length,(short)(cipher-length),(byte)(cipher-length));keys.recordEncrypt(plain,cipher,bank,at);keys.recordTag(bank,at,(short)(48+cipher),true);
        }finally{Util.arrayFillNonAtomic(plain,(short)0,(short)192,(byte)0);}
    }
    short verify(byte[] bank,short at,byte type,short generation,byte[] uuid,short uuidAt,short index,short count,short expectedLength){
        keys.openSystem();require(at>=0&&(short)(at+80)<=bank.length);
        require(bank[at]==1&&bank[(short)(at+1)]==type&&bank[(short)(at+2)]==1&&bank[(short)(at+3)]==0&&bank[(short)(at+4)]==0&&bank[(short)(at+5)]==0);
        short length=number(bank,(short)(at+12)),cipher=number(bank,(short)(at+14));
        require(number(bank,(short)(at+6))==generation&&generation!=0&&number(bank,(short)(at+8))==index&&number(bank,(short)(at+10))==count);
        require(length==expectedLength&&length>=0&&length<=180&&cipher==(short)((length/16+1)*16)&&(short)(at+64+cipher)<=bank.length);
        short difference=0;for(short i=0;i<16;i++)difference|=(short)(bank[(short)(at+16+i)]^uuid[(short)(uuidAt+i)]);require(difference==0);
        keys.recordTag(bank,at,(short)(48+cipher),false);
        difference=0;for(short i=length;i<cipher;i++)difference|=(short)(keys.recordByte(bank,at,i)^(byte)(cipher-length));require(difference==0);
        return length;
    }
    void read(byte[] bank,short at,byte type,short generation,byte[] uuid,short uuidAt,short index,short count,short length,byte[] out){
        try{verify(bank,at,type,generation,uuid,uuidAt,index,count,length);keys.recordDecrypt(bank,at,(short)((length/16+1)*16),out);Util.arrayFillNonAtomic(out,length,(short)(192-length),(byte)0);}
        catch(RuntimeException failure){Util.arrayFillNonAtomic(out,(short)0,(short)192,(byte)0);throw failure;}
    }
    /** Call only after verify, before any persistent record write. */
    byte value(byte[] bank,short index){return keys.recordByte(bank,(short)0,index);}
    static short capacity(byte type){return type==3?(short)208:type==4||type==9?(short)96:type==5?(short)224:type==6||type==8?(short)176:type==7?(short)192:(short)256;}
    void copy(byte[] bank,short from,byte[] out,short at,short length){keys.recordCopy(bank,from,out,at,length);}
}
