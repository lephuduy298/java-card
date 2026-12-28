package javacard.security;
public final class KeyBuilder {
 public static final byte TYPE_AES=1,TYPE_RSA_PUBLIC=2,TYPE_AES_TRANSIENT_DESELECT=14;
 public static final short LENGTH_AES_128=128,LENGTH_RSA_2048=2048;
 public static byte unavailableType;
 public static Key buildKey(byte type,short length,boolean external){if(type==unavailableType)throw new CryptoException(CryptoException.NO_SUCH_ALGORITHM);return type==TYPE_AES||type==TYPE_AES_TRANSIENT_DESELECT?new AESKey():new RSAPublicKey();}
}
