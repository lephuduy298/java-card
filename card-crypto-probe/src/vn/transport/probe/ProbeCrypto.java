package vn.transport.probe;

import javacard.framework.JCSystem;
import javacard.framework.Util;
import javacard.security.AESKey;
import javacard.security.CryptoException;
import javacard.security.KeyBuilder;
import javacard.security.MessageDigest;
import javacardx.crypto.Cipher;

/** M0 diagnostics only. All inputs are public test vectors, never passenger data. */
final class ProbeCrypto {
    // Standard Java Card 2.2.2 algorithm identifier. 2.2.1 lacks the named constant.
    // A runtime that does not implement SHA-256 must fail; there is no fallback.
    private static final byte SHA256 = 4;
    private MessageDigest sha;
    private AESKey key;
    private Cipher cbc,ecb;
    private final byte[] pad,inner,u,derived,saltBlock,macWork;

    ProbeCrypto() {
        pad=temporary((short)64);inner=temporary((short)32);
        u=temporary((short)32);derived=temporary((short)32);
        saltBlock=temporary((short)20);macWork=temporary((short)48);
    }
    private static byte[] temporary(short size) {
        return JCSystem.makeTransientByteArray(size,JCSystem.CLEAR_ON_DESELECT);
    }
    private void digest() {
        if(sha==null)sha=MessageDigest.getInstance(SHA256,false);
    }
    void sha256(byte[] data,short offset,short length,byte[] out,short at) {
        digest();sha.reset();
        if(sha.doFinal(data,offset,length,out,at)!=32)
            throw new CryptoException(CryptoException.NO_SUCH_ALGORITHM);
    }
    private void aesKey(byte[] bytes,short offset) {
        if(key==null)key=(AESKey)KeyBuilder.buildKey(KeyBuilder.TYPE_AES_TRANSIENT_DESELECT,KeyBuilder.LENGTH_AES_128,false);
        key.setKey(bytes,offset);
    }
    void cbc(byte[] bytes,byte[] iv,byte mode,byte[] in,short length,byte[] out) {
        aesKey(bytes,(short)0);
        if(cbc==null)cbc=Cipher.getInstance(Cipher.ALG_AES_BLOCK_128_CBC_NOPAD,false);
        cbc.init(key,mode,iv,(short)0,(short)16);
        if(cbc.doFinal(in,(short)0,length,out,(short)0)!=length)
            throw new CryptoException(CryptoException.NO_SUCH_ALGORITHM);
    }
    /** RFC 2104, with a native SHA-256 provider; diagnostic keys are <=64 bytes. */
    void hmac(byte[] bytes,short keyLength,byte[] data,short length,byte[] out) {
        digest();Util.arrayFillNonAtomic(pad,(short)0,(short)64,(byte)0x36);
        for(short i=0;i<keyLength;i++)pad[i]^=bytes[i];
        sha.reset();sha.update(pad,(short)0,(short)64);
        sha.doFinal(data,(short)0,length,inner,(short)0);
        for(short i=0;i<64;i++)pad[i]^=(byte)(0x36^0x5C);
        sha.update(pad,(short)0,(short)64);
        sha.doFinal(inner,(short)0,(short)32,out,(short)0);
    }
    /** RFC 8018 PBKDF2, one 32-byte block. Fixed 16-byte public diagnostic salt. */
    void pbkdf2(byte[] pin,byte[] salt,short rounds,byte[] out) {
        Util.arrayCopyNonAtomic(salt,(short)0,saltBlock,(short)0,(short)16);
        Util.arrayFillNonAtomic(saltBlock,(short)16,(short)4,(byte)0);saltBlock[19]=1;
        hmac(pin,(short)pin.length,saltBlock,(short)20,u);
        Util.arrayCopyNonAtomic(u,(short)0,derived,(short)0,(short)32);
        for(short n=1;n<rounds;n++) {
            hmac(pin,(short)pin.length,u,(short)32,u);
            for(short i=0;i<32;i++)derived[i]^=u[i];
        }
        Util.arrayCopyNonAtomic(derived,(short)0,out,(short)0,(short)32);
    }
    private void doubleBlock() {
        short carry=0;
        for(short i=15;i>=0;i--){short value=(short)(macWork[i]&255);macWork[i]=(byte)((value<<1)|carry);carry=(short)(value>>7);}
        if(carry!=0)macWork[15]^=(byte)0x87;
    }
    /** RFC 4493. Uses ECB only as the AES block primitive inside CMAC. */
    void cmac(byte[] bytes,byte[] data,short length,byte[] out) {
        aesKey(bytes,(short)0);
        if(ecb==null)ecb=Cipher.getInstance(Cipher.ALG_AES_BLOCK_128_ECB_NOPAD,false);
        ecb.init(key,Cipher.MODE_ENCRYPT);
        Util.arrayFillNonAtomic(macWork,(short)0,(short)48,(byte)0);
        ecb.doFinal(macWork,(short)0,(short)16,macWork,(short)0);doubleBlock();
        boolean complete=length>0&&length%16==0;
        if(!complete)doubleBlock();
        short blocks=(short)((short)(length+15)/16);if(blocks==0)blocks=1;
        for(short n=0;n<blocks;n++) {
            short offset=(short)(n*16),count=(short)(length-offset);if(count>16)count=16;
            Util.arrayFillNonAtomic(macWork,(short)32,(short)16,(byte)0);
            if(count>0)Util.arrayCopyNonAtomic(data,offset,macWork,(short)32,count);
            if(n==(short)(blocks-1)) {
                if(!complete)macWork[(short)(32+count)]=(byte)0x80;
                for(short i=0;i<16;i++)macWork[(short)(32+i)]^=macWork[i];
            }
            for(short i=0;i<16;i++)macWork[(short)(32+i)]^=macWork[(short)(16+i)];
            ecb.doFinal(macWork,(short)32,(short)16,macWork,(short)16);
        }
        Util.arrayCopyNonAtomic(macWork,(short)16,out,(short)0,(short)16);
    }
    void clear() {
        if(key!=null)key.clearKey();
        Util.arrayFillNonAtomic(pad,(short)0,(short)pad.length,(byte)0);
        Util.arrayFillNonAtomic(inner,(short)0,(short)inner.length,(byte)0);
        Util.arrayFillNonAtomic(u,(short)0,(short)u.length,(byte)0);
        Util.arrayFillNonAtomic(derived,(short)0,(short)derived.length,(byte)0);
        Util.arrayFillNonAtomic(saltBlock,(short)0,(short)saltBlock.length,(byte)0);
        Util.arrayFillNonAtomic(macWork,(short)0,(short)macWork.length,(byte)0);
        if(sha!=null)sha.reset();
    }
}
