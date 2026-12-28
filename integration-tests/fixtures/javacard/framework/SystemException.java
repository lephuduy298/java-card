package javacard.framework;
public final class SystemException extends RuntimeException {
 public static final short NO_TRANSIENT_SPACE=2;
 private final short reason;
 public SystemException(short reason){super(Short.toString(reason));this.reason=reason;}
 public short getReason(){return reason;}
}
