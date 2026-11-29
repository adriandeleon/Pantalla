package pantalla;

import java.io.IOException;

import pantalla.os.DisplayWake;

/**
 * Brings the picture back without starting JavaFX: turns this computer's display output off for
 * three seconds and on again. The entry point for a keyboard shortcut
 * ({@code java -p … -m pantalla/pantalla.Wake}); {@code pantalla --wake} does the same through the
 * app's launcher.
 */
public final class Wake {

    static final long OFF_MILLIS = 3000;

    private Wake() {}

    public static void main(String[] args) {
        System.exit(run());
    }

    static int run() {
        var method = DisplayWake.here();
        if (method.isEmpty()) {
            System.err.println("pantalla: bringing the picture back isn't supported on this desktop");
            return 2;
        }
        try {
            DisplayWake.cycle(method.get(), OFF_MILLIS);
            return 0;
        } catch (IOException | InterruptedException e) {
            System.err.println("pantalla: " + e.getMessage());
            return 1;
        }
    }
}
