package pantalla;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** App preferences, in {@code settings.properties} next to the profiles. */
final class Settings {

    private final Path file;
    private final Properties p = new Properties();

    Settings() {
        this(Profiles.configDir().resolve("settings.properties"));
    }

    Settings(Path file) {
        this.file = file;
        if (Files.isRegularFile(file)) {
            try (Reader r = Files.newBufferedReader(file)) {
                p.load(r);
            } catch (IOException ignored) {
                // defaults
            }
        }
    }

    /** Show an icon in the system tray / menu bar. */
    boolean tray() {
        return bool("tray", true);
    }

    /** Closing the window keeps Pantalla running in the tray (only when a tray icon exists). */
    boolean closeToTray() {
        return bool("closeToTray", true);
    }

    /** When started at login, come up behind the tray icon rather than showing the window. */
    boolean autostartInTray() {
        return bool("autostartInTray", true);
    }

    void setAutostartInTray(boolean on) throws IOException {
        set("autostartInTray", on);
    }

    /** Retrain the display link while the monitor shows another computer, so the picture comes back. */
    boolean fixPicture() {
        return bool("fixPicture", true);
    }

    void setFixPicture(boolean on) throws IOException {
        set("fixPicture", on);
    }

    /**
     * The monitor input this computer is connected to (an MCCS input code), learned while
     * Pantalla's window had focus; -1 until then. Keyed by monitor name.
     */
    int homeInput(String monitor) {
        try {
            return Integer.parseInt(p.getProperty("homeInput." + monitor, "-1").strip());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    void setHomeInput(String monitor, int input) throws IOException {
        p.setProperty("homeInput." + monitor, Integer.toString(input));
        save();
    }

    void setTray(boolean on) throws IOException {
        set("tray", on);
    }

    void setCloseToTray(boolean on) throws IOException {
        set("closeToTray", on);
    }

    private boolean bool(String key, boolean fallback) {
        String v = p.getProperty(key);
        return v == null ? fallback : Boolean.parseBoolean(v.strip());
    }

    private void set(String key, boolean value) throws IOException {
        p.setProperty(key, Boolean.toString(value));
        save();
    }

    private void save() throws IOException {
        Files.createDirectories(file.getParent());
        try (Writer w = Files.newBufferedWriter(file)) {
            p.store(w, "Pantalla settings");
        }
    }
}
