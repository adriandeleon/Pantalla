package pantalla.ddc;

import java.util.List;

/** The MCCS (Monitor Control Command Set) feature codes and option values the app uses. */
public final class Vcp {

    public static final int BRIGHTNESS = 0x10;
    public static final int CONTRAST = 0x12;
    public static final int COLOR_PRESET = 0x14;
    public static final int RED_GAIN = 0x16;
    public static final int GREEN_GAIN = 0x18;
    public static final int BLUE_GAIN = 0x1A;
    public static final int INPUT_SOURCE = 0x60;
    public static final int VOLUME = 0x62;
    public static final int SHARPNESS = 0x87;
    public static final int POWER_MODE = 0xD6;

    /** 0x01 = nothing changed, 0x02 = settings changed (by the monitor's buttons or by us). Write 0x01 to clear. */
    public static final int NEW_CONTROL_VALUE = 0x02;
    public static final int NEW_CONTROL_NONE = 0x01;
    public static final int NEW_CONTROL_CHANGED = 0x02;

    public static final int RESTORE_FACTORY = 0x04;
    public static final int RESTORE_BRIGHTNESS_CONTRAST = 0x05;
    public static final int RESTORE_COLOR = 0x08;

    /** Kelvin per step of {@link #COLOR_TEMP_REQUEST}. */
    public static final int COLOR_TEMP_INCREMENT = 0x0B;
    /** Color temperature = 3000 K + value × increment. */
    public static final int COLOR_TEMP_REQUEST = 0x0C;

    public static final int RED_BLACK_LEVEL = 0x6C;
    public static final int GREEN_BLACK_LEVEL = 0x6E;
    public static final int BLUE_BLACK_LEVEL = 0x70;

    public static final int DISPLAY_SCALING = 0x86;
    /** Refresh rate in 0.01 Hz. */
    public static final int VERTICAL_FREQUENCY = 0xAE;
    public static final int CONTROLLER_TYPE = 0xC8;
    /** Firmware version: high byte of current = major, low byte = minor. */
    public static final int FIRMWARE_LEVEL = 0xC9;
    public static final int VCP_VERSION = 0xDF;

    /** D6 value that puts the display in DPM "off" (standby). */
    public static final int POWER_STANDBY = 0x04;

    /** MCCS 0x86 values. */
    public static String scalingName(int value) {
        return switch (value) {
            case 0x01 -> "No scaling (1:1)";
            case 0x02 -> "Fill, keep aspect ratio";
            case 0x03 -> "Fill height, keep aspect ratio";
            case 0x04 -> "Fill width, keep aspect ratio";
            case 0x05 -> "Fill height, stretched";
            case 0x06 -> "Fill width, stretched";
            case 0x07, 0x08 -> "Stretched";
            default -> "0x%02X".formatted(value);
        };
    }

    /** MCCS 0xC8 display controller manufacturers (subset). */
    public static String controllerName(int value) {
        return switch (value) {
            case 0x01 -> "Conexant";
            case 0x02 -> "Genesis Microchip";
            case 0x03 -> "Macronix";
            case 0x04 -> "IDT";
            case 0x05 -> "Mstar";
            case 0x06 -> "Myson";
            case 0x07 -> "Philips";
            case 0x08 -> "PixelWorks";
            case 0x09 -> "Realtek";
            case 0x0A -> "Sage";
            case 0x0B -> "Silicon Image";
            case 0x0C -> "SmartASIC";
            case 0x0D -> "STMicroelectronics";
            case 0x0E -> "Topro";
            case 0x0F -> "Trumpion";
            case 0x10 -> "Welltrend";
            case 0x11 -> "Samsung";
            case 0x12 -> "Novatek";
            case 0x13 -> "STK";
            case 0x14 -> "Silicon Optics";
            default -> "0x%02X".formatted(value);
        };
    }

    public record Option(int value, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    /** MCCS color presets. Monitors usually support a subset. */
    public static final List<Option> COLOR_PRESETS = List.of(
            new Option(0x01, "sRGB"),
            new Option(0x02, "Native"),
            new Option(0x04, "5000 K"),
            new Option(0x05, "6500 K"),
            new Option(0x06, "7500 K"),
            new Option(0x08, "9300 K"),
            new Option(0x0B, "User"));

    /**
     * Input sources. 0x0F–0x12 are MCCS standard values. USB-C has no standard value:
     * 0x1B is what several vendors use, but it is not confirmed for every monitor.
     */
    public static final List<Option> INPUTS = List.of(
            new Option(0x0F, "DisplayPort"),
            new Option(0x11, "HDMI 1"),
            new Option(0x12, "HDMI 2"),
            new Option(0x1B, "USB-C"));

    // ------------------------------------------------------------------
    // Gigabyte / AORUS manufacturer codes: VCP 0xE0 plus a sub-code byte, written here as
    // one 16-bit number. Decoded on an AORUS FI32U by changing each setting in the OSD and
    // watching which sub-code moved; the same scheme is used by Gigabyte's OSD Sidekick
    // (over USB) on the M27Q/M32U family. Each picture mode keeps its own values.

    public static final int GB_BLACK_EQUALIZER = 0xE002;   // 0–20, default 10
    public static final int GB_OVERDRIVE = 0xE009;         // 0–4
    public static final int GB_AIM_STABILIZER = 0xE00A;    // 0 off, 1 on
    public static final int GB_LOW_BLUE_LIGHT = 0xE00B;    // 0–10, 0 = off
    public static final int GB_SUPER_RESOLUTION = 0xE00D;  // 0 off, 1–4
    public static final int GB_PICTURE_MODE = 0xE02C;      // 0–9

    /** In the order of the FI32U's menu. */
    public static final List<Option> GB_PICTURE_MODES = List.of(
            new Option(0, "Standard"), new Option(1, "Arcade"), new Option(2, "FPS"),
            new Option(3, "RTS/RPG"), new Option(4, "Movie"), new Option(5, "Reader"),
            new Option(6, "sRGB"), new Option(7, "Custom 1"), new Option(8, "Custom 2"),
            new Option(9, "Custom 3"));

    public static final List<Option> GB_OVERDRIVE_LEVELS = List.of(
            new Option(0, "Off"), new Option(1, "Smart OD"), new Option(2, "Picture Quality"),
            new Option(3, "Balance"), new Option(4, "Speed"));

    public static final List<Option> OFF_ON = List.of(new Option(0, "Off"), new Option(1, "On"));

    public static final List<Option> GB_SUPER_RESOLUTION_LEVELS = numbered(0, 4, new Option(0, "Off"));

    /** Options {@code from..to}, labelled with their number unless {@code named} gives a name. */
    private static List<Option> numbered(int from, int to, Option... named) {
        java.util.Map<Integer, String> names = new java.util.HashMap<>();
        for (Option o : named) {
            names.put(o.value(), o.label());
        }
        java.util.List<Option> all = new java.util.ArrayList<>();
        for (int v = from; v <= to; v++) {
            all.add(new Option(v, names.getOrDefault(v, Integer.toString(v))));
        }
        return List.copyOf(all);
    }

    private Vcp() {
    }
}
