package javacard.security;
public final class RSAPublicKey implements Key {
 private java.math.BigInteger modulus,exponent;
 public void setModulus(byte[] b,short at,short length){modulus=new java.math.BigInteger(1,java.util.Arrays.copyOfRange(b,at,at+length));}
 public void setExponent(byte[] b,short at,short length){exponent=new java.math.BigInteger(1,java.util.Arrays.copyOfRange(b,at,at+length));}
 public java.security.Key jca(){try{return java.security.KeyFactory.getInstance("RSA").generatePublic(new java.security.spec.RSAPublicKeySpec(modulus,exponent));}catch(Exception e){throw new IllegalStateException(e);}}
}
