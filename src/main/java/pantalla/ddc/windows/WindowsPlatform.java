package pantalla.ddc.windows;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_CHAR;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemoryLayout.PathElement;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import pantalla.ddc.DdcException;
import pantalla.ddc.DdcMonitor;
import pantalla.ddc.DdcPacket;
import pantalla.ddc.DdcPlatform;
import pantalla.ddc.VcpReply;

/**
 * Uses the Windows Monitor Configuration API (dxva2.dll), which implements DDC/CI
 * itself, through the FFM API. Works without administrator rights.
 */
public final class WindowsPlatform implements DdcPlatform {

    private static final Linker LINKER = Linker.nativeLinker();
    private static final Arena LIBS = Arena.global();
    private static final SymbolLookup USER32 = SymbolLookup.libraryLookup("user32", LIBS);
    private static final SymbolLookup DXVA2 = SymbolLookup.libraryLookup("dxva2", LIBS);

    private static final StructLayout CALL_STATE = Linker.Option.captureStateLayout();
    private static final VarHandle LAST_ERROR = CALL_STATE.varHandle(PathElement.groupElement("GetLastError"));
    private static final Linker.Option CAPTURE = Linker.Option.captureCallState("GetLastError");

    /** typedef struct { HANDLE hPhysicalMonitor; WCHAR szPhysicalMonitorDescription[128]; } PHYSICAL_MONITOR; */
    private static final StructLayout PHYSICAL_MONITOR = MemoryLayout.structLayout(
            ADDRESS.withName("hPhysicalMonitor"),
            MemoryLayout.sequenceLayout(128, JAVA_CHAR).withName("szPhysicalMonitorDescription"));
    private static final long DESCRIPTION_OFFSET =
            PHYSICAL_MONITOR.byteOffset(PathElement.groupElement("szPhysicalMonitorDescription"));

    /** BOOL CALLBACK MonitorEnumProc(HMONITOR, HDC, LPRECT, LPARAM) */
    private static final FunctionDescriptor MONITOR_ENUM_PROC =
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS, JAVA_LONG);

    private static final MethodHandle ENUM_DISPLAY_MONITORS = downcall(USER32, "EnumDisplayMonitors",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS, JAVA_LONG));
    private static final MethodHandle GET_NUMBER_OF_PHYSICAL_MONITORS = downcall(DXVA2,
            "GetNumberOfPhysicalMonitorsFromHMONITOR", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS), CAPTURE);
    private static final MethodHandle GET_PHYSICAL_MONITORS = downcall(DXVA2,
            "GetPhysicalMonitorsFromHMONITOR", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS), CAPTURE);
    private static final MethodHandle GET_VCP = downcall(DXVA2, "GetVCPFeatureAndVCPFeatureReply",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_BYTE, ADDRESS, ADDRESS, ADDRESS), CAPTURE);
    private static final MethodHandle SET_VCP = downcall(DXVA2, "SetVCPFeature",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_BYTE, JAVA_INT), CAPTURE);
    private static final MethodHandle DESTROY_PHYSICAL_MONITOR = downcall(DXVA2, "DestroyPhysicalMonitor",
            FunctionDescriptor.of(JAVA_INT, ADDRESS));

    /** ERROR_GRAPHICS_DDCCI_VCP_NOT_SUPPORTED */
    private static final int VCP_NOT_SUPPORTED = 0xC0262584;

    @Override
    public String description() {
        return "Windows Monitor Configuration API";
    }

    @Override
    public List<DdcMonitor> discover() throws DdcException {
        List<DdcMonitor> monitors = new ArrayList<>();
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment state = arena.allocate(CALL_STATE);
            for (MemorySegment hmonitor : displayMonitors(arena)) {
                MemorySegment count = arena.allocate(JAVA_INT);
                if ((int) GET_NUMBER_OF_PHYSICAL_MONITORS.invokeExact(state, hmonitor, count) == 0) {
                    continue;
                }
                int n = count.get(JAVA_INT, 0);
                if (n == 0) {
                    continue;
                }
                MemorySegment array = arena.allocate(PHYSICAL_MONITOR, n);
                if ((int) GET_PHYSICAL_MONITORS.invokeExact(state, hmonitor, n, array) == 0) {
                    continue;
                }
                for (int i = 0; i < n; i++) {
                    MemorySegment pm = array.asSlice(i * PHYSICAL_MONITOR.byteSize(), PHYSICAL_MONITOR);
                    MemorySegment handle = pm.get(ADDRESS, 0);
                    String description = pm.getString(DESCRIPTION_OFFSET, StandardCharsets.UTF_16LE);
                    monitors.add(new WindowsMonitor(handle, description, monitors.size() + 1));
                }
            }
        } catch (Throwable t) {
            monitors.forEach(DdcMonitor::close);
            throw new DdcException("Could not enumerate monitors", t);
        }
        return monitors;
    }

    /** EnumDisplayMonitors with an FFM upcall that collects every HMONITOR. */
    private static List<MemorySegment> displayMonitors(Arena arena) throws Throwable {
        List<MemorySegment> handles = new ArrayList<>();
        MethodHandle collect = MethodHandles.lookup()
                .findStatic(WindowsPlatform.class, "collect",
                        MethodType.methodType(int.class, List.class, MemorySegment.class, MemorySegment.class,
                                MemorySegment.class, long.class))
                .bindTo(handles);
        MemorySegment callback = LINKER.upcallStub(collect, MONITOR_ENUM_PROC, arena);
        int ok = (int) ENUM_DISPLAY_MONITORS.invokeExact(MemorySegment.NULL, MemorySegment.NULL, callback, 0L);
        if (ok == 0) {
            throw new DdcException("EnumDisplayMonitors failed");
        }
        return handles;
    }

    @SuppressWarnings("unused") // called from native code
    private static int collect(List<MemorySegment> into, MemorySegment hmonitor, MemorySegment hdc,
                               MemorySegment rect, long lparam) {
        into.add(hmonitor);
        return 1; // continue enumeration
    }

    private static final class WindowsMonitor implements DdcMonitor {

        private final MemorySegment handle;
        private final String name;
        private final int index;
        private final Arena arena = Arena.ofShared();
        private final MemorySegment state = arena.allocate(CALL_STATE);
        private final MemorySegment type = arena.allocate(JAVA_INT);
        private final MemorySegment current = arena.allocate(JAVA_INT);
        private final MemorySegment max = arena.allocate(JAVA_INT);

        WindowsMonitor(MemorySegment handle, String description, int index) {
            this.handle = handle;
            this.index = index;
            this.name = description.isBlank() ? "Monitor " + index : description;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public String location() {
            return "Display " + index;
        }

        @Override
        public VcpReply get(int code) throws DdcException {
            if (DdcPacket.isVendor(code)) {
                // dxva2 only sends one-byte feature codes
                throw new DdcException.Unsupported(code, "two-byte manufacturer codes need raw I2C, which Windows doesn't expose");
            }
            int ok;
            try {
                ok = (int) GET_VCP.invokeExact(state, handle, (byte) code, type, current, max);
            } catch (Throwable t) {
                throw new DdcException("GetVCPFeatureAndVCPFeatureReply", t);
            }
            if (ok == 0) {
                throw error("read", code);
            }
            return new VcpReply(code, current.get(JAVA_INT, 0), max.get(JAVA_INT, 0));
        }

        @Override
        public void set(int code, int value) throws DdcException {
            if (DdcPacket.isVendor(code)) {
                // dxva2 only sends one-byte feature codes
                throw new DdcException.Unsupported(code, "two-byte manufacturer codes need raw I2C, which Windows doesn't expose");
            }
            int ok;
            try {
                ok = (int) SET_VCP.invokeExact(state, handle, (byte) code, value);
            } catch (Throwable t) {
                throw new DdcException("SetVCPFeature", t);
            }
            if (ok == 0) {
                throw error("write", code);
            }
        }

        private DdcException error(String what, int code) {
            int err = (int) LAST_ERROR.get(state, 0L);
            if (err == VCP_NOT_SUPPORTED) {
                return new DdcException.Unsupported(code);
            }
            return new DdcException("Could not %s VCP 0x%02X (Windows error 0x%08X)".formatted(what, code, err));
        }

        @Override
        public void close() {
            try {
                int ignored = (int) DESTROY_PHYSICAL_MONITOR.invokeExact(handle);
            } catch (Throwable ignored) {
                // nothing useful to do
            } finally {
                arena.close();
            }
        }

        @Override
        public String toString() {
            return name;
        }
    }

    private static MethodHandle downcall(SymbolLookup lib, String name, FunctionDescriptor fd, Linker.Option... options) {
        MemorySegment symbol = lib.find(name).orElseThrow(() -> new UnsatisfiedLinkError(name));
        return LINKER.downcallHandle(symbol, fd, options);
    }
}
