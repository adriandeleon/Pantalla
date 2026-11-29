package pantalla.ddc.linux;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout.PathElement;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.VarHandle;

import pantalla.ddc.DdcException;

/** A Linux {@code /dev/i2c-N} character device, driven through libc with the FFM API. */
final class I2cDevice implements AutoCloseable {

    private static final int O_RDWR = 2;
    /** ioctl request that sets the 7-bit slave address for following read()/write() calls. */
    private static final long I2C_SLAVE = 0x0703;

    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup LIBC = LINKER.defaultLookup();
    private static final StructLayout CALL_STATE = Linker.Option.captureStateLayout();
    private static final VarHandle ERRNO = CALL_STATE.varHandle(PathElement.groupElement("errno"));
    private static final Linker.Option CAPTURE_ERRNO = Linker.Option.captureCallState("errno");

    private static final MethodHandle OPEN = downcall("open",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT), Linker.Option.firstVariadicArg(2), CAPTURE_ERRNO);
    private static final MethodHandle IOCTL = downcall("ioctl",
            FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_LONG, JAVA_LONG), Linker.Option.firstVariadicArg(2), CAPTURE_ERRNO);
    private static final MethodHandle READ = downcall("read",
            FunctionDescriptor.of(JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG), CAPTURE_ERRNO);
    private static final MethodHandle WRITE = downcall("write",
            FunctionDescriptor.of(JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG), CAPTURE_ERRNO);
    private static final MethodHandle CLOSE = downcall("close",
            FunctionDescriptor.of(JAVA_INT, JAVA_INT));
    private static final MethodHandle STRERROR = downcall("strerror",
            FunctionDescriptor.of(ADDRESS, JAVA_INT));

    private final String path;
    private final Arena arena = Arena.ofShared();
    private final MemorySegment state = arena.allocate(CALL_STATE);
    private final int fd;
    private int slave = -1;

    I2cDevice(String path) throws DdcException {
        this.path = path;
        try (Arena call = Arena.ofConfined()) {
            fd = (int) OPEN.invokeExact(state, call.allocateFrom(path), O_RDWR, 0);
        } catch (Throwable t) {
            arena.close();
            throw new DdcException("open " + path, t);
        }
        if (fd < 0) {
            String error = errorMessage();
            arena.close();
            throw new DdcException("Cannot open " + path + ": " + error);
        }
    }

    String path() {
        return path;
    }

    /** Selects the I2C slave that the next read/write talks to. */
    void select(int address) throws DdcException {
        if (slave == address) {
            return;
        }
        int rc;
        try {
            rc = (int) IOCTL.invokeExact(state, fd, I2C_SLAVE, (long) address);
        } catch (Throwable t) {
            throw new DdcException("ioctl " + path, t);
        }
        if (rc < 0) {
            throw new DdcException("Cannot address 0x%02X on %s: %s".formatted(address, path, errorMessage()));
        }
        slave = address;
    }

    void write(byte[] data) throws DdcException {
        long n;
        try (Arena call = Arena.ofConfined()) {
            MemorySegment buf = call.allocateFrom(JAVA_BYTE, data);
            n = (long) WRITE.invokeExact(state, fd, buf, (long) data.length);
        } catch (Throwable t) {
            throw new DdcException("write " + path, t);
        }
        if (n != data.length) {
            throw new DdcException("Write to %s failed: %s".formatted(path, n < 0 ? errorMessage() : "short write"));
        }
    }

    byte[] read(int length) throws DdcException {
        try (Arena call = Arena.ofConfined()) {
            MemorySegment buf = call.allocate(length);
            long n;
            try {
                n = (long) READ.invokeExact(state, fd, buf, (long) length);
            } catch (Throwable t) {
                throw new DdcException("read " + path, t);
            }
            if (n < 0) {
                throw new DdcException("Read from %s failed: %s".formatted(path, errorMessage()));
            }
            return buf.asSlice(0, n).toArray(JAVA_BYTE);
        }
    }

    @Override
    public void close() {
        try {
            int ignored = (int) CLOSE.invokeExact(fd);
        } catch (Throwable ignored) {
            // nothing useful to do
        } finally {
            arena.close();
        }
    }

    private String errorMessage() {
        int errno = (int) ERRNO.get(state, 0L);
        try {
            MemorySegment msg = (MemorySegment) STRERROR.invokeExact(errno);
            return msg.reinterpret(256).getString(0) + " (errno " + errno + ")";
        } catch (Throwable t) {
            return "errno " + errno;
        }
    }

    private static MethodHandle downcall(String name, FunctionDescriptor fd, Linker.Option... options) {
        MemorySegment symbol = LIBC.find(name).orElseThrow(() -> new UnsatisfiedLinkError(name));
        return LINKER.downcallHandle(symbol, fd, options);
    }
}
