package vn.transport.card;
import javacard.framework.*;
/** Financial records3..8. Only ciphertext and technical publication roots persist here. */
final class CardFinancialStore {
    private final EncryptedRecordStore records;
    private final byte[] state0=new byte[208],state1=new byte[208],wallet0=new byte[96],wallet1=new byte[96],travel0=new byte[224],travel1=new byte[224];
    private final byte[] credit0=new byte[176],credit1=new byte[176],maintenance0=new byte[192],maintenance1=new byte[192],counter0=new byte[176],counter1=new byte[176];
    private final short[] generations=new short[6];
    private byte active;
    CardFinancialStore(EncryptedRecordStore store){records=store;}
    private short index(byte type){if(type<3||type>8)ISOException.throwIt((short)0x6984);return (short)(type-3);}
    private byte[] bank(byte type,boolean next){short bit=(short)(1<<index(type));boolean second=(active&bit)!=0;if(next)second=!second;
        return type==3?(second?state1:state0):type==4?(second?wallet1:wallet0):type==5?(second?travel1:travel0):type==6?(second?credit1:credit0):type==7?(second?maintenance1:maintenance0):(second?counter1:counter0);
    }
    private short length(byte type){return type==3?(short)96:type==4?(short)31:type==5?(short)144:type==6?(short)96:type==7?(short)127:(short)106;}
    boolean has(byte type){return generations[index(type)]!=0;}
    void stage(byte type,byte[] uuid,short uuidAt,byte[] work){
        short generation=(short)(generations[index(type)]+1);if(generation==0)ISOException.throwIt((short)0x6985);
        records.write(bank(type,true),(short)0,type,generation,uuid,uuidAt,(short)0,(short)1,work,length(type));
    }
    void publish(byte type){if(JCSystem.getTransactionDepth()==0)ISOException.throwIt((short)0x6985);short at=index(type);generations[at]++;active^=(byte)(1<<at);}
    void verify(byte type){short generation=generations[index(type)];if(generation==0)ISOException.throwIt((short)0x6984);byte[] data=bank(type,false);
        // Generation/type/handle are rooted; UUID is authenticated by the same full-record MAC.
        records.verify(data,(short)0,type,generation,data,(short)16,(short)0,(short)1,length(type));
    }
    byte value(byte type,short at){return records.value(bank(type,false),at);}
    void copy(byte type,short from,byte[] out,short at,short size){if(from<0||size<0||(short)(from+size)>length(type))ISOException.throwIt((short)0x6984);records.copy(bank(type,false),from,out,at,size);}
    boolean equals(byte type,short from,byte[] expected,short at,short size){verify(type);short difference=0;for(short i=0;i<size;i++)difference|=(short)(value(type,(short)(from+i))^expected[(short)(at+i)]);return difference==0;}
}
