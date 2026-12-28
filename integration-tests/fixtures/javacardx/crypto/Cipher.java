package javacardx.crypto;
public final class Cipher {
 public static final byte ALG_AES_BLOCK_128_ECB_NOPAD=1,ALG_RSA_PKCS1_OAEP=2,ALG_RSA_NOPAD=3,ALG_AES_BLOCK_128_CBC_NOPAD=4,MODE_ENCRYPT=1,MODE_DECRYPT=2;
 private final byte algorithm;private javax.crypto.Cipher delegate;
 private Cipher(byte algorithm){this.algorithm=algorithm;}
 public static byte unavailableAlgorithm,unavailableAlgorithm2;
 public static boolean failNextRsa;
 public static boolean failNextAes;
 public static Cipher getInstance(byte algorithm,boolean external){if(algorithm==unavailableAlgorithm||algorithm==unavailableAlgorithm2||algorithm<1||algorithm>4)throw new javacard.security.CryptoException(javacard.security.CryptoException.NO_SUCH_ALGORITHM);return new Cipher(algorithm);}
 public void init(javacard.security.Key key,byte mode){initialize(key,mode,null);}
 public void init(javacard.security.Key key,byte mode,byte[] iv,short offset,short length){initialize(key,mode,new javax.crypto.spec.IvParameterSpec(iv,offset,length));}
 private void initialize(javacard.security.Key key,byte mode,javax.crypto.spec.IvParameterSpec iv){try{delegate=javax.crypto.Cipher.getInstance(algorithm==1?"AES/ECB/NoPadding":algorithm==2?"RSA/ECB/OAEPWithSHA-1AndMGF1Padding":algorithm==3?"RSA/ECB/NoPadding":"AES/CBC/NoPadding");int jcaMode=mode==MODE_ENCRYPT?javax.crypto.Cipher.ENCRYPT_MODE:javax.crypto.Cipher.DECRYPT_MODE;if(iv==null)delegate.init(jcaMode,key.jca());else delegate.init(jcaMode,key.jca(),iv);}catch(Exception e){throw new IllegalStateException(e);}}
 public short doFinal(byte[] input,short offset,short length,byte[] output,short at){if((algorithm==1||algorithm==4)&&failNextAes){failNextAes=false;throw new IllegalStateException("Injected AES test failure");}if((algorithm==2||algorithm==3)&&failNextRsa){failNextRsa=false;throw new IllegalStateException("Injected RSA test failure");}try{byte[] result=delegate.doFinal(input,offset,length);System.arraycopy(result,0,output,at,result.length);return (short)result.length;}catch(Exception e){throw new IllegalStateException(e);}}
}
