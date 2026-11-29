package pantalla.os;

import java.util.Locale;

/** Which desktop platform this is, and the window class desktops match Pantalla's windows by. */
public final class Handlers {

    /** JavaFX names an app's windows after its Application class; the desktop entries say the same. */
    public static final String WM_CLASS = "pantalla.App";

    public enum Platform {
        LINUX,
        MAC,
        WINDOWS
    }

    private Handlers() {}

    public static Platform platform(String osName) {
        String os = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        if (os.contains("win")) return Platform.WINDOWS;
        if (os.contains("mac") || os.contains("darwin")) return Platform.MAC;
        return Platform.LINUX;
    }
}
