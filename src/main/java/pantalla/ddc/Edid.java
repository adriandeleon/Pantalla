package pantalla.ddc;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/** Just enough EDID parsing to name a monitor. */
public final class Edid {

    private static final byte[] HEADER = {0, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0};

    private Edid() {
    }

    public static boolean isValid(byte[] edid) {
        if (edid.length < 128) {
            return false;
        }
        for (int i = 0; i < HEADER.length; i++) {
            if (edid[i] != HEADER[i]) {
                return false;
            }
        }
        int sum = 0;
        for (int i = 0; i < 128; i++) {
            sum += edid[i] & 0xFF;
        }
        return (sum & 0xFF) == 0;
    }

    /** The monitor name from the 0xFC display descriptor, or manufacturer + product code. */
    public static String name(byte[] edid) {
        return descriptorText(edid, 0xFC).orElseGet(() -> manufacturer(edid) + " " + "%04X".formatted(productCode(edid)));
    }

    public static String manufacturer(byte[] edid) {
        int id = ((edid[8] & 0xFF) << 8) | (edid[9] & 0xFF);
        char a = (char) ('A' - 1 + ((id >> 10) & 0x1F));
        char b = (char) ('A' - 1 + ((id >> 5) & 0x1F));
        char c = (char) ('A' - 1 + (id & 0x1F));
        return "" + a + b + c;
    }

    public static int productCode(byte[] edid) {
        return (edid[10] & 0xFF) | ((edid[11] & 0xFF) << 8);
    }

    private static Optional<String> descriptorText(byte[] edid, int tag) {
        for (int offset = 54; offset <= 108; offset += 18) {
            boolean isDisplayDescriptor = edid[offset] == 0 && edid[offset + 1] == 0;
            if (isDisplayDescriptor && (edid[offset + 3] & 0xFF) == tag) {
                String text = new String(edid, offset + 5, 13, StandardCharsets.US_ASCII);
                int end = text.indexOf('\n');
                return Optional.of((end >= 0 ? text.substring(0, end) : text).strip());
            }
        }
        return Optional.empty();
    }
}
