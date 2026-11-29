package pantalla.ddc;

import java.util.List;
import java.util.Locale;

import pantalla.ddc.linux.LinuxPlatform;
import pantalla.ddc.mac.MacPlatform;
import pantalla.ddc.windows.WindowsPlatform;

/** Finds the DDC/CI-capable monitors attached to this computer. */
public interface DdcPlatform {

    /** Short name of the mechanism, shown in the UI. */
    String description();

    /** Looks for monitors. The caller owns the returned monitors and must close them. */
    List<DdcMonitor> discover() throws DdcException;

    static DdcPlatform current() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return new WindowsPlatform();
        }
        if (os.contains("mac") || os.contains("darwin")) {
            return new MacPlatform();
        }
        if (os.contains("linux")) {
            return new LinuxPlatform();
        }
        throw new UnsupportedOperationException("Unsupported operating system: " + os);
    }
}
