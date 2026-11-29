package pantalla;

import java.util.List;

import pantalla.ddc.DdcException;
import pantalla.ddc.DdcMonitor;
import pantalla.ddc.DdcPlatform;
import pantalla.ddc.Vcp;
import pantalla.ddc.VcpReply;

/**
 * Command-line check of the DDC backend, without the UI:
 * lists monitors and reads the features the app shows.
 * With arguments {@code set <hex code> <value>} it also writes one feature on the first monitor.
 */
public final class Probe {

    public static void main(String[] args) throws Exception {
        DdcPlatform platform = DdcPlatform.current();
        System.out.println("Backend: " + platform.description());
        List<DdcMonitor> monitors = platform.discover();
        if (monitors.isEmpty()) {
            System.out.println("No monitors found.");
            return;
        }
        try {
            if (args.length == 3 && args[0].equals("set")) {
                DdcMonitor m = monitors.getFirst();
                m.set(Integer.parseInt(args[1], 16), Integer.parseInt(args[2]));
                System.out.println("Set 0x" + args[1] + " = " + args[2] + " on " + m.name());
            }
            for (DdcMonitor m : monitors) {
                System.out.println(m.name() + "  (" + m.location() + ")");
                int[] codes = {Vcp.BRIGHTNESS, Vcp.CONTRAST, Vcp.COLOR_PRESET, Vcp.RED_GAIN, Vcp.GREEN_GAIN,
                        Vcp.BLUE_GAIN, Vcp.INPUT_SOURCE, Vcp.VOLUME, Vcp.SHARPNESS, Vcp.POWER_MODE};
                for (int code : codes) {
                    long t = System.nanoTime();
                    String result;
                    try {
                        VcpReply r = m.get(code);
                        result = "current=%d max=%d (option 0x%02X)".formatted(r.current(), r.max(), r.option());
                    } catch (DdcException e) {
                        result = "error: " + e.getMessage();
                    }
                    System.out.printf("  0x%02X  %-40s %4d ms%n", code, result, (System.nanoTime() - t) / 1_000_000);
                }
            }
        } finally {
            monitors.forEach(DdcMonitor::close);
        }
    }
}
