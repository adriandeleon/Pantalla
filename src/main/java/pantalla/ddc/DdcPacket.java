package pantalla.ddc;

/**
 * DDC/CI message framing (VESA DDC/CI 1.1) for platforms where we talk to the
 * monitor's I2C bus ourselves (Linux, macOS). Windows does this inside dxva2.dll.
 *
 * <p>Messages go to I2C slave address 0x37 (0x6E as an 8-bit write address).
 * A host→display packet is {@code 0x51, 0x80|len, payload..., checksum}, where the
 * checksum XORs 0x6E with every byte before it. A display→host reply is
 * {@code 0x6E, 0x80|len, payload..., checksum}, where the checksum XORs 0x50 with
 * every byte before it.
 */
public final class DdcPacket {

    /** 7-bit I2C address of the DDC/CI endpoint. */
    public static final int DDC_ADDRESS = 0x37;
    /** 7-bit I2C address of the EDID EEPROM. */
    public static final int EDID_ADDRESS = 0x50;
    /** Source-address byte the host puts in front of every packet. */
    public static final int HOST_ADDRESS = 0x51;

    /** Length of a "Get VCP Feature" reply, including source address and checksum. */
    public static final int GET_REPLY_LENGTH = 11;

    private static final int OP_GET_VCP = 0x01;
    private static final int OP_GET_VCP_REPLY = 0x02;
    private static final int OP_SET_VCP = 0x03;

    private DdcPacket() {
    }

    /**
     * True for a two-byte manufacturer code such as {@code 0xE002}. Some monitors (Gigabyte's
     * Realtek-based ones) keep their gaming features behind VCP 0xE0 plus a sub-code byte;
     * the frames are ordinary Get/Set VCP messages with one extra code byte.
     */
    public static boolean isVendor(int code) {
        return code > 0xFF;
    }

    /** Full "Get VCP Feature" packet, starting with the 0x51 host address byte. */
    public static byte[] getRequest(int code) {
        return isVendor(code)
                ? frame(OP_GET_VCP, code >> 8, code & 0xFF)
                : frame(OP_GET_VCP, code);
    }

    /** Full "Set VCP Feature" packet, starting with the 0x51 host address byte. */
    public static byte[] setRequest(int code, int value) {
        return isVendor(code)
                ? frame(OP_SET_VCP, code >> 8, code & 0xFF, (value >> 8) & 0xFF, value & 0xFF)
                : frame(OP_SET_VCP, code, (value >> 8) & 0xFF, value & 0xFF);
    }

    private static byte[] frame(int... payload) {
        byte[] p = new byte[payload.length + 3];
        p[0] = (byte) HOST_ADDRESS;
        p[1] = (byte) (0x80 | payload.length);
        for (int i = 0; i < payload.length; i++) {
            p[i + 2] = (byte) payload[i];
        }
        p[p.length - 1] = (byte) xor(0x6E, p, 0, p.length - 1);
        return p;
    }

    /**
     * Decodes a "Get VCP Feature" reply.
     *
     * @throws Retry if the monitor sent a null message (busy) or a corrupt reply
     */
    public static VcpReply parseGetReply(int code, byte[] r) throws DdcException {
        if (r.length >= 3 && (r[1] & 0xFF) == 0x80) {
            throw new Retry("monitor sent a null message (busy)");
        }
        if (r.length < GET_REPLY_LENGTH) {
            throw new Retry("short reply (" + r.length + " bytes)");
        }
        int checksum = xor(0x50, r, 0, GET_REPLY_LENGTH - 1);
        if ((r[GET_REPLY_LENGTH - 1] & 0xFF) != checksum) {
            throw new Retry("bad checksum in reply " + hex(r));
        }
        if ((r[1] & 0xFF) != 0x88 || (r[2] & 0xFF) != OP_GET_VCP_REPLY) {
            throw new Retry("unexpected reply " + hex(r));
        }
        if (isVendor(code)) {
            // a two-byte reply carries the sub-code where a one-byte reply has its type byte
            int replied = ((r[4] & 0xFF) << 8) | (r[5] & 0xFF);
            if (replied != code) {
                // the monitor answers unknown sub-codes by repeating its previous reply
                throw new WrongCode("reply is for feature 0x%04X, not 0x%04X".formatted(replied, code));
            }
        } else if ((r[4] & 0xFF) != code) {
            throw new WrongCode("reply is for feature 0x%02X, not 0x%02X".formatted(r[4] & 0xFF, code));
        }
        if (r[3] != 0) {
            throw new DdcException.Unsupported(code);
        }
        int max = ((r[6] & 0xFF) << 8) | (r[7] & 0xFF);
        int current = ((r[8] & 0xFF) << 8) | (r[9] & 0xFF);
        return new VcpReply(code, current, max);
    }

    public static int xor(int seed, byte[] bytes, int from, int to) {
        int x = seed;
        for (int i = from; i < to; i++) {
            x ^= bytes[i] & 0xFF;
        }
        return x;
    }

    public static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append("%02x".formatted(b & 0xFF));
        }
        return sb.toString();
    }

    /** A transient failure: asking again usually works. */
    public static class Retry extends DdcException {
        public Retry(String message) {
            super(message);
        }
    }

    /**
     * A clean reply for a different feature. Usually a collision too, but a monitor that keeps
     * answering a manufacturer code this way doesn't have it.
     */
    public static final class WrongCode extends Retry {
        public WrongCode(String message) {
            super(message);
        }
    }
}
