package pantalla.ddc;

/**
 * The answer to a VCP "get". For continuous features (brightness, …) {@code current}
 * and {@code max} are the slider position and range; for non-continuous features
 * (input, color preset, …) the selected option is in the low byte of {@code current}.
 */
public record VcpReply(int code, int current, int max) {

    /** The low byte of the current value: the option code for non-continuous features. */
    public int option() {
        return current & 0xFF;
    }
}
