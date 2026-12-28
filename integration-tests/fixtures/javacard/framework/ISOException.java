package javacard.framework;
public class ISOException extends RuntimeException {
    public final short sw;
    private ISOException(short sw) { this.sw = sw; }
    public short getReason(){return sw;}
    public static void throwIt(short sw) { throw new ISOException(sw); }
}
