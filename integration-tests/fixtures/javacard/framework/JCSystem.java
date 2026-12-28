package javacard.framework;
public final class JCSystem {
    public static short[] makeTransientShortArray(short n, byte event) { return new short[n]; }
    public static final byte CLEAR_ON_DESELECT = 2;
    public static final byte MEMORY_TYPE_PERSISTENT=0,MEMORY_TYPE_TRANSIENT_DESELECT=2;
    /** Sentinel: source doubles cannot measure a card heap or commit capacity. */
    public static short getAvailableMemory(byte type) { return -1; }
    public static short getUnusedCommitCapacity() { return -1; }
    public static short unavailableLength;
    public static byte[] makeTransientByteArray(short length, byte event) { if(length==unavailableLength)throw new SystemException(SystemException.NO_TRANSIENT_SPACE);return new byte[length]; }
    private static byte depth;
    public static void beginTransaction() { depth=1; }
    public static void commitTransaction() { depth=0; }
    public static void abortTransaction() { depth=0; }
    public static byte getTransactionDepth() { return depth; }
}
