package javacard.framework;
public final class JCSystem {
    public static short[] makeTransientShortArray(short n, byte event) { return new short[n]; }
    public static final byte CLEAR_ON_DESELECT = 2;
    public static byte[] makeTransientByteArray(short length, byte event) { return new byte[length]; }
    private static byte depth;
    public static void beginTransaction() { depth=1; }
    public static void commitTransaction() { depth=0; }
    public static void abortTransaction() { depth=0; }
    public static byte getTransactionDepth() { return depth; }
}
