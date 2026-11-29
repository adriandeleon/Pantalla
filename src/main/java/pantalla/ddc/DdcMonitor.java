package pantalla.ddc;

/**
 * One physical monitor that can be talked to over DDC/CI.
 * Implementations are not thread-safe: call them from a single thread.
 */
public interface DdcMonitor extends AutoCloseable {

    /** Human-readable name, e.g. the model from the EDID. */
    String name();

    /** Where the monitor was found, e.g. {@code /dev/i2c-4}. */
    String location();

    /** Reads a VCP feature. */
    VcpReply get(int code) throws DdcException;

    /** Writes a VCP feature. */
    void set(int code, int value) throws DdcException;

    @Override
    default void close() {
    }
}
