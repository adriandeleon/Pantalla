package pantalla.tray;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

import javax.imageio.ImageIO;

/** The tray icon: Pantalla's app icon, scaled from the nearest bundled PNG at or above the size. */
final class TrayIconRenderer {

    private static final int[] BUNDLED = {16, 32, 48, 64, 128, 256};

    private TrayIconRenderer() {}

    static BufferedImage render(int size) {
        int source = BUNDLED[BUNDLED.length - 1];
        for (int b : BUNDLED) {
            if (b >= size) {
                source = b;
                break;
            }
        }
        BufferedImage png;
        try (InputStream in = TrayIconRenderer.class.getResourceAsStream("/pantalla/icon-" + source + ".png")) {
            if (in == null) {
                throw new IOException("missing icon-" + source + ".png");
            }
            png = ImageIO.read(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(png, 0, 0, size, size, null);
        g.dispose();
        return out;
    }
}
