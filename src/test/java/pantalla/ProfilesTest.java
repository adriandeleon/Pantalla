package pantalla;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pantalla.ddc.Vcp;

class ProfilesTest {

    @TempDir
    Path dir;

    @Test
    void gainsAreKeptOnlyForTheUserPreset() {
        Map<Integer, Integer> user = Profiles.keep(Map.of(Vcp.COLOR_PRESET, 0x0B, Vcp.RED_GAIN, 120, Vcp.BRIGHTNESS, 40));
        assertTrue(user.containsKey(Vcp.RED_GAIN));
        Map<Integer, Integer> srgb = Profiles.keep(Map.of(Vcp.COLOR_PRESET, 0x01, Vcp.RED_GAIN, 120, Vcp.BRIGHTNESS, 40));
        assertFalse(srgb.containsKey(Vcp.RED_GAIN));
        assertEquals(40, srgb.get(Vcp.BRIGHTNESS));
    }

    @Test
    void gigabyteUserLevelsAreKeptOnlyForUserDefine() {
        assertTrue(Profiles.keep(Map.of(Vcp.GB_COLOR_TEMP, 3, Vcp.GB_USER_RED, 90)).containsKey(Vcp.GB_USER_RED));
        assertFalse(Profiles.keep(Map.of(Vcp.GB_COLOR_TEMP, 1, Vcp.GB_USER_RED, 90)).containsKey(Vcp.GB_USER_RED));
    }

    @Test
    void valuesComeOutInApplicationOrder() {
        Map<Integer, Integer> kept = Profiles.keep(Map.of(
                Vcp.BRIGHTNESS, 40, Vcp.GB_PICTURE_MODE, 7, Vcp.COLOR_PRESET, 6, Vcp.GB_GAMMA, 0));
        // picture mode first (each mode has its own settings), then the preset
        assertEquals(List.of(Vcp.GB_PICTURE_MODE, Vcp.COLOR_PRESET, Vcp.BRIGHTNESS, Vcp.GB_GAMMA),
                List.copyOf(kept.keySet()));
    }

    @Test
    void codesAProfileDoesNotHoldAreDropped() {
        assertFalse(Profiles.keep(Map.of(Vcp.INPUT_SOURCE, 0x0F)).containsKey(Vcp.INPUT_SOURCE));
    }

    @Test
    void savesAndLoadsIncludingNamesWithDotsAndVendorCodes() throws IOException {
        Path file = dir.resolve("profiles.properties");
        Profiles profiles = new Profiles(file);
        profiles.put("Night v1.2", Map.of(Vcp.BRIGHTNESS, 10, Vcp.GB_BLACK_EQUALIZER, 14));
        profiles.put("Gaming", Map.of(Vcp.BRIGHTNESS, 80));

        Profiles again = new Profiles(file);
        assertEquals(List.of("Gaming", "Night v1.2"), again.names());
        assertEquals(Map.of(Vcp.BRIGHTNESS, 10, Vcp.GB_BLACK_EQUALIZER, 14), again.get("night v1.2"));

        again.remove("Gaming");
        assertEquals(List.of("Night v1.2"), new Profiles(file).names());
    }

    @Test
    void anUnknownProfileIsEmpty() {
        assertTrue(new Profiles(dir.resolve("none.properties")).get("x").isEmpty());
    }
}
