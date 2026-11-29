package pantalla.ddc.mac;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import pantalla.ddc.DdcException;
import pantalla.ddc.DdcMonitor;
import pantalla.ddc.DdcPacket;
import pantalla.ddc.DdcPlatform;
import pantalla.ddc.VcpReply;

/**
 * DDC/CI on Apple Silicon Macs through IOKit's IOAVService I2C functions, the same
 * approach used by MonitorControl and m1ddc. IOAVService is not public API but has
 * been stable since the M1. Intel Macs use a different IOKit path that is not
 * implemented here.
 *
 * <p>Limitations: the HDMI port on M1 and entry-level M2 Macs does not pass DDC/CI
 * through; USB-C/Thunderbolt/DisplayPort connections do.
 */
public final class MacPlatform implements DdcPlatform {

    private static final Linker LINKER = Linker.nativeLinker();
    private static final Arena LIBS = Arena.global();
    private static final SymbolLookup IOKIT =
            SymbolLookup.libraryLookup("/System/Library/Frameworks/IOKit.framework/IOKit", LIBS);
    private static final SymbolLookup CF =
            SymbolLookup.libraryLookup("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation", LIBS);

    private static final int UTF8 = 0x08000100; // kCFStringEncodingUTF8

    // CoreFoundation
    private static final MethodHandle CF_STRING_CREATE = downcall(CF, "CFStringCreateWithCString",
            FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, JAVA_INT));
    private static final MethodHandle CF_STRING_GET_CSTRING = downcall(CF, "CFStringGetCString",
            FunctionDescriptor.of(JAVA_BYTE, ADDRESS, ADDRESS, JAVA_LONG, JAVA_INT));
    private static final MethodHandle CF_GET_TYPE_ID = downcall(CF, "CFGetTypeID",
            FunctionDescriptor.of(JAVA_LONG, ADDRESS));
    private static final MethodHandle CF_STRING_GET_TYPE_ID = downcall(CF, "CFStringGetTypeID",
            FunctionDescriptor.of(JAVA_LONG));
    private static final MethodHandle CF_RELEASE = downcall(CF, "CFRelease",
            FunctionDescriptor.ofVoid(ADDRESS));

    // IOKit
    private static final MethodHandle IO_SERVICE_MATCHING = downcall(IOKIT, "IOServiceMatching",
            FunctionDescriptor.of(ADDRESS, ADDRESS));
    private static final MethodHandle IO_SERVICE_GET_MATCHING_SERVICES = downcall(IOKIT, "IOServiceGetMatchingServices",
            FunctionDescriptor.of(JAVA_INT, JAVA_INT, ADDRESS, ADDRESS));
    private static final MethodHandle IO_ITERATOR_NEXT = downcall(IOKIT, "IOIteratorNext",
            FunctionDescriptor.of(JAVA_INT, JAVA_INT));
    private static final MethodHandle IO_OBJECT_RELEASE = downcall(IOKIT, "IOObjectRelease",
            FunctionDescriptor.of(JAVA_INT, JAVA_INT));
    private static final MethodHandle IO_REGISTRY_ENTRY_CREATE_CF_PROPERTY = downcall(IOKIT,
            "IORegistryEntryCreateCFProperty", FunctionDescriptor.of(ADDRESS, JAVA_INT, ADDRESS, ADDRESS, JAVA_INT));
    private static final MethodHandle IO_AV_SERVICE_CREATE = downcall(IOKIT, "IOAVServiceCreateWithService",
            FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_INT));
    private static final MethodHandle IO_AV_SERVICE_READ_I2C = downcall(IOKIT, "IOAVServiceReadI2C",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT));
    private static final MethodHandle IO_AV_SERVICE_WRITE_I2C = downcall(IOKIT, "IOAVServiceWriteI2C",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT));

    @Override
    public String description() {
        return "macOS IOAVService (Apple Silicon)";
    }

    @Override
    public List<DdcMonitor> discover() throws DdcException {
        if (!"aarch64".equals(System.getProperty("os.arch"))) {
            throw new DdcException("Only Apple Silicon Macs are supported (Intel Macs need a different IOKit path).");
        }
        List<DdcMonitor> monitors = new ArrayList<>();
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment matching = (MemorySegment) IO_SERVICE_MATCHING.invokeExact(arena.allocateFrom("DCPAVServiceProxy"));
            MemorySegment iterOut = arena.allocate(JAVA_INT);
            // kIOMainPortDefault is MACH_PORT_NULL (0). The call consumes `matching`.
            int kr = (int) IO_SERVICE_GET_MATCHING_SERVICES.invokeExact(0, matching, iterOut);
            if (kr != 0) {
                throw new DdcException("IOServiceGetMatchingServices failed: 0x%08X".formatted(kr));
            }
            int iterator = iterOut.get(JAVA_INT, 0);
            MemorySegment locationKey = cfString(arena, "Location");
            try {
                int service;
                while ((service = (int) IO_ITERATOR_NEXT.invokeExact(iterator)) != 0) {
                    try {
                        if (!"External".equals(stringProperty(service, locationKey))) {
                            continue;
                        }
                        MemorySegment av = (MemorySegment) IO_AV_SERVICE_CREATE.invokeExact(MemorySegment.NULL, service);
                        if (!av.equals(MemorySegment.NULL)) {
                            monitors.add(new MacMonitor(av, monitors.size() + 1));
                        }
                    } finally {
                        int ignored = (int) IO_OBJECT_RELEASE.invokeExact(service);
                    }
                }
            } finally {
                CF_RELEASE.invokeExact(locationKey);
                int ignored = (int) IO_OBJECT_RELEASE.invokeExact(iterator);
            }
        } catch (DdcException e) {
            throw e;
        } catch (Throwable t) {
            monitors.forEach(DdcMonitor::close);
            throw new DdcException("Could not enumerate monitors", t);
        }
        return monitors;
    }

    private static MemorySegment cfString(Arena arena, String s) throws Throwable {
        return (MemorySegment) CF_STRING_CREATE.invokeExact(MemorySegment.NULL, arena.allocateFrom(s), UTF8);
    }

    private static String stringProperty(int entry, MemorySegment key) throws Throwable {
        MemorySegment value = (MemorySegment) IO_REGISTRY_ENTRY_CREATE_CF_PROPERTY.invokeExact(entry, key, MemorySegment.NULL, 0);
        if (value.equals(MemorySegment.NULL)) {
            return null;
        }
        try {
            if ((long) CF_GET_TYPE_ID.invokeExact(value) != (long) CF_STRING_GET_TYPE_ID.invokeExact()) {
                return null;
            }
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment buf = arena.allocate(256);
                byte ok = (byte) CF_STRING_GET_CSTRING.invokeExact(value, buf, 256L, UTF8);
                return ok != 0 ? buf.getString(0) : null;
            }
        } finally {
            CF_RELEASE.invokeExact(value);
        }
    }

    private static final class MacMonitor implements DdcMonitor {

        private static final int ATTEMPTS = 4;

        private final MemorySegment service;
        private final int index;
        MacMonitor(MemorySegment service, int index) {
            this.service = service;
            this.index = index;
        }

        @Override
        public String name() {
            return "External display " + index;
        }

        @Override
        public String location() {
            return "IOAVService " + index;
        }

        @Override
        public VcpReply get(int code) throws DdcException {
            // IOAVServiceWriteI2C takes the 0x51 host byte as its "data address" argument, so
            // the packet body starts after it. For Get requests, MonitorControl and m1ddc both
            // compute the checksum without the 0x51 byte, so this does the same.
            byte[] packet = DdcPacket.getRequest(code);
            byte[] body = Arrays.copyOfRange(packet, 1, packet.length);
            body[body.length - 1] = (byte) DdcPacket.xor(0x6E, body, 0, body.length - 1);

            DdcException last = null;
            boolean wrongCodeEveryTime = true;
            for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
                try {
                    write(body);
                    sleep(50);
                    return DdcPacket.parseGetReply(code, read(DdcPacket.GET_REPLY_LENGTH));
                } catch (DdcException.Unsupported e) {
                    throw e;
                } catch (DdcException e) {
                    last = e;
                    // only a clean reply naming another code means "no such code" (the monitor
                    // repeats its previous reply); garbled or short ones are collisions: retry
                    wrongCodeEveryTime &= e instanceof DdcPacket.WrongCode;
                    sleep(20L * (attempt + 1));
                }
            }
            if (DdcPacket.isVendor(code) && wrongCodeEveryTime) {
                throw new DdcException.Unsupported(code, last.getMessage());
            }
            throw last;
        }

        @Override
        public void set(int code, int value) throws DdcException {
            byte[] packet = DdcPacket.setRequest(code, value);
            write(Arrays.copyOfRange(packet, 1, packet.length));
            sleep(50);
        }

        /** Writes twice with a short pause, as MonitorControl does: some displays miss the first write. */
        private void write(byte[] body) throws DdcException {
            boolean ok = false;
            try (Arena call = Arena.ofConfined()) {
                MemorySegment buf = call.allocateFrom(JAVA_BYTE, body);
                for (int i = 0; i < 2; i++) {
                    sleep(10);
                    int rc = (int) IO_AV_SERVICE_WRITE_I2C.invokeExact(service, DdcPacket.DDC_ADDRESS,
                            DdcPacket.HOST_ADDRESS, buf, body.length);
                    ok |= rc == 0;
                }
            } catch (Throwable t) {
                throw new DdcException("IOAVServiceWriteI2C", t);
            }
            if (!ok) {
                throw new DdcPacket.Retry("IOAVServiceWriteI2C failed");
            }
        }

        private byte[] read(int length) throws DdcException {
            int rc;
            byte[] bytes;
            try (Arena call = Arena.ofConfined()) {
                MemorySegment buf = call.allocate(length);
                rc = (int) IO_AV_SERVICE_READ_I2C.invokeExact(service, DdcPacket.DDC_ADDRESS,
                        DdcPacket.HOST_ADDRESS, buf, length);
                bytes = buf.toArray(JAVA_BYTE);
            } catch (Throwable t) {
                throw new DdcException("IOAVServiceReadI2C", t);
            }
            if (rc != 0) {
                throw new DdcPacket.Retry("IOAVServiceReadI2C failed: 0x%08X".formatted(rc));
            }
            return bytes;
        }

        @Override
        public void close() {
            try {
                CF_RELEASE.invokeExact(service);
            } catch (Throwable ignored) {
                // nothing useful to do
            }
        }

        @Override
        public String toString() {
            return name();
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static MethodHandle downcall(SymbolLookup lib, String name, FunctionDescriptor fd) {
        MemorySegment symbol = lib.find(name).orElseThrow(() -> new UnsatisfiedLinkError(name));
        return LINKER.downcallHandle(symbol, fd);
    }
}
