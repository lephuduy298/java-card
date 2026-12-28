package javacard.security;
public final class CryptoException extends RuntimeException {
 public static final short NO_SUCH_ALGORITHM=3;
 private final short reason;
 public CryptoException(short reason){this.reason=reason;}
 public short getReason(){return reason;}
}
