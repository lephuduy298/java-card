package vn.transport.card;

import javacard.framework.*;

/** Stage 1 only: all profile/PIN values are public fictional demo data. */
public final class TransportApplet extends Applet {
    private final OwnerPIN pin;
    private final byte[] incoming;
    private final byte[] profile;

    private TransportApplet() {
        pin = new OwnerPIN((byte) 5, (byte) 6);
        byte[] demoPin = { '1', '2', '3', '4', '5', '6' };
        pin.update(demoPin, (short) 0, (byte) 6);
        incoming = JCSystem.makeTransientByteArray((short) 255, JCSystem.CLEAR_ON_DESELECT);
        // TLV: 01 = card ID, 02 = UTF-8 name Nguyen Van An (with Vietnamese accents).
        profile = new byte[] { 1, 0, 10, 'D','E','M','O','0','0','0','0','0','1',
            2, 0, 16, 'N','g','u','y',(byte)0xE1,(byte)0xBB,(byte)0x85,'n',' ',
            'V',(byte)0xC4,(byte)0x83,'n',' ','A','n' };
        register();
    }

    public static void install(byte[] data, short offset, byte length) { new TransportApplet(); }
    public boolean select() { pin.reset(); return true; }
    public void deselect() { pin.reset(); }

    public void process(APDU apdu) {
        try {
            dispatch(apdu);
        } catch (ISOException e) {
            throw e;
        } catch (RuntimeException e) {
            pin.reset();
            ISOException.throwIt((short) 0x6F00);
        } finally {
            Util.arrayFillNonAtomic(incoming, (short) 0, (short) incoming.length, (byte) 0);
        }
    }

    private void dispatch(APDU apdu) {
        if (selectingApplet()) { pin.reset(); return; }
        byte[] b = apdu.getBuffer();
        if (b[ISO7816.OFFSET_CLA] != (byte) 0x80) ISOException.throwIt(ISO7816.SW_CLA_NOT_SUPPORTED);
        byte ins = b[ISO7816.OFFSET_INS];
        if (ins != 0x10 && ins != 0x11 && ins != 0x20 && ins != 0x30)
            ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        // A new VERIFY always invalidates the previous grant, even with bad headers.
        if (ins == 0x20) pin.reset();
        if (b[ISO7816.OFFSET_P1] != 0 || b[ISO7816.OFFSET_P2] != 0)
            ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
        // Java Card 2.2.1: short APDU only (no extended-length API).
        short length = (short)(b[ISO7816.OFFSET_LC] & 0xFF);
        short got = apdu.setIncomingAndReceive();
        short total = 0;
        while (got > 0) {
            if ((short)(total + got) > length || (short)(total + got) > 255)
                ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
            Util.arrayCopyNonAtomic(b, ISO7816.OFFSET_CDATA, incoming, total, got);
            total += got;
            if (total == length) break;
            got = apdu.receiveBytes(ISO7816.OFFSET_CDATA);
        }
        if (total != length) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        if (ins == 0x20) { verify(length); return; }
        if (length != 0) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        if (ins == 0x11) { pin.reset(); return; }
        if (ins == 0x10) {
            b[0] = 1; // protocol
            b[1] = pin.getTriesRemaining() == 0 ? (byte) 2 : (byte) 1; // active/blocked
            b[2] = pin.getTriesRemaining();
            b[3] = 1; // capability: demo profile, no AES
            apdu.setOutgoingAndSend((short) 0, (short) 4);
            return;
        }
        if (!pin.isValidated()) ISOException.throwIt(ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED);
        Util.arrayCopyNonAtomic(profile, (short) 0, b, (short) 0, (short) profile.length);
        apdu.setOutgoingAndSend((short) 0, (short) profile.length);
    }

    private void verify(short length) {
        if (pin.getTriesRemaining() == 0) ISOException.throwIt((short) 0x6983);
        boolean format = length == 6;
        short i;
        for (i = 0; i < length; i++)
            if (incoming[i] < '0' || incoming[i] > '9') format = false;
        // Invalid format consumes one attempt too; length zero cannot match a six-byte PIN.
        boolean valid = pin.check(incoming, (short) 0, format ? (byte) 6 : (byte) 0);
        if (!valid) ISOException.throwIt((short)(0x63C0 | pin.getTriesRemaining()));
    }
}
