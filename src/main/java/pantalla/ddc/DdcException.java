package pantalla.ddc;

public class DdcException extends Exception {

    public DdcException(String message) {
        super(message);
    }

    public DdcException(String message, Throwable cause) {
        super(message, cause);
    }

    /** The monitor answered, but said it does not support the feature. */
    public static final class Unsupported extends DdcException {
        public Unsupported(int code) {
            super("VCP feature 0x%02X is not supported by this monitor".formatted(code));
        }

        public Unsupported(int code, String why) {
            super("VCP feature 0x%02X: %s".formatted(code, why));
        }
    }
}
