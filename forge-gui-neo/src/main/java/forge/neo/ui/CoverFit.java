package forge.neo.ui;

import javafx.geometry.Rectangle2D;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;

/**
 * Llenar un hueco con una imagen <b>sin deformarla</b>: se recorta lo que sobra,
 * por igual de los dos lados (el {@code cover} de la web y el {@code Crop} de
 * Android). El tapete se estiraba, y una imagen cuadrada salia achatada.
 */
final class CoverFit {

    private CoverFit() {
    }

    static void apply(final ImageView view, final double w, final double h) {
        view.setPreserveRatio(false);
        view.setFitWidth(w);
        view.setFitHeight(h);
        final Image image = view.getImage();
        if (image == null || w <= 0 || h <= 0 || image.getWidth() <= 0 || image.getHeight() <= 0) {
            view.setViewport(null);
            return;
        }
        final double iw = image.getWidth();
        final double ih = image.getHeight();
        final double k = Math.min(iw / w, ih / h);
        final double cw = w * k;
        final double ch = h * k;
        final Rectangle2D now = view.getViewport();
        final Rectangle2D want = new Rectangle2D((iw - cw) / 2, (ih - ch) / 2, cw, ch);
        if (!want.equals(now)) {
            view.setViewport(want);
        }
    }
}
