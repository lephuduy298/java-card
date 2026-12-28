package javacard.security;
public final class AESKey implements Key {
 private byte[] value;
 public void setKey(byte[] bytes,short offset){clearKey();value=java.util.Arrays.copyOfRange(bytes,offset,offset+16);}
 public void clearKey(){if(value!=null)java.util.Arrays.fill(value,(byte)0);value=null;}
 public boolean isInitialized(){return value!=null;}
 public byte getKey(byte[] target,short at){System.arraycopy(value,0,target,at,16);return 16;}
 public java.security.Key jca(){return new javax.crypto.spec.SecretKeySpec(value,"AES");}
}
