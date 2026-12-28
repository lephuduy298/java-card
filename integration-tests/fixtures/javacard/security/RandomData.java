package javacard.security;
public final class RandomData {
 public static final byte ALG_SECURE_RANDOM=1;
 private final java.security.SecureRandom random=new java.security.SecureRandom();
 public static boolean unavailable;
 public static RandomData getInstance(byte algorithm){if(unavailable)throw new CryptoException(CryptoException.NO_SUCH_ALGORITHM);return new RandomData();}
 public void generateData(byte[] b,short offset,short length){byte[] data=new byte[length];random.nextBytes(data);System.arraycopy(data,0,b,offset,length);java.util.Arrays.fill(data,(byte)0);}
}
