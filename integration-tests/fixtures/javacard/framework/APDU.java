package javacard.framework;
import java.util.Arrays;
public final class APDU {
    private final byte[] buffer = new byte[260], body;
    private final int chunk;
    private int offset;
    public byte[] response = new byte[0];
    public APDU(byte[] wire, int chunk) {
        System.arraycopy(wire,0,buffer,0,Math.min(5,wire.length));
        body = wire.length > 5 ? Arrays.copyOfRange(wire,5,Math.min(wire.length,5+(wire[4]&255))) : new byte[0]; this.chunk=chunk;
    }
    public byte[] getBuffer() { return buffer; }
    public short setIncomingAndReceive() { return receiveBytes((short)5); }
    public short receiveBytes(short at) {
        int n=Math.min(chunk,body.length-offset); System.arraycopy(body,offset,buffer,at,n); offset+=n; return (short)n;
    }
    public void setOutgoingAndSend(short at, short length) { response=Arrays.copyOfRange(buffer,at,at+length); }
}
