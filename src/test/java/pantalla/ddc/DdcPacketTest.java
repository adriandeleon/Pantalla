package pantalla.ddc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Framing and parsing, against packets and replies captured from an AORUS FI32U. */
class DdcPacketTest {

    private static byte[] bytes(String hex) {
        String[] parts = hex.trim().split("\\s+");
        byte[] out = new byte[parts.length];
        for (int i = 0; i < parts.length; i++) {
            out[i] = (byte) Integer.parseInt(parts[i], 16);
        }
        return out;
    }

    /** A reply with a correct checksum, for building ones the monitor didn't send. */
    private static byte[] reply(int... b) {
        byte[] r = new byte[b.length + 1];
        for (int i = 0; i < b.length; i++) {
            r[i] = (byte) b[i];
        }
        r[b.length] = (byte) DdcPacket.xor(0x50, r, 0, b.length);
        return r;
    }

    @Test
    void getRequestIsFramedWithTheHostChecksum() {
        // the well-known brightness request: 51 82 01 10 AC
        assertArrayEquals(bytes("51 82 01 10 ac"), DdcPacket.getRequest(0x10));
    }

    @Test
    void setRequestCarriesTheValueBigEndian() {
        assertArrayEquals(bytes("51 84 03 10 00 28 80"), DdcPacket.setRequest(0x10, 40));
        assertArrayEquals(bytes("51 84 03 10 01 2c 85"), DdcPacket.setRequest(0x10, 300));
    }

    @Test
    void vendorCodesAddTheSubCodeByte() {
        assertTrue(DdcPacket.isVendor(0xE002));
        assertFalse(DdcPacket.isVendor(0xE0));
        assertArrayEquals(bytes("51 83 01 e0 02 5f"), DdcPacket.getRequest(0xE002));
        assertArrayEquals(bytes("51 85 03 e0 02 00 0a 51"), DdcPacket.setRequest(0xE002, 10));
    }

    @Test
    void parsesAStandardReply() throws DdcException {
        VcpReply r = DdcPacket.parseGetReply(0x10, bytes("6e 88 02 00 10 00 00 64 00 28 e8"));
        assertEquals(new VcpReply(0x10, 40, 100), r);
    }

    @Test
    void parsesAVendorReply() throws DdcException {
        // Low Blue Light: max 10, currently 0
        assertEquals(new VcpReply(0xE00B, 0, 10),
                DdcPacket.parseGetReply(0xE00B, bytes("6e 88 02 00 e0 0b 00 0a 00 00 55")));
    }

    @Test
    void aVendorReplyForAnotherSubCodeIsAWrongCode() {
        // unknown sub-codes are answered with a copy of the previous reply
        assertThrows(DdcPacket.WrongCode.class,
                () -> DdcPacket.parseGetReply(0xE0FE, bytes("6e 88 02 00 e0 02 00 14 00 0a 48")));
    }

    @Test
    void aReplyForAnotherFeatureIsRetried() {
        assertThrows(DdcPacket.Retry.class,
                () -> DdcPacket.parseGetReply(0x12, bytes("6e 88 02 00 10 00 00 64 00 28 e8")));
    }

    @Test
    void aBadChecksumIsRetriedButIsNotAWrongCode() {
        DdcPacket.Retry e = assertThrows(DdcPacket.Retry.class,
                () -> DdcPacket.parseGetReply(0x10, bytes("6e 88 02 00 10 00 00 64 00 28 e9")));
        assertFalse(e instanceof DdcPacket.WrongCode);
    }

    @Test
    void theNullMessageMeansBusy() {
        assertThrows(DdcPacket.Retry.class, () -> DdcPacket.parseGetReply(0x10, bytes("6e 80 be")));
    }

    @Test
    void aShortReplyIsRetried() {
        assertThrows(DdcPacket.Retry.class, () -> DdcPacket.parseGetReply(0x10, bytes("6e 88 02 00 10")));
    }

    @Test
    void anErrorResultMeansUnsupported() {
        byte[] r = reply(0x6e, 0x88, 0x02, 0x01, 0x42, 0x00, 0x00, 0x00, 0x00, 0x00);
        assertThrows(DdcException.Unsupported.class, () -> DdcPacket.parseGetReply(0x42, r));
    }

    @Test
    void optionIsTheLowByte() {
        assertEquals(0x0F, new VcpReply(0x60, 0x010F, 0x1B).option());
    }
}
