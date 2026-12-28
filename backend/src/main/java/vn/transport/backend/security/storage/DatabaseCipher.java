package vn.transport.backend.security.storage;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Application encryption for database fields. No JDBC interception or plaintext fallback. */
public final class DatabaseCipher {
    private static final byte[] MAGIC={'T','D','B','C'};
    private static final int NONCE_BYTES=12,TAG_BITS=128,MAX_PAYLOAD=16*1024*1024;
    private static final String PREFIX="tdb1:";
    private final String active;
    private final Map<String,SecretKey> keys;
    private final SecretKey indexKey;
    private final SecureRandom random=new SecureRandom();

    public DatabaseCipher(String active,Map<String,byte[]> keyBytes,byte[] indexKeyBytes){
        if(!validId(active)||keyBytes==null||keyBytes.isEmpty()||!keyBytes.containsKey(active))
            throw new IllegalArgumentException("Cần key ID đang hoạt động và key ring hợp lệ.");
        var prepared=new LinkedHashMap<String,SecretKey>();
        for(var entry:keyBytes.entrySet()){
            if(!validId(entry.getKey())||entry.getValue()==null||entry.getValue().length!=32)
                throw new IllegalArgumentException("Khóa dữ liệu phải là AES-256 và có key ID hợp lệ.");
            prepared.put(entry.getKey(),new SecretKeySpec(entry.getValue(),"AES"));
        }
        if(indexKeyBytes==null||indexKeyBytes.length!=32)
            throw new IllegalArgumentException("Cần khóa chỉ mục 256 bit riêng.");
        for(byte[] value:keyBytes.values())if(java.security.MessageDigest.isEqual(value,indexKeyBytes))
            throw new IllegalArgumentException("Khóa chỉ mục phải tách khỏi khóa mã hóa.");
        this.active=active;keys=Map.copyOf(prepared);indexKey=new SecretKeySpec(indexKeyBytes,"HmacSHA256");
    }
    private static boolean validId(String id){return id!=null&&id.matches("[A-Za-z0-9_-]{1,32}");}
    private static byte[] context(String table,String row,String field){
        if(table==null||!table.matches("[a-z][a-z0-9_]{0,63}")||field==null||!field.matches("[a-z][a-z0-9_]{0,63}")||row==null||row.isBlank()||row.getBytes(StandardCharsets.UTF_8).length>256)
            throw new IllegalArgumentException("Cần ngữ cảnh bảng, bản ghi và trường hợp lệ.");
        byte[] a=table.getBytes(StandardCharsets.UTF_8),b=row.getBytes(StandardCharsets.UTF_8),c=field.getBytes(StandardCharsets.UTF_8);
        return ByteBuffer.allocate(6+a.length+b.length+c.length).putShort((short)a.length).put(a).putShort((short)b.length).put(b).putShort((short)c.length).put(c).array();
    }
    private static IllegalStateException invalid(){return new IllegalStateException("Không mở được dữ liệu lưu trữ đã bảo vệ.");}
    public byte[] encrypt(String table,String row,String field,byte[] plain){
        byte[] aad=context(table,row,field);if(plain==null)return null;
        if(plain.length>MAX_PAYLOAD)throw new IllegalArgumentException("Dữ liệu vượt giới hạn bản ghi mã hóa.");
        byte[] id=active.getBytes(StandardCharsets.US_ASCII),nonce=new byte[NONCE_BYTES];random.nextBytes(nonce);
        byte[] header=ByteBuffer.allocate(6+id.length).put(MAGIC).put((byte)1).put((byte)id.length).put(id).array();
        try{
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,keys.get(active),new GCMParameterSpec(TAG_BITS,nonce));
            cipher.updateAAD(header);cipher.updateAAD(aad);byte[] encrypted=cipher.doFinal(plain);
            return ByteBuffer.allocate(header.length+nonce.length+encrypted.length).put(header).put(nonce).put(encrypted).array();
        }catch(GeneralSecurityException ex){throw new IllegalStateException("Không tạo được bản ghi mã hóa.");}
    }
    public byte[] decrypt(String table,String row,String field,byte[] envelope){
        byte[] aad=context(table,row,field);if(envelope==null)return null;
        if(envelope.length<6+1+NONCE_BYTES+16||envelope.length>MAX_PAYLOAD+6+32+NONCE_BYTES+16)throw invalid();
        for(int i=0;i<MAGIC.length;i++)if(envelope[i]!=MAGIC[i])throw invalid();
        int idLength=envelope[5]&255,headerLength=6+idLength;
        if(envelope[4]!=1||idLength<1||idLength>32||envelope.length<headerLength+NONCE_BYTES+16)throw invalid();
        String id=new String(envelope,6,idLength,StandardCharsets.US_ASCII);SecretKey key=keys.get(id);
        if(!validId(id)||key==null)throw invalid();
        try{
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(TAG_BITS,envelope,headerLength,NONCE_BYTES));
            cipher.updateAAD(envelope,0,headerLength);cipher.updateAAD(aad);
            return cipher.doFinal(envelope,headerLength+NONCE_BYTES,envelope.length-headerLength-NONCE_BYTES);
        }catch(GeneralSecurityException ex){throw invalid();}
    }
    public String encryptText(String table,String row,String field,String value){
        if(value==null){context(table,row,field);return null;}
        byte[] plain=value.getBytes(StandardCharsets.UTF_8);
        try{return PREFIX+Base64.getUrlEncoder().withoutPadding().encodeToString(encrypt(table,row,field,plain));}
        finally{Arrays.fill(plain,(byte)0);}
    }
    public String decryptText(String table,String row,String field,String value){
        if(value==null){context(table,row,field);return null;}
        if(!value.startsWith(PREFIX)||value.length()>((MAX_PAYLOAD+66L)*4/3+8))throw invalid();
        byte[] envelope;
        try{envelope=Base64.getUrlDecoder().decode(value.substring(PREFIX.length()));}catch(IllegalArgumentException ex){throw invalid();}
        byte[] plain=decrypt(table,row,field,envelope);
        try{return new String(plain,StandardCharsets.UTF_8);}finally{Arrays.fill(plain,(byte)0);}
    }
    /** Exact-match lookup only; callers must normalize values before invoking. */
    public String blindIndex(String domain,String normalizedValue){
        if(domain==null||!domain.matches("[a-z][a-z0-9_.-]{0,63}")||normalizedValue==null||normalizedValue.length()>4096)
            throw new IllegalArgumentException("Cần miền tra cứu và giá trị chuẩn hóa hợp lệ.");
        byte[] d=domain.getBytes(StandardCharsets.US_ASCII),value=normalizedValue.getBytes(StandardCharsets.UTF_8);
        try{
            Mac mac=Mac.getInstance("HmacSHA256");mac.init(indexKey);
            mac.update((byte)d.length);mac.update(d);mac.update(ByteBuffer.allocate(4).putInt(value.length).array());
            return HexFormat.of().formatHex(mac.doFinal(value));
        }catch(GeneralSecurityException ex){throw new IllegalStateException("Không tạo được chỉ mục tra cứu.");}
        finally{Arrays.fill(value,(byte)0);}
    }
}
