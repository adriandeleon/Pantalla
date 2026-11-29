package pantalla.ddc.linux;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import pantalla.ddc.DdcException;
import pantalla.ddc.DdcMonitor;
import pantalla.ddc.DdcPacket;
import pantalla.ddc.DdcPlatform;
import pantalla.ddc.Edid;
import pantalla.ddc.VcpReply;

/**
 * Talks DDC/CI directly over {@code /dev/i2c-N} (kernel module {@code i2c-dev}).
 *
 * <p>Not every GPU driver links DRM connectors to their I2C bus in sysfs (the NVIDIA
 * proprietary driver doesn't), so monitors are found the way ddcutil does it: every
 * I2C adapter that belongs to a display controller is asked for an EDID at 0x50.
 */
public final class LinuxPlatform implements DdcPlatform {

    private static final Path I2C_DEVICES = Path.of("/sys/bus/i2c/devices");

    @Override
    public String description() {
        return "Linux i2c-dev";
    }

    @Override
    public List<DdcMonitor> discover() throws DdcException {
        List<DdcMonitor> monitors = new ArrayList<>();
        List<String> problems = new ArrayList<>();

        for (Path adapter : displayAdapters()) {
            String dev = "/dev/" + adapter.getFileName();
            I2cDevice device;
            try {
                device = new I2cDevice(dev);
            } catch (DdcException e) {
                problems.add(e.getMessage());
                continue;
            }
            try {
                byte[] edid = readEdid(device);
                if (Edid.isValid(edid)) {
                    monitors.add(new LinuxMonitor(device, Edid.name(edid)));
                    continue;
                }
            } catch (DdcException e) {
                // nothing connected on this bus
            }
            device.close();
        }

        if (monitors.isEmpty() && !problems.isEmpty()) {
            throw new DdcException(String.join("\n", problems)
                    + "\n\nAdd yourself to the i2c group (sudo usermod -aG i2c $USER) and log in again,"
                    + " and make sure the i2c-dev module is loaded (sudo modprobe i2c-dev).");
        }
        if (monitors.isEmpty() && !Files.isDirectory(I2C_DEVICES)) {
            throw new DdcException("No I2C devices found. Load the i2c-dev module: sudo modprobe i2c-dev");
        }
        return monitors;
    }

    private static byte[] readEdid(I2cDevice device) throws DdcException {
        device.select(DdcPacket.EDID_ADDRESS);
        device.write(new byte[] {0});
        return device.read(128);
    }

    /** I2C adapters whose parent device is a PCI display controller (class 0x03xxxx). */
    private static List<Path> displayAdapters() {
        if (!Files.isDirectory(I2C_DEVICES)) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(I2C_DEVICES)) {
            return entries
                    .filter(p -> p.getFileName().toString().matches("i2c-\\d+"))
                    .filter(LinuxPlatform::belongsToDisplayController)
                    .sorted(Comparator.comparingInt(p -> Integer.parseInt(p.getFileName().toString().substring(4))))
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static boolean belongsToDisplayController(Path adapter) {
        try {
            for (Path p = adapter.toRealPath(); p != null; p = p.getParent()) {
                Path classFile = p.resolve("class");
                if (Files.isRegularFile(classFile)) {
                    return Files.readString(classFile).strip().startsWith("0x03");
                }
            }
        } catch (IOException e) {
            // unreadable: skip it
        }
        return false;
    }

    private static final class LinuxMonitor implements DdcMonitor {

        /** Time the monitor needs between a request and its reply (DDC/CI spec: 40 ms). */
        private static final long REPLY_DELAY_MS = 50;
        /** Time to leave the monitor alone after a write. */
        private static final long WRITE_DELAY_MS = 50;
        private static final int ATTEMPTS = 4;

        private final I2cDevice device;
        private final String name;

        LinuxMonitor(I2cDevice device, String name) {
            this.device = device;
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public String location() {
            return device.path();
        }

        @Override
        public VcpReply get(int code) throws DdcException {
            DdcException last = null;
            boolean wrongCodeEveryTime = true;
            for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
                try {
                    device.select(DdcPacket.DDC_ADDRESS);
                    device.write(DdcPacket.getRequest(code));
                    sleep(REPLY_DELAY_MS);
                    return DdcPacket.parseGetReply(code, device.read(DdcPacket.GET_REPLY_LENGTH));
                } catch (DdcException.Unsupported e) {
                    throw e;
                } catch (DdcException e) {
                    last = e;
                    // only a clean reply naming another code means "no such code" (the monitor
                    // repeats its previous reply); garbled or short ones are collisions: retry
                    wrongCodeEveryTime &= e instanceof DdcPacket.WrongCode;
                    sleep(WRITE_DELAY_MS * (attempt + 1));
                }
            }
            if (DdcPacket.isVendor(code) && wrongCodeEveryTime) {
                throw new DdcException.Unsupported(code, last.getMessage());
            }
            throw last;
        }

        @Override
        public void set(int code, int value) throws DdcException {
            DdcException last = null;
            for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
                try {
                    device.select(DdcPacket.DDC_ADDRESS);
                    device.write(DdcPacket.setRequest(code, value));
                    sleep(WRITE_DELAY_MS);
                    return;
                } catch (DdcException e) {
                    last = e;
                    sleep(WRITE_DELAY_MS * (attempt + 1));
                }
            }
            throw last;
        }

        @Override
        public void close() {
            device.close();
        }

        @Override
        public String toString() {
            return name;
        }
    }

    static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
