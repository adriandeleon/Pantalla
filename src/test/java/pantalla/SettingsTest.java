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

    @Test
    void homeInputIsPerMonitorAndRemembered() throws IOException {
        Path file = dir.resolve("settings.properties");
        Settings s = new Settings(file);
        org.junit.jupiter.api.Assertions.assertEquals(-1, s.homeInput("AORUS FI32U"));
        assertTrue(s.fixPicture());
        s.setHomeInput("AORUS FI32U", 0x0F);
        s.setFixPicture(false);
        Settings again = new Settings(file);
        org.junit.jupiter.api.Assertions.assertEquals(0x0F, again.homeInput("AORUS FI32U"));
        org.junit.jupiter.api.Assertions.assertEquals(-1, again.homeInput("Other"));
        assertFalse(again.fixPicture());
    }
}
