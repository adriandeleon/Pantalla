package pantalla;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsTest {

    @TempDir
    Path dir;

    @Test
    void defaultsAreOn() {
        Settings s = new Settings(dir.resolve("settings.properties"));
        assertTrue(s.tray());
        assertTrue(s.closeToTray());
        assertTrue(s.autostartInTray());
    }

    @Test
    void changesPersist() throws IOException {
        Path file = dir.resolve("sub/settings.properties");
        Settings s = new Settings(file);
        s.setTray(false);
        s.setCloseToTray(false);
        s.setAutostartInTray(false);
        Settings again = new Settings(file);
        assertFalse(again.tray());
        assertFalse(again.closeToTray());
        assertFalse(again.autostartInTray());
    }
}
