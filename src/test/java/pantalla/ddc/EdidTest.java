package pantalla.ddc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class EdidTest {

    /** A synthetic EDID: header, manufacturer "GBT", product 0x3270, optional 0xFC name, checksum. */
    private static byte[] edid(String name) {
        byte[] e = new byte[128];
        byte[] header = {0, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0};
        System.arraycopy(header, 0, e, 0, 8);
        int id = (('G' - 'A' + 1) << 10) | (('B' - 'A' + 1) << 5) | ('T' - 'A' + 1);
        e[8] = (byte) (id >> 8);
        e[9] = (byte) id;
        e[10] = 0x70;
        e[11] = 0x32;
        // descriptor 1: something else (a dummy timing), so the name has to be searched for
        e[54] = 0x01;
        if (name != null) {
            int offset = 72;
            e[offset + 3] = (byte) 0xFC;
            byte[] text = (name + "\n" + " ".repeat(13)).getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(text, 0, e, offset + 5, 13);
        }
        int sum = 0;
        for (int i = 0; i < 127; i++) {
            sum += e[i] & 0xFF;
        }
        e[127] = (byte) (256 - (sum & 0xFF));
        return e;
    }

    @Test
    void readsTheNameDescriptor() {
        byte[] e = edid("AORUS FI32U");
        assertTrue(Edid.isValid(e));
        assertEquals("AORUS FI32U", Edid.name(e));
    }

    @Test
    void withoutANameFallsBackToManufacturerAndProduct() {
        byte[] e = edid(null);
        assertEquals("GBT", Edid.manufacturer(e));
        assertEquals(0x3270, Edid.productCode(e));
        assertEquals("GBT 3270", Edid.name(e));
    }

    @Test
    void rejectsABadChecksumHeaderOrLength() {
        byte[] e = edid("X");
        e[127]++;
        assertFalse(Edid.isValid(e));
        byte[] h = edid("X");
        h[0] = 1;
        assertFalse(Edid.isValid(h));
        assertFalse(Edid.isValid(new byte[64]));
    }
}
