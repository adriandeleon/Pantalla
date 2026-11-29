package pantalla.ddc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;

import org.junit.jupiter.api.Test;

class VcpTest {

    @Test
    void onlySixAxisSaturationReadsBackDoubled() {
        assertEquals(2, Vcp.readScale(0xE073)); // red saturation
        assertEquals(1, Vcp.readScale(0xE074)); // red hue
        assertEquals(2, Vcp.readScale(0xE07D)); // last saturation
        assertEquals(1, Vcp.readScale(0xE07E)); // last hue
        assertEquals(1, Vcp.readScale(0xE07F));
        assertEquals(1, Vcp.readScale(Vcp.BRIGHTNESS));
    }

    @Test
    void optionListsHaveUniqueValues() {
        for (List<Vcp.Option> options : List.of(Vcp.COLOR_PRESETS, Vcp.INPUTS, Vcp.GB_PICTURE_MODES,
                Vcp.GB_OVERDRIVE_LEVELS, Vcp.GB_SUPER_RESOLUTION_LEVELS, Vcp.GB_COLOR_TEMPS, Vcp.GB_GAMMAS,
                Vcp.GB_CROSSHAIRS, Vcp.OFF_ON, Vcp.GB_KVM_PORTS, Vcp.GB_TIMERS, Vcp.GB_ADVANCE_CONTRAST_LEVELS,
                Vcp.FI32U_DISPLAY_MODES)) {
            assertEquals(options.size(), new HashSet<>(options.stream().map(Vcp.Option::value).toList()).size());
        }
    }

    @Test
    void pictureModesMatchTheMenu() {
        assertEquals(10, Vcp.GB_PICTURE_MODES.size());
        assertEquals("Standard", Vcp.GB_PICTURE_MODES.getFirst().label());
        assertEquals(new Vcp.Option(7, "Custom 1"), Vcp.GB_PICTURE_MODES.get(7));
    }

    @Test
    void gigabyteCodesAreVendorCodes() {
        for (int code : List.of(Vcp.GB_BLACK_EQUALIZER, Vcp.GB_OVERDRIVE, Vcp.GB_PICTURE_MODE, Vcp.GB_CROSSHAIR)) {
            assertTrue(DdcPacket.isVendor(code));
        }
    }

    @Test
    void inputNamesIncludeOnesNotOffered() {
        assertEquals("DisplayPort", Vcp.inputName(0x0F));
        assertEquals("DisplayPort 2 / USB-C (0x10)", Vcp.inputName(0x10));
        assertEquals("input 0x2A", Vcp.inputName(0x2A));
    }
}
