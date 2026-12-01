package javacard.framework;
import java.util.Arrays;
public final class Util {
    public static short arrayCopy(byte[] a,short from,byte[] b,short to,short len) { System.arraycopy(a,from,b,to,len); return (short)(to+len); }
    public static short arrayCopyNonAtomic(byte[] a, short from, byte[] b, short to, short len) { System.arraycopy(a,from,b,to,len); return (short)(to+len); }
    public static short arrayFillNonAtomic(byte[] a, short from, short len, byte value) { Arrays.fill(a,from,from+len,value); return (short)(from+len); }
}
