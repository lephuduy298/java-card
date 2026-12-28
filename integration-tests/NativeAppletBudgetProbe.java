import java.nio.file.*;
import java.util.*;
import javax.smartcardio.CommandAPDU;
import apdu4j.core.*;
import pro.javacard.capfile.*;
import pro.javacard.gp.*;
import pro.javacard.gp.keys.PlaintextKeys;

/** Memory instrumentation is compiled into an ignored test CAP, never into production sources. */
public final class NativeAppletBudgetProbe {
    private static int number(byte[] data,int at){return ((data[at]&255)<<8)|(data[at+1]&255);}
    private static byte[] command(NativeJcvmT0 card,int ins,byte[] body,int sw)throws Exception{
        var reply=card.transmit(body.length==0?new CommandAPDU(0x80,ins,0,0,256):new CommandAPDU(0x80,ins,0,0,body,256));
        if(reply.getSW()!=sw)throw new IllegalStateException("P2 INS="+Integer.toHexString(ins)+" expected="+Integer.toHexString(sw)+" actual="+Integer.toHexString(reply.getSW()));return reply.getData();
    }
    private static byte[] debug(NativeJcvmT0 card,int... values)throws Exception{byte[] body=new byte[values.length];for(int i=0;i<values.length;i++)body[i]=(byte)values[i];return command(card,0x2F,body,0x9000);}
    private static void assertEqual(byte[] a,byte[] b,String label){if(!Arrays.equals(a,b))throw new IllegalStateException(label);}
    private static byte[] pin(String value){return value.getBytes(java.nio.charset.StandardCharsets.US_ASCII);}
    private static byte[] openPinEnvelope(byte[] envelope,String pin,byte[] binding)throws Exception{
        if(envelope.length!=112||java.nio.ByteBuffer.wrap(envelope).getInt(8)!=10000)throw new IllegalStateException("P2 envelope rounds/length");
        var spec=new javax.crypto.spec.PBEKeySpec(pin.toCharArray(),Arrays.copyOfRange(envelope,16,32),10000,256);byte[] keys=javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();spec.clearPassword();
        try{
            byte[] message=java.nio.ByteBuffer.allocate(120).put(new byte[]{'T','K','E','Y',1,0,0,0}).put(binding,0,16).put(envelope,0,96).array();assertEqual(cmac(Arrays.copyOfRange(keys,16,32),message),Arrays.copyOfRange(envelope,96,112),"P2 independent envelope tag");
            var cipher=javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding");cipher.init(javax.crypto.Cipher.DECRYPT_MODE,new javax.crypto.spec.SecretKeySpec(Arrays.copyOf(keys,16),"AES"),new javax.crypto.spec.IvParameterSpec(envelope,32,16));return cipher.doFinal(envelope,48,48);
        }finally{Arrays.fill(keys,(byte)0);}
    }
    private static byte[] change(long uuid,int revision,String pin){return java.nio.ByteBuffer.allocate(24).putLong(987).putLong(uuid).putShort((short)revision).put(pin(pin)).array();}
    private static void reset(NativeJcvmT0 card,byte[] enrollment,long uuid,int expected)throws Exception{
        byte[] context=command(card,0x87,new byte[0],0x9000),key=Arrays.copyOfRange(enrollment,32,48);
        byte[] content=cmac(key,new byte[]{'T','M','A','D',1,4,0,0});
        byte[] auth=java.nio.ByteBuffer.allocate(106).put(new byte[]{'T','M','A','P',1,4}).put(enrollment,0,16).putLong(321).putLong(uuid).put(context,2,2).putShort((short)0).put(content).put(new byte[16]).put(context,7,16).put(new byte[16]).array();
        command(card,0x88,java.nio.ByteBuffer.allocate(122).put(auth).put(cmac(key,auth)).array(),0x9000);Arrays.fill(key,(byte)0);command(card,0x8A,new byte[0],expected);
    }
    private static void adminAuthorize(NativeJcvmT0 card,byte[] enrollment,long uuid,int kind,byte[] data)throws Exception{
        byte[] context=command(card,0x87,new byte[0],0x9000),key=Arrays.copyOfRange(enrollment,32,48);
        byte[] content=cmac(key,java.nio.ByteBuffer.allocate(8+data.length).put(new byte[]{'T','M','A','D',1,(byte)kind}).putShort((short)data.length).put(data).array());
        byte[] auth=java.nio.ByteBuffer.allocate(106).put(new byte[]{'T','M','A','P',1,(byte)kind}).put(enrollment,0,16).putLong(654).putLong(uuid).put(context,2,2).putShort((short)data.length).put(content).put(new byte[16]).put(context,7,16).put(new byte[16]).array();
        command(card,0x88,java.nio.ByteBuffer.allocate(122).put(auth).put(cmac(key,auth)).array(),0x9000);Arrays.fill(key,(byte)0);
    }
    private static void adminPhotoChunks(NativeJcvmT0 card,byte[] data)throws Exception{for(int at=0;at<data.length;at+=220){int count=Math.min(220,data.length-at);command(card,0x8B,java.nio.ByteBuffer.allocate(count+2).putShort((short)at).put(data,at,count).array(),0x9000);}}
    private static void keyStore(NativeJcvmT0 card,byte[] aid,byte[] enrollment)throws Exception{
        byte[] init=java.nio.ByteBuffer.allocate(32+1+5+1+9+11).put(enrollment,0,32).put((byte)5).put(pin("DEMO1")).put((byte)9).put(pin("P2 native")).putShort((short)2000).put((byte)2).put((byte)29).put((byte)0).put(pin("123456")).array();
        debug(card,6);command(card,0x40,init,0x6581);if(command(card,0x10,new byte[0],0x9000)[1]!=0)throw new IllegalStateException("Issuance abort published card");assertEqual(debug(card,7),new byte[]{0,0,0,0},"Issuance key pointer rollback");
        command(card,0x40,init,0x9000);memory(card,"P2 issued actual key store");byte[] original=debug(card,1),system=debug(card,2),raw=openPinEnvelope(original,"123456",enrollment);if(raw.length!=32)throw new IllegalStateException("Random K32");
        command(card,0x20,pin("123456"),0x9000);assertEqual(debug(card,3),java.security.MessageDigest.getInstance("SHA-256").digest(raw),"PIN opens same random K");command(card,0x11,new byte[0],0x9000);if(debug(card,7)[0]!=0)throw new IllegalStateException("END_SESSION retained keys");
        command(card,0x20,pin("000000"),0x63C4);if(debug(card,7)[0]!=0)throw new IllegalStateException("Wrong PIN retained keys");
        command(card,0x20,pin("123456"),0x9000);if(card.transmit(new CommandAPDU(0x80,0x20,1,0,pin("123456"))).getSW()!=0x6A86)throw new IllegalStateException("Malformed VERIFY status");if(debug(card,7)[0]!=0)throw new IllegalStateException("Malformed VERIFY retained keys");command(card,0x30,new byte[0],0x6982);
        for(int offset:new int[]{0,1,2,3,4,7,8,11,12,15,16,31,32,47,48,80,95,96,111}){debug(card,4,offset);command(card,0x20,pin("123456"),0x6984);if(debug(card,7)[0]!=0)throw new IllegalStateException("Corrupt envelope retained keys");debug(card,4,offset);command(card,0x20,pin("123456"),0x9000);}
        debug(card,6);command(card,0x51,change(1,1,"654321"),0x6581);assertEqual(debug(card,1),original,"PIN abort kept active envelope");assertEqual(debug(card,8),new byte[112],"Aborted envelope erased");command(card,0x20,pin("123456"),0x9000);command(card,0x20,pin("654321"),0x63C4);
        command(card,0x20,pin("123456"),0x9000);command(card,0x51,change(1,1,"654321"),0x9000);assertEqual(openPinEnvelope(debug(card,1),"654321",enrollment),raw,"Change preserves K");assertEqual(debug(card,2),system,"Change preserves system envelope");assertEqual(debug(card,8),new byte[112],"Superseded envelope erased");byte[] receipt=command(card,0x14,new byte[0],0x9000);if(number(receipt,17)!=2)throw new IllegalStateException("PIN revision");
        command(card,0x20,pin("123456"),0x63C4);command(card,0x20,pin("654321"),0x9000);checked(card,new CommandAPDU(0,0xA4,4,0,aid));if(debug(card,7)[0]!=0)throw new IllegalStateException("Reselect retained keys");
        for(int tries=4;tries>=0;tries--)command(card,0x20,pin("000000"),0x63C0|tries);command(card,0x20,pin("654321"),0x6983);
        byte[] beforeReset=debug(card,1);debug(card,6);reset(card,enrollment,2,0x6581);assertEqual(debug(card,1),beforeReset,"Reset abort kept envelope");command(card,0x20,pin("654321"),0x6983);
        reset(card,enrollment,2,0x9000);assertEqual(openPinEnvelope(debug(card,1),"111111",enrollment),raw,"Reset preserves K");assertEqual(debug(card,2),system,"Reset preserves system envelope");byte[] proof=command(card,0x8D,new byte[0],0x9000);assertEqual(proof,command(card,0x8D,new byte[0],0x9000),"Lost reset ACK proof stable");
        command(card,0x20,pin("111111"),0x9000);command(card,0x30,new byte[0],0x6985);command(card,0x20,pin("111111"),0x9000);command(card,0x51,change(3,3,"111111"),0x6A80);command(card,0x20,pin("111111"),0x9000);command(card,0x51,change(3,3,"222222"),0x9000);assertEqual(openPinEnvelope(debug(card,1),"222222",enrollment),raw,"First-use change preserves K");
        debug(card,5,96);reset(card,enrollment,4,0x6984);debug(card,5,96);command(card,0x20,pin("222222"),0x9000);assertEqual(debug(card,3),java.security.MessageDigest.getInstance("SHA-256").digest(raw),"Recovery after invalid system envelope");command(card,0x11,new byte[0],0x9000);
        memory(card,"P2 final after change/reset/rollback/corruption");profilePhoto(card,aid,enrollment,raw);Arrays.fill(raw,(byte)0);Arrays.fill(enrollment,(byte)0);
        System.out.println("PASS P2 NATIVE: actual product key store; independent envelope CMAC/CBC; same K across change, blocked-PIN admin reset and first-use change; 19 corruptions; issuance/PIN/reset transaction rollback; lost reset ACK proof; wrong/locked PIN; mandatory change; END_SESSION/reselect clearing; no key values printed.");
    }
    private static byte[] persisted(NativeJcvmT0 card,int action,int offset,int size)throws Exception{byte[] result=new byte[size];for(int done=0;done<size;done+=128){int count=Math.min(128,size-done),at=offset+done;System.arraycopy(debug(card,action,at>>8,at&255,count),0,result,done,count);}return result;}
    private static void mutate(NativeJcvmT0 card,int kind,int offset)throws Exception{debug(card,24,kind,offset>>8,offset&255);}
    private static byte[] recordPlain(byte[] record,int type,byte[] raw,byte[] binding)throws Exception{
        int length=number(record,12),size=number(record,14);if(record[0]!=1||record[1]!=type||size!=(length/16+1)*16)throw new IllegalStateException("P3 record header");
        byte[] message=java.nio.ByteBuffer.allocate(72+size).put(new byte[]{'T','R','E','C',1,0,0,0}).put(binding,0,16).put(record,0,48+size).array();assertEqual(cmac(Arrays.copyOfRange(raw,16,32),message),Arrays.copyOfRange(record,48+size,64+size),"P3 independent record CMAC");
        var aes=javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding");aes.init(javax.crypto.Cipher.DECRYPT_MODE,new javax.crypto.spec.SecretKeySpec(Arrays.copyOf(raw,16),"AES"),new javax.crypto.spec.IvParameterSpec(record,32,16));byte[] value=aes.doFinal(record,48,size);if(value.length!=length)throw new IllegalStateException("P3 record length");return value;
    }
    private static byte[] financialRecord(NativeJcvmT0 card,int type)throws Exception{
        int size=type==3?208:type==4?96:type==5?224:type==7?192:176;byte[] result=new byte[size];
        for(int at=0;at<size;at+=128){int count=Math.min(128,size-at);System.arraycopy(debug(card,30,type,at>>8,at&255,count),0,result,at,count);}return result;
    }
    private static void financialMutate(NativeJcvmT0 card,int type,int offset)throws Exception{debug(card,31,type,offset>>8,offset&255);}
    private static void customerPin(NativeJcvmT0 card)throws Exception{command(card,0x20,pin("123456"),0x9000);}
    private static byte[] creditDemo(NativeJcvmT0 card,byte[] enrollment,int amount)throws Exception{
        byte[] context=command(card,0x80,new byte[0],0x9000),key=Arrays.copyOfRange(enrollment,32,48);
        byte[] body=java.nio.ByteBuffer.allocate(80).put(new byte[]{'T','P','U','P',1,1}).put(enrollment,0,16).putLong(12345).putLong(amount).put(context,2,2).put(context,4,4).putInt(amount).put(context,8,16).put(new byte[16]).array();
        byte[] proof=command(card,0x81,java.nio.ByteBuffer.allocate(96).put(body).put(cmac(key,body)).array(),0x9000);
        byte[] message=java.nio.ByteBuffer.allocate(112).put(body).put(proof,0,31).put((byte)0).array();message[3]='R';assertEqual(cmac(key,message),Arrays.copyOfRange(proof,111,127),"P4 credit proof/JCA");Arrays.fill(key,(byte)0);return proof;
    }
    private static byte[] signedPass(NativeJcvmT0 card,byte[] enrollment,long uuid,int scope,int price,boolean wallet)throws Exception{
        adminAuthorize(card,enrollment,uuid-1,5,new byte[0]);byte[] context=command(card,0x8E,new byte[0],0x9000);
        byte[] data=java.nio.ByteBuffer.allocate(40).putLong(654).putLong(uuid).put(context,3,2).put((byte)scope).putShort((short)2026).put((byte)12).put((byte)23).put((byte)(wallet?1:0)).putShort((short)2026).put((byte)12).put((byte)23).putInt(1).putInt(price).put(new byte[]{0,60,40,80}).array();
        adminAuthorize(card,enrollment,uuid,6,data);byte[] proof=command(card,0x8F,data,0x9000);assertEqual(proof,command(card,0x1A,new byte[0],0x9000),"P4 counter proof stable");return proof;
    }
    private static void financialDemo(NativeJcvmT0 card,byte[] enrollment)throws Exception{
        assertEqual(command(card,0x21,new byte[0],0x9000),new byte[]{1,1,0,0,7},"P5 native blank storage feature");command(card,0x21,new byte[]{1},0x6700);
        byte[] name=pin("Finance demo"),init=java.nio.ByteBuffer.allocate(32+1+5+1+name.length+11).put(enrollment,0,32).put((byte)5).put(pin("DEMO4")).put((byte)name.length).put(name).putShort((short)2000).put((byte)2).put((byte)29).put((byte)0).put(pin("123456")).array();
        command(card,0x40,init,0x9000);assertEqual(command(card,0x21,new byte[0],0x9000),new byte[]{1,1,1,1,7},"P5 native issued storage feature");byte[] raw=openPinEnvelope(debug(card,1),"123456",enrollment);
        memory(card,"P4 initialized");command(card,0x70,new byte[0],0x6982);byte[] credit=creditDemo(card,enrollment,600000);assertEqual(recordPlain(financialRecord(card,4),4,raw,enrollment),Arrays.copyOf(credit,31),"P4 encrypted wallet receipt");assertEqual(recordPlain(financialRecord(card,6),6,raw,enrollment),Arrays.copyOfRange(credit,31,127),"P4 encrypted credit authorization/proof");
        customerPin(card);byte[] wallet=command(card,0x70,new byte[0],0x9000);if(number(wallet,0)!=1||java.nio.ByteBuffer.wrap(wallet).getInt(2)!=600000)throw new IllegalStateException("P4 topup arithmetic");command(card,0x11,new byte[0],0x9000);
        byte[] proof=signedPass(card,enrollment,100,1,200000,true);if(java.nio.ByteBuffer.wrap(proof).getInt(35)!=400000)throw new IllegalStateException("P4 wallet pass fee");byte[] auth=recordPlain(financialRecord(card,8),8,raw,enrollment);int size=proof[0]&255;assertEqual(cmac(Arrays.copyOfRange(enrollment,32,48),auth),Arrays.copyOfRange(proof,size+1,size+17),"P4 encrypted counter authorization/JCA");
        byte[] trip1=java.nio.ByteBuffer.allocate(25).putLong(919).putLong(1).putShort((short)2).put((byte)1).put((byte)1).putShort((short)2026).put((byte)12).put((byte)22).put((byte)1).array();byte[] receipt=command(card,0x7E,trip1,0x9000);if(java.nio.ByteBuffer.wrap(receipt).getInt(34)!=392000)throw new IllegalStateException("P4 bus fare");
        byte[] trip2=java.nio.ByteBuffer.allocate(25).putLong(919).putLong(2).putShort((short)3).put((byte)2).put((byte)1).putShort((short)2026).put((byte)12).put((byte)23).put((byte)1).array();receipt=command(card,0x7E,trip2,0x9000);if(java.nio.ByteBuffer.wrap(receipt).getInt(34)!=377000)throw new IllegalStateException("P4 metro fare");assertEqual(receipt,command(card,0x7E,trip2,0x9000),"P4 exact UUID replay");assertEqual(Arrays.copyOf(recordPlain(financialRecord(card,5),5,raw,enrollment),49),Arrays.copyOf(receipt,49),"P4 encrypted travel receipt");
        proof=signedPass(card,enrollment,200,2,9999999,false);if(java.nio.ByteBuffer.wrap(proof).getInt(35)!=377000)throw new IllegalStateException("P4 cash pass changed wallet");
        byte[] user=java.nio.ByteBuffer.allocate(40).putLong(456).putLong(1).putShort((short)5).put((byte)3).putShort((short)2026).put((byte)12).put((byte)23).put((byte)1).putShort((short)2027).put((byte)1).put((byte)22).putInt(1).putInt(100000).put(new byte[]{0,60,40,80}).array();customerPin(card);command(card,0x7F,user,0x9000);
        customerPin(card);wallet=command(card,0x70,new byte[0],0x9000);if(number(wallet,0)!=6||java.nio.ByteBuffer.wrap(wallet).getInt(2)!=277000)throw new IllegalStateException("P4 user future pass arithmetic");byte[] state=recordPlain(financialRecord(card,3),3,raw,enrollment);if(number(state,0)!=6||java.nio.ByteBuffer.wrap(state).getInt(2)!=277000||(state[87]&255)!=3)throw new IllegalStateException("P4 encrypted snapshot/bookings");
        byte[] beforeState=financialRecord(card,3),beforeTravel=financialRecord(card,5);customerPin(card);command(card,0x51,change(999,revision(card),"654321"),0x9000);assertEqual(financialRecord(card,3),beforeState,"PIN change preserves financial ciphertext");assertEqual(financialRecord(card,5),beforeTravel,"PIN change preserves financial receipt");
        reset(card,enrollment,1000,0x9000);assertEqual(financialRecord(card,3),beforeState,"Reset preserves financial ciphertext");recordPlain(financialRecord(card,7),7,raw,enrollment);byte[] maintenance=command(card,0x8D,new byte[0],0x9000);assertEqual(maintenance,recordPlain(financialRecord(card,7),7,raw,enrollment),"P4 encrypted maintenance proof");
        financialMutate(card,7,48);command(card,0x8D,new byte[0],0x6984);financialMutate(card,7,48);
        // Clear mandatory-change through the supported PIN flow, then verify protected reads reject corruption.
        command(card,0x20,pin("111111"),0x9000);command(card,0x51,change(1001,revision(card),"123456"),0x9000);
        for(int offset:new int[]{0,1,3,6,8,10,12,14,16,32,48,160}){financialMutate(card,3,offset);customerPin(card);command(card,0x70,new byte[0],0x6984);financialMutate(card,3,offset);}
        customerPin(card);wallet=command(card,0x70,new byte[0],0x9000);if(java.nio.ByteBuffer.wrap(wallet).getInt(2)!=277000)throw new IllegalStateException("P4 corruption changed balance");command(card,0x11,new byte[0],0x9000);memory(card,"P4 functional demo final");Arrays.fill(raw,(byte)0);Arrays.fill(enrollment,(byte)0);
        System.out.println("PASS P4 NATIVE DEMO: encrypted state/bookings and receipt types3..8/JCA; topup600000, wallet pass200000, bus8000, metro15000, cash pass no debit, future pass100000 => balance277000; scoped authorization, exact UUID replay, PIN change/reset preserve ciphertext, tamper rejection. No physical/power-loss/refresh scenarios.");
        System.out.println("PASS P5 NATIVE: feature21 blank/issued schema/format/key/groups, malformed input rejected; read-only detection does not grant PIN access; encrypted P4 journey remains functional.");
    }
    private static int revision(NativeJcvmT0 card)throws Exception{return number(command(card,0x13,new byte[0],0x9000),0);}
    private static void verifyPin(NativeJcvmT0 card)throws Exception{command(card,0x20,pin("222222"),0x9000);}
    private static byte[] readPhoto(NativeJcvmT0 card,int offset,int count,int expected)throws Exception{return command(card,0x55,new byte[]{(byte)(offset>>8),(byte)offset,(byte)count},expected);}
    private static byte[] beginPhoto(NativeJcvmT0 card,long uuid,int total)throws Exception{
        byte[] id=java.nio.ByteBuffer.allocate(16).putLong(98765).putLong(uuid).array();verifyPin(card);command(card,0x52,java.nio.ByteBuffer.allocate(20).put(id).putShort((short)revision(card)).putShort((short)total).array(),0x9000);return id;
    }
    private static void photoChunks(NativeJcvmT0 card,byte[] photo,int limit)throws Exception{for(int offset=0;offset<photo.length;offset+=limit){int count=Math.min(limit,photo.length-offset);command(card,0x53,java.nio.ByteBuffer.allocate(count+2).putShort((short)offset).put(photo,offset,count).array(),0x9000);}}
    private static void profilePhoto(NativeJcvmT0 card,byte[] aid,byte[] enrollment,byte[] raw)throws Exception{
        verifyPin(card);byte[] initial=command(card,0x30,new byte[0],0x9000);assertEqual(recordPlain(persisted(card,20,0,256),1,raw,enrollment),initial,"P3 issued profile native/JCA");
        for(int offset:new int[]{0,1,2,3,4,6,8,10,12,14,16,31,32,47,48,80,95}){mutate(card,0,offset);verifyPin(card);command(card,0x30,new byte[0],0x6984);mutate(card,0,offset);}
        byte[] name=pin("Encrypted native passenger"),update=java.nio.ByteBuffer.allocate(18+1+name.length+5+11).putLong(765).putLong(100).putShort((short)revision(card)).put((byte)name.length).put(name).putShort((short)1998).put((byte)4).put((byte)5).put((byte)2).put((byte)10).put(pin("0912345678")).array();
        verifyPin(card);debug(card,6);command(card,0x50,update,0x6581);verifyPin(card);assertEqual(command(card,0x30,new byte[0],0x9000),initial,"P3 profile abort keeps old data");
        command(card,0x50,update,0x9000);verifyPin(card);byte[] changed=command(card,0x30,new byte[0],0x9000);assertEqual(recordPlain(persisted(card,20,0,256),1,raw,enrollment),changed,"P3 updated profile native/JCA");
        byte[] photo=new byte[2048];new java.security.SecureRandom().nextBytes(photo);
        for(int limit:new int[]{1,175,176,177,220}){byte[] id=beginPhoto(card,1000+limit,photo.length);photoChunks(card,photo,limit);command(card,0x54,id,0x9000);
            verifyPin(card);for(int offset:new int[]{0,1,175,176,351,352,1828})assertEqual(readPhoto(card,offset,220,0x9000),Arrays.copyOfRange(photo,offset,offset+220),"P3 native cross-chunk read");
        }
        for(int index=0;index<12;index++)assertEqual(recordPlain(persisted(card,21,index*256,256),2,raw,enrollment),Arrays.copyOfRange(photo,index*176,Math.min(2048,index*176+176)),"P3 photo chunk native/JCA");
        byte[] manifest=recordPlain(persisted(card,23,0,96),9,raw,enrollment);if(number(manifest,0)!=2048||number(manifest,2)!=12)throw new IllegalStateException("P3 manifest/JCA");
        for(int offset:new int[]{0,6,8,10,12,14,16,32,48,240,264,496}){mutate(card,1,offset);verifyPin(card);readPhoto(card,175,220,0x6984);mutate(card,1,offset);}
        mutate(card,3,80);verifyPin(card);readPhoto(card,0,1,0x6984);mutate(card,3,80);
        byte[] id=beginPhoto(card,2001,2048);command(card,0x53,java.nio.ByteBuffer.allocate(222).putShort((short)0).put(photo,0,220).array(),0x9000);command(card,0x54,id,0x6985);verifyPin(card);assertEqual(readPhoto(card,0,220,0x9000),Arrays.copyOf(photo,220),"Incomplete photo keeps old bank");
        id=beginPhoto(card,2002,2048);photoChunks(card,photo,220);mutate(card,2,48);command(card,0x54,id,0x6984);verifyPin(card);assertEqual(readPhoto(card,0,220,0x9000),Arrays.copyOf(photo,220),"Corrupt staging keeps old bank");
        byte[] other=photo.clone();other[0]^=127;id=beginPhoto(card,2003,2048);photoChunks(card,other,220);debug(card,6);command(card,0x54,id,0x6581);verifyPin(card);assertEqual(readPhoto(card,0,220,0x9000),Arrays.copyOf(photo,220),"Photo transaction abort keeps old bank");
        id=beginPhoto(card,2004,2048);photoChunks(card,other,220);command(card,0x54,id,0x9000);byte[] receipt=command(card,0x14,new byte[0],0x9000);checked(card,new CommandAPDU(0,0xA4,4,0,aid));assertEqual(command(card,0x14,new byte[0],0x9000),receipt,"Photo lost ACK result after reselect");verifyPin(card);assertEqual(readPhoto(card,0,220,0x9000),Arrays.copyOf(other,220),"Photo committed after reselect");
        byte[] before= persisted(card,20,0,256),beforePhoto=persisted(card,21,0,3072);command(card,0x51,change(5000,revision(card),"333333"),0x9000);assertEqual(persisted(card,20,0,256),before,"PIN change does not rewrite profile");assertEqual(persisted(card,21,0,3072),beforePhoto,"PIN change does not rewrite photo");
        reset(card,enrollment,5001,0x9000);assertEqual(persisted(card,20,0,256),before,"Reset does not rewrite profile");assertEqual(persisted(card,21,0,3072),beforePhoto,"Reset does not rewrite photo");
        byte[] adminName=pin("Admin encrypted name"),adminProfile=java.nio.ByteBuffer.allocate(adminName.length+6).put((byte)adminName.length).put(adminName).putShort((short)1999).put((byte)7).put((byte)8).put((byte)1).array();
        adminAuthorize(card,enrollment,6000,1,adminProfile);byte[] profileProof=command(card,0x89,adminProfile,0x9000);assertEqual(profileProof,command(card,0x8D,new byte[0],0x9000),"Admin profile durable proof");
        byte[] adminPlain=recordPlain(persisted(card,20,0,256),1,raw,enrollment);boolean hasPhone=false;for(int at=0;at<adminPlain.length;){int size=adminPlain[at+2]&255;if(adminPlain[at]==5){assertEqual(Arrays.copyOfRange(adminPlain,at+3,at+3+size),pin("0912345678"),"Admin profile preserves phone");hasPhone=true;}at+=3+size;}if(!hasPhone)throw new IllegalStateException("Admin profile lost phone");
        byte[] invalidPhoto=photo.clone();invalidPhoto[1024]^=1;
        adminAuthorize(card,enrollment,6001,2,photo);adminPhotoChunks(card,invalidPhoto);command(card,0x8C,new byte[0],0x6982);assertEqual(persisted(card,21,0,3072),beforePhoto,"Admin content mismatch keeps old photo");
        // Arm before authorization: an unrelated diagnostic command intentionally clears a live capability.
        debug(card,6);adminAuthorize(card,enrollment,6002,2,photo);adminPhotoChunks(card,photo);command(card,0x8C,new byte[0],0x6581);assertEqual(persisted(card,21,0,3072),beforePhoto,"Admin photo abort keeps old photo");
        adminAuthorize(card,enrollment,6002,2,photo);adminPhotoChunks(card,photo);byte[] photoProof=command(card,0x8C,new byte[0],0x9000);assertEqual(photoProof,command(card,0x8D,new byte[0],0x9000),"Admin photo durable proof");
        for(int index=0;index<12;index++)assertEqual(recordPlain(persisted(card,21,index*256,256),2,raw,enrollment),Arrays.copyOfRange(photo,index*176,Math.min(2048,index*176+176)),"Admin photo native streaming CMAC/JCA");
        memory(card,"P3 profile/photo final budget");System.out.println("PASS P3 NATIVE: actual encrypted profile/photo/manifest, independent CBC/CMAC; max image and host1/175/176/177/220 chunks, cross-boundary read, tampered record/manifest, partial/corrupt upload, profile/photo abort rollback, lost ACK/reselect, PIN change/reset preserve ciphertext; no plaintext keys printed.");
        System.out.println("PASS P3 NATIVE ADMIN: encrypted profile preserves phone; photo streaming content-MAC success/mismatch; profile/photo durable proofs; admin photo abort rollback and retry.");
    }
    public static void main(String[] arguments)throws Exception{
        if(arguments.length<1||arguments.length>2||!arguments[0].equals("--owned-test-vm")||(arguments.length==2&&!Set.of("--storage-budget","--key-store","--financial-demo").contains(arguments[1])))throw new IllegalArgumentException("Owned test VM required");
        var cap=CAPFile.fromFile(Path.of(".local/plan54/native-jcvm/budget-bin/vn/transport/card/javacard/card.cap"));
        var pkg=new AID("F05452414E01");var applet=new AID("F05452414E0101");
        if(!cap.getPackageAID().equals(pkg)||!cap.getAppletAIDs().equals(List.of(applet)))throw new IllegalStateException("Unexpected memory test CAP");
        try(var nativeCard=new NativeJcvmT0()){
            var channel=new APDUBIBO(new BIBO(){
                public byte[] transceive(byte[] command){try{return nativeCard.transmit(new CommandAPDU(command)).getBytes();}catch(Exception error){throw new BIBOException("Owned native budget transport",error);}}
                public void close(){}
            });
            var gp=GPSession.connect(channel,new AID("A000000003000000"));gp.openSecureChannel(PlaintextKeys.defaultKey(),null,null,EnumSet.of(GPSession.APDUMode.MAC));
            if(gp.getRegistry().allAIDs().contains(applet))throw new IllegalStateException("Business test slot must be blank");
            gp.loadCapFile(cap,null,null);gp.installAndMakeSelectable(pkg,applet,applet,Set.of(),null);
            if(nativeCard.transmit(new CommandAPDU(0,0xA4,4,0,applet.getBytes())).getSW()!=0x9000)throw new IllegalStateException("Memory test SELECT failed");
            memory(nativeCard,"constructor");
            var crypto=nativeCard.transmit(new CommandAPDU(0x80,0x18,0,0,256));
            if(crypto.getSW()!=0x9000)throw new IllegalStateException("Existing authority crypto preparation failed");
            System.out.println("Existing authority crypto step/reason/mode: "+HexFormat.of().formatHex(crypto.getData()));memory(nativeCard,"authority providers ready");
            byte[] binding=provisioning(nativeCard);memory(nativeCard,"after real RSA-OAEP enrollment");
            if(arguments.length==2&&arguments[1].equals("--storage-budget"))storageBudget(nativeCard,applet.getBytes());
            if(arguments.length==2&&arguments[1].equals("--key-store"))keyStore(nativeCard,applet.getBytes(),binding);
            if(arguments.length==2&&arguments[1].equals("--financial-demo"))financialDemo(nativeCard,binding);
        }
    }
    private static void storageBudget(NativeJcvmT0 card,byte[] aid)throws Exception{
        String[] stages={"","SHA256 provider","CBC provider","transient ENC key","transient MAC key","persistent system ENC key","persistent system MAC key","all providers warmed","PBKDF2 shared incoming + live APDU K","photo CBC 176+padding","CMAC shared 48-byte workspace","system K envelope CBC","all ciphertext banks reserved","PIN + root + pointer transaction abort","64-byte spare reservation","key clear check","full 256-byte record + streaming CMAC","injected failure cleanup"};
        byte[] publicKey=HexFormat.of().parseHex("2b7e151628aed2a6abf7158809cf4f3c");
        int rounds=Integer.getInteger("plan54.storageRounds",10000);if(rounds<1||rounds>30000)throw new IllegalArgumentException("Diagnostic rounds out of range");
        System.out.println("P2 benchmark configuration: PBKDF2-HMAC-SHA256 rounds="+rounds+", derived bytes=32; diagnostic only");
        for(int step:new int[]{1,2,3,4,5,6,7,8,9,10,11,12,13,16,17,16,14}){
            long started=System.nanoTime();
            byte[] data=checked(card,new CommandAPDU(0x80,0x1F,0,0,new byte[]{(byte)step},256));
            if(data.length<8||data[0]!=step)throw new IllegalStateException("Invalid storage budget reply at "+step);
            System.out.println("P1 "+step+" "+stages[step]+": status="+(data[1]&255)+", reason="+number(data,2)+", RAM="+number(data,4)+", commit="+number(data,6)+", ms="+((System.nanoTime()-started)/1_000_000));
            if(step==17){if(data[1]!=4||number(data,2)!=0x6982)throw new IllegalStateException("Expected diagnostic error injection");continue;}
            if(data[1]!=1)throw new IllegalStateException("P1 component budget failed at "+stages[step]);
            byte[] payload=Arrays.copyOfRange(data,8,data.length);
            if(step==8){
                byte[] salt=new byte[16];for(int i=0;i<16;i++)salt[i]=(byte)i;
                var spec=new javax.crypto.spec.PBEKeySpec("123456".toCharArray(),salt,rounds,256);
                byte[] expected=javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();spec.clearPassword();
                if(!Arrays.equals(payload,expected))throw new IllegalStateException("Shared workspace PBKDF2/JCA mismatch");
            }
            if(step==9||step==11){
                byte[] plain=new byte[step==9?176:32];for(int i=0;i<plain.length;i++)plain[i]=(byte)(step==9?i:0xA0+i);
                var cipher=javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding");cipher.init(javax.crypto.Cipher.ENCRYPT_MODE,new javax.crypto.spec.SecretKeySpec(publicKey,"AES"),new javax.crypto.spec.IvParameterSpec(publicKey));
                if(!Arrays.equals(payload,cipher.doFinal(plain)))throw new IllegalStateException("Shared workspace CBC/JCA mismatch at "+step);
            }
            if(step==10&&!HexFormat.of().formatHex(payload).equals("070a16b46b4d4144f79bdd9dd04a287c"))throw new IllegalStateException("Shared workspace CMAC vector mismatch");
            if(step==13){if(payload.length!=2)throw new IllegalStateException("Transaction budget length");System.out.println("P1 unused commit during PIN + 64-byte root + pointer: "+number(payload,0));}
            if(step==16){
                byte[] handle=new byte[16];for(int i=0;i<16;i++)handle[i]=(byte)(16+i);
                byte[] record=new byte[256];var header=java.nio.ByteBuffer.wrap(record);header.put(new byte[]{1,2,1,0}).putInt(1).putShort((short)0).putShort((short)12).putShort((short)176).putShort((short)192).put(handle).put(publicKey);
                byte[] plain=new byte[176];for(int i=0;i<176;i++)plain[i]=(byte)i;
                var cipher=javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding");cipher.init(javax.crypto.Cipher.ENCRYPT_MODE,new javax.crypto.spec.SecretKeySpec(publicKey,"AES"),new javax.crypto.spec.IvParameterSpec(publicKey));System.arraycopy(cipher.doFinal(plain),0,record,48,192);
                byte[] message=java.nio.ByteBuffer.allocate(264).put(new byte[]{'T','R','E','C',1,0,0,0}).put(handle).put(record,0,240).array();System.arraycopy(cmac(publicKey,message),0,record,240,16);
                if(!Arrays.equals(payload,java.security.MessageDigest.getInstance("SHA-256").digest(record)))throw new IllegalStateException("Full record/streaming CMAC independent JCA mismatch");
            }
        }
        checked(card,new CommandAPDU(0,0xA4,4,0,aid));
        byte[] cleared=checked(card,new CommandAPDU(0x80,0x1F,0,0,new byte[]{15},256));
        if(cleared.length!=8||cleared[1]!=1)throw new IllegalStateException("Transient working keys must clear after reselect");
        System.out.println("PASS P1: provider/key RAM, 9392-byte EEPROM payload reservation, buffer canaries, PBKDF2/JCA, CBC/JCA, CMAC/vector, full 256-byte record/JCA, 264-byte streaming MAC input, failure wipe/retry, transaction rollback, transient keys cleared; diagnostic only, storage business integration pending.");
    }
    private static byte[] cmac(byte[] key,byte[] message)throws Exception{
        var cipher=javax.crypto.Cipher.getInstance("AES/ECB/NoPadding");cipher.init(javax.crypto.Cipher.ENCRYPT_MODE,new javax.crypto.spec.SecretKeySpec(key,"AES"));
        byte[] sub=cipher.doFinal(new byte[16]);doubleBlock(sub);boolean complete=message.length>0&&message.length%16==0;int blocks=Math.max(1,(message.length+15)/16);
        byte[] last=Arrays.copyOfRange(Arrays.copyOf(message,blocks*16),(blocks-1)*16,blocks*16);if(!complete){last[message.length%16]=(byte)0x80;doubleBlock(sub);}
        for(int i=0;i<16;i++)last[i]^=sub[i];byte[] state=new byte[16];
        for(int block=0;block<blocks;block++){for(int i=0;i<16;i++)state[i]^=block==blocks-1?last[i]:message[block*16+i];state=cipher.doFinal(state);}return state;
    }
    private static void doubleBlock(byte[] block){int carry=0;for(int i=15;i>=0;i--){int value=block[i]&255;block[i]=(byte)((value<<1)|carry);carry=value>>>7;}if(carry!=0)block[15]^=(byte)0x87;}
    private static byte[] provisioning(NativeJcvmT0 card)throws Exception{
        var generator=java.security.KeyPairGenerator.getInstance("RSA");generator.initialize(2048);var issuer=generator.generateKeyPair();
        byte[] modulus=((java.security.interfaces.RSAPublicKey)issuer.getPublic()).getModulus().toByteArray();modulus=Arrays.copyOfRange(modulus,modulus.length-256,modulus.length);
        for(int part=0;part<2;part++){byte[] chunk=new byte[129];chunk[0]=(byte)part;System.arraycopy(modulus,part*128,chunk,1,128);checked(card,new CommandAPDU(0x80,0x83,0,0,chunk));}
        byte[] binding=new byte[32];new java.security.SecureRandom().nextBytes(binding);
        checked(card,new CommandAPDU(0x80,0x84,0,0,binding));
        byte[] envelope=new byte[256];
        for(int part=0;part<2;part++){byte[] chunk=checked(card,new CommandAPDU(0x80,0x85,0,0,new byte[]{(byte)part},128));if(chunk.length!=128)throw new IllegalStateException("Native envelope chunk length");System.arraycopy(chunk,0,envelope,part*128,128);}
        var rsa=javax.crypto.Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");rsa.init(javax.crypto.Cipher.DECRYPT_MODE,issuer.getPrivate());byte[] plain=rsa.doFinal(envelope);
        byte[] enrollment=new byte[48];System.arraycopy(binding,0,enrollment,0,32);
        try{if(plain.length!=53||!Arrays.equals(Arrays.copyOfRange(plain,0,5),new byte[]{'T','K','E','Y',1})||!Arrays.equals(binding,Arrays.copyOfRange(plain,5,37)))throw new IllegalStateException("Native OAEP binding mismatch");System.arraycopy(plain,37,enrollment,32,16);}finally{Arrays.fill(plain,(byte)0);}
        var repeated=card.transmit(new CommandAPDU(0x80,0x84,0,0,binding));if(repeated.getSW()!=0x6985)throw new IllegalStateException("Native reenrollment must remain denied");
        if(!Arrays.equals(checked(card,new CommandAPDU(0x80,0x17,0,0,256)),new byte[]{1,1}))throw new IllegalStateException("Native enrollment feature mismatch");
        System.out.println("PASS: native RSA-OAEP envelope independently decrypted by JCA, exact TKEY/binding, reenrollment denied; no plaintext key printed.");
        return enrollment;
    }
    private static byte[] checked(NativeJcvmT0 card,CommandAPDU command)throws Exception{
        var reply=card.transmit(command);if(reply.getSW()!=0x9000)throw new IllegalStateException("Native test APDU "+Integer.toHexString(command.getINS())+" failed: "+Integer.toHexString(reply.getSW()));return reply.getData();
    }
    private static void memory(NativeJcvmT0 card,String stage)throws Exception{
        var result=card.transmit(new CommandAPDU(0x80,0x1E,0,0,256));byte[] data=result.getData();
        if(result.getSW()!=0x9000||data.length!=8)throw new IllegalStateException("Memory instrument response invalid");
        System.out.println("Business native memory ("+stage+"): deselect="+number(data,0)+", reset="+number(data,2)+", persistent="+number(data,4)+", commit="+number(data,6));
    }
}
