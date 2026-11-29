package pantalla.os;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Turns this computer's display output off and on again, which makes the graphics card retrain
 * its DisplayPort link. A monitor shared with another computer can come back from that other
 * input with "no signal" although this computer still shows it as connected and active; this is
 * what brings the picture back. Linux only: GNOME through Mutter's D-Bus API, KDE through
 * kscreen-doctor, other X11 desktops through xset.
 */
public final class DisplayWake {

    /** How a desktop turns its displays off and on, as commands. */
    public record Method(String name, List<String> off, List<String> on, Optional<List<String>> isOff) {}

    private static final List<String> MUTTER = List.of("busctl", "--user", "set-property",
            "org.gnome.Mutter.DisplayConfig", "/org/gnome/Mutter/DisplayConfig",
            "org.gnome.Mutter.DisplayConfig", "PowerSaveMode", "i");

    private DisplayWake() {}

    /** The method for this desktop, if it has one. Pure, for tests. */
    public static Optional<Method> methodFor(Handlers.Platform platform, Map<String, String> env) {
        if (platform != Handlers.Platform.LINUX) {
            return Optional.empty();
        }
        String desktop = env.getOrDefault("XDG_CURRENT_DESKTOP", "").toUpperCase(Locale.ROOT);
        String session = env.getOrDefault("XDG_SESSION_TYPE", "").toLowerCase(Locale.ROOT);
        if (desktop.contains("GNOME")) {
            return Optional.of(new Method("GNOME", concat(MUTTER, "3"), concat(MUTTER, "0"),
                    Optional.of(List.of("busctl", "--user", "get-property", "org.gnome.Mutter.DisplayConfig",
                            "/org/gnome/Mutter/DisplayConfig", "org.gnome.Mutter.DisplayConfig", "PowerSaveMode"))));
        }
        if (desktop.contains("KDE")) {
            return Optional.of(new Method("KDE", List.of("kscreen-doctor", "--dpms", "off"),
                    List.of("kscreen-doctor", "--dpms", "on"), Optional.empty()));
        }
        if (session.equals("x11") || env.containsKey("DISPLAY") && !session.equals("wayland")) {
            return Optional.of(new Method("X11", List.of("xset", "dpms", "force", "off"),
                    List.of("xset", "dpms", "force", "on"), Optional.empty()));
        }
        return Optional.empty();
    }

    /** This desktop's method, if any. */
    public static Optional<Method> here() {
        return methodFor(Handlers.platform(System.getProperty("os.name", "")), System.getenv());
    }

    /**
     * Whether the desktop has blanked the display itself (idle power saving): then there's
     * nothing to wake, and the person's own input will wake it.
     */
    public static boolean desktopBlanked(Method method) {
        return method.isOff().map(cmd -> {
            try {
                String out = run(cmd);
                return !out.strip().equals("i 0");
            } catch (IOException | InterruptedException e) {
                return false;
            }
        }).orElse(false);
    }

    /** Display off, a pause, display on. Blocks for about {@code offMillis}; not on the FX thread. */
    public static void cycle(Method method, long offMillis) throws IOException, InterruptedException {
        run(method.off());
        try {
            Thread.sleep(offMillis);
        } finally {
            run(method.on()); // always turn it back on
        }
    }

    private static String run(List<String> cmd) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        if (!p.waitFor(5, TimeUnit.SECONDS)) {
            p.destroyForcibly();
            throw new IOException(cmd.getFirst() + " didn't finish");
        }
        return new String(p.getInputStream().readAllBytes());
    }

    private static List<String> concat(List<String> head, String last) {
        return java.util.stream.Stream.concat(head.stream(), java.util.stream.Stream.of(last)).toList();
    }
}
