package pantalla;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

import pantalla.ddc.Vcp;

/**
 * Named sets of monitor settings, stored as a properties file in the user's config folder:
 * {@code profile.<name>.<hex code>=<value>}.
 */
final class Profiles {

    /**
     * What a profile captures, in the order it is applied: the picture mode first, because
     * every mode has its own settings, then the color preset, because switching presets
     * resets the RGB gains.
     */
    static final List<Integer> CODES = List.of(
            Vcp.GB_PICTURE_MODE,
            Vcp.COLOR_PRESET,
            Vcp.RED_GAIN, Vcp.GREEN_GAIN, Vcp.BLUE_GAIN,
            Vcp.RED_BLACK_LEVEL, Vcp.GREEN_BLACK_LEVEL, Vcp.BLUE_BLACK_LEVEL,
            Vcp.BRIGHTNESS, Vcp.CONTRAST, Vcp.SHARPNESS,
            Vcp.VOLUME,
            Vcp.GB_BLACK_EQUALIZER, Vcp.GB_OVERDRIVE, Vcp.GB_AIM_STABILIZER,
            Vcp.GB_SUPER_RESOLUTION, Vcp.GB_LOW_BLUE_LIGHT,
            Vcp.GB_COLOR_TEMP, Vcp.GB_USER_RED, Vcp.GB_USER_GREEN, Vcp.GB_USER_BLUE,
            Vcp.GB_GAMMA, Vcp.GB_COLOR_VIBRANCE, Vcp.GB_ADVANCE_CONTRAST,
            0xE073, 0xE074, 0xE075, 0xE076, 0xE077, 0xE078,
            0xE079, 0xE07A, 0xE07B, 0xE07C, 0xE07D, 0xE07E);

    /** Gains are only meaningful (and only kept) for the User preset. */
    static final int USER_PRESET = 0x0B;

    private final Path file;
    private final Map<String, Map<Integer, Integer>> profiles = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

    Profiles() {
        this(configDir().resolve("profiles.properties"));
    }

    Profiles(Path file) {
        this.file = file;
        load();
    }

    Path file() {
        return file;
    }

    List<String> names() {
        return List.copyOf(profiles.keySet());
    }

    Map<Integer, Integer> get(String name) {
        return profiles.getOrDefault(name, Map.of());
    }

    void put(String name, Map<Integer, Integer> values) throws IOException {
        profiles.put(name, keep(values));
        save();
    }

    /**
     * The values worth storing, in application order. RGB gains are dropped unless the
     * preset is User: writing a gain switches most monitors to the User preset.
     */
    static Map<Integer, Integer> keep(Map<Integer, Integer> values) {
        Map<Integer, Integer> ordered = new LinkedHashMap<>();
        boolean userPreset = values.getOrDefault(Vcp.COLOR_PRESET, -1) == USER_PRESET;
        for (int code : CODES) {
            boolean gain = code == Vcp.RED_GAIN || code == Vcp.GREEN_GAIN || code == Vcp.BLUE_GAIN;
            // likewise the Gigabyte user levels belong to the User Define color temperature
            boolean userLevel = code == Vcp.GB_USER_RED || code == Vcp.GB_USER_GREEN || code == Vcp.GB_USER_BLUE;
            boolean userTemp = values.getOrDefault(Vcp.GB_COLOR_TEMP, -1) == 3;
            if (values.containsKey(code) && (!gain || userPreset) && (!userLevel || userTemp)) {
                ordered.put(code, values.get(code));
            }
        }
        return ordered;
    }

    void remove(String name) throws IOException {
        profiles.remove(name);
        save();
    }

    private void load() {
        if (!Files.isRegularFile(file)) {
            return;
        }
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(file)) {
            p.load(r);
        } catch (IOException e) {
            return;
        }
        Map<String, Map<Integer, Integer>> raw = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (String key : p.stringPropertyNames()) {
            // profile.<name>.<hex>; the name may contain dots, the code never does
            if (!key.startsWith("profile.")) {
                continue;
            }
            int dot = key.lastIndexOf('.');
            if (dot <= "profile.".length()) {
                continue;
            }
            String name = key.substring("profile.".length(), dot);
            try {
                int code = Integer.parseInt(key.substring(dot + 1), 16);
                int value = Integer.parseInt(p.getProperty(key).strip());
                raw.computeIfAbsent(name, n -> new TreeMap<>()).put(code, value);
            } catch (NumberFormatException ignored) {
                // skip malformed lines
            }
        }
        // re-order each profile into application order
        raw.forEach((name, values) -> {
            Map<Integer, Integer> ordered = new LinkedHashMap<>();
            CODES.stream().filter(values::containsKey).forEach(c -> ordered.put(c, values.get(c)));
            profiles.put(name, ordered);
        });
    }

    private void save() throws IOException {
        Files.createDirectories(file.getParent());
        Properties p = new Properties();
        profiles.forEach((name, values) ->
                values.forEach((code, value) ->
                        p.setProperty("profile.%s.%02X".formatted(name, code), Integer.toString(value))));
        try (Writer w = Files.newBufferedWriter(file)) {
            p.store(w, "pantalla profiles");
        }
    }

    static Path configDir() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        Path home = Path.of(System.getProperty("user.home"));
        if (os.contains("win")) {
            String appData = System.getenv("APPDATA");
            return (appData != null ? Path.of(appData) : home.resolve("AppData/Roaming")).resolve("pantalla");
        }
        if (os.contains("mac")) {
            return home.resolve("Library/Application Support/pantalla");
        }
        String xdg = System.getenv("XDG_CONFIG_HOME");
        return (xdg != null && !xdg.isBlank() ? Path.of(xdg) : home.resolve(".config")).resolve("pantalla");
    }
}
