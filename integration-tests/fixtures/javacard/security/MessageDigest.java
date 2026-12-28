package javacard.security;
public final class MessageDigest {
 public static final byte ALG_SHA=1,ALG_SHA_256=4;
 public static boolean unavailable;
 public static byte unavailableAlgorithm;
 private final java.security.MessageDigest delegate;
 private MessageDigest(byte algorithm){try{delegate=java.security.MessageDigest.getInstance(algorithm==ALG_SHA?"SHA-1":"SHA-256");}catch(Exception e){throw new IllegalStateException(e);}}
 public static MessageDigest getInstance(byte algorithm,boolean external){if(unavailable||algorithm==unavailableAlgorithm||(algorithm!=ALG_SHA&&algorithm!=ALG_SHA_256))throw new CryptoException(CryptoException.NO_SUCH_ALGORITHM);return new MessageDigest(algorithm);}
 public void reset(){delegate.reset();}
 public void update(byte[] input,short at,short size){delegate.update(input,at,size);}
 public short doFinal(byte[] input,short at,short size,byte[] output,short target){delegate.update(input,at,size);byte[] value=delegate.digest();System.arraycopy(value,0,output,target,value.length);return (short)value.length;}
}
