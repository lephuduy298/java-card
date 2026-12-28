package javacard.framework;
import java.util.Arrays;
/** Behavioral test double, NOT proof of JCIDE persistence or implementation. */
public final class OwnerPIN {
    private final byte limit;
    private byte tries;
    private byte[] value;
    private boolean validated;
    public OwnerPIN(byte limit, byte max) { this.limit=limit; tries=limit; }
    public void update(byte[] b, short off, byte len) { value=Arrays.copyOfRange(b,off,off+len); tries=limit; validated=false; }
    public void reset() { if (validated) tries=limit; validated=false; }
    public void resetAndUnblock() { tries=limit; validated=false; }
    public boolean check(byte[] b, short off, byte len) {
        validated=false;
        if (tries == 0) return false;
        tries--;
        if (len == value.length && Arrays.equals(value,Arrays.copyOfRange(b,off,off+len))) { validated=true; tries=limit; }
        return validated;
    }
    public byte getTriesRemaining() { return tries; }
    public boolean isValidated() { return validated; }
}
