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
    public static final int GB_COLOR_TEMP = 0xE003;        // see GB_COLOR_TEMPS
    public static final int GB_USER_RED = 0xE004;          // 0–100, User Define color temp.
    public static final int GB_USER_GREEN = 0xE005;
    public static final int GB_USER_BLUE = 0xE006;
    public static final int GB_GAMMA = 0xE007;             // 0 off, 1 = 1.8, …
    public static final int GB_COLOR_VIBRANCE = 0xE008;    // 0–20, default 10
    public static final int GB_CROSSHAIR = 0xE037;         // 0 off, 1–4 styles
    public static final int GB_REFRESH_OVERLAY = 0xE022;   // Game Assist: refresh rate on screen, 0/1
    public static final int GB_TIMER = 0xE023;             // Game Assist: 0 off, 1 count up, 2 count down
    public static final int GB_COUNTER = 0xE028;           // Game Assist: gaming counter on screen, 0/1
    public static final int GB_ADVANCE_CONTRAST = 0xE031;  // 0–2
    public static final int GB_KVM = 0xE069;               // 0 USB-B, 1 USB-C
    /**
     * 6 axis Color: saturation then hue for each color, from 0xE073 to 0xE07E, both 0–100 as in
     * the menu. Saturation is written in menu units but read back doubled (menu 50 reads 100).
     */
    public static final int GB_SIX_AXIS_FIRST = 0xE073;
    /**
     * What a read of {@code code} must be divided by to get the value a write takes: 2 for the
     * FI32U's 6 axis saturation, 1 for everything else.
     */
    public static int readScale(int code) {
        int i = code - GB_SIX_AXIS_FIRST;
        return i >= 0 && i < 12 && i % 2 == 0 ? 2 : 1;
    }

    public static final List<String> GB_SIX_AXIS_NAMES = List.of("Red", "Green", "Blue", "Cyan", "Magenta", "Yellow");

    /** Normal (1) and Warm (2) confirmed on the FI32U; the rest follow gbmonctl's M32U notes. */
    public static final List<Option> GB_COLOR_TEMPS = List.of(
            new Option(0, "Cool"), new Option(1, "Normal"), new Option(2, "Warm"),
            new Option(3, "User Define"), new Option(4, "4"));

    /** Off (0) and 1.8 (1) confirmed; 2.0–2.6 follow the usual Gigabyte list. */
    public static final List<Option> GB_GAMMAS = List.of(
            new Option(0, "Off"), new Option(1, "1.8"), new Option(2, "2.0"), new Option(3, "2.2"),
            new Option(4, "2.4"), new Option(5, "2.6"));

    /** The KVM switch: which USB upstream port (and the input bound to it) the monitor uses. */
    public static final List<Option> GB_KVM_PORTS = List.of(new Option(0, "USB-B"), new Option(1, "USB-C"));

    /** Off and Count Up confirmed; Count Down from the manual's order. */
    public static final List<Option> GB_TIMERS = List.of(
            new Option(0, "Off"), new Option(1, "Count up"), new Option(2, "Count down"));

    public static final List<Option> GB_ADVANCE_CONTRAST_LEVELS = List.of(
            new Option(0, "Off"), new Option(1, "1"), new Option(2, "2"));

    /**
     * Display scaling (0x86) as the FI32U's Display Mode: the only values it accepts. 1:1 (greyed
     * out at native resolution) and the 22–27-inch modes have values not yet known.
     */
    public static final List<Option> FI32U_DISPLAY_MODES = List.of(new Option(0x02, "Full"), new Option(0x05, "Aspect"));

    public static final List<Option> GB_CROSSHAIRS = List.of(
            new Option(0, "Off"), new Option(1, "1"), new Option(2, "2"), new Option(3, "3"), new Option(4, "4"));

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

    /** A readable name for an input code, including ones Pantalla doesn't offer to switch to. */
    public static String inputName(int code) {
        for (Option o : INPUTS) {
            if (o.value() == code) {
                return o.label();
            }
        }
        return code == 0x10 ? "DisplayPort 2 / USB-C (0x10)" : "input 0x%02X".formatted(code);
    }

    private Vcp() {
    }
}
