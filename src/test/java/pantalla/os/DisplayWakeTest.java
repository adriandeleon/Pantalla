package pantalla.os;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class DisplayWakeTest {

    @Test
    void gnomeUsesMuttersPowerSaveMode() {
        DisplayWake.Method m = DisplayWake.methodFor(Handlers.Platform.LINUX,
                Map.of("XDG_CURRENT_DESKTOP", "ubuntu:GNOME", "XDG_SESSION_TYPE", "wayland")).orElseThrow();
        assertEquals("GNOME", m.name());
        assertEquals("3", m.off().getLast());
        assertEquals("0", m.on().getLast());
        assertTrue(m.off().contains("PowerSaveMode"));
        assertTrue(m.isOff().isPresent());
    }

    @Test
    void kdeUsesKscreenDoctor() {
        DisplayWake.Method m = DisplayWake.methodFor(Handlers.Platform.LINUX,
                Map.of("XDG_CURRENT_DESKTOP", "KDE", "XDG_SESSION_TYPE", "wayland")).orElseThrow();
        assertEquals(List.of("kscreen-doctor", "--dpms", "off"), m.off());
    }

    @Test
    void otherX11DesktopsUseXset() {
        DisplayWake.Method m = DisplayWake.methodFor(Handlers.Platform.LINUX,
                Map.of("XDG_CURRENT_DESKTOP", "XFCE", "XDG_SESSION_TYPE", "x11", "DISPLAY", ":0")).orElseThrow();
        assertEquals(List.of("xset", "dpms", "force", "on"), m.on());
    }

    @Test
    void unknownWaylandDesktopsAndOtherSystemsHaveNone() {
        assertTrue(DisplayWake.methodFor(Handlers.Platform.LINUX,
                Map.of("XDG_CURRENT_DESKTOP", "sway", "XDG_SESSION_TYPE", "wayland")).isEmpty());
        assertTrue(DisplayWake.methodFor(Handlers.Platform.WINDOWS, Map.of()).isEmpty());
        assertTrue(DisplayWake.methodFor(Handlers.Platform.MAC, Map.of()).isEmpty());
    }
}
