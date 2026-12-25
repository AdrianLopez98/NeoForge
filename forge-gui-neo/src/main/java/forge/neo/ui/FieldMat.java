package forge.neo.ui;

import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.paint.ImagePattern;
import javafx.scene.shape.Rectangle;

/**
 * El tapete puesto <b>solo en el campo de batalla</b> (Ana, 25-12-2026): en una
 * mesa de verdad la mano la llevas en la mano, no encima del tapete. Ajuste
 * {@code NeoSettings.PLAYMAT_FIELD_ONLY}, apagado de fabrica.
 *
 * <p>Un rectangulo relleno con la imagen y no un {@code ImageView} con recorte:
 * las esquinas redondeadas salen gratis, sin una capa aparte en cada repintado.
 */
final class FieldMat extends Rectangle {

    private static final double GAP = 6;
    private static final double ARC = 22;

    private Image image;
    private double fitW = -1;
    private double fitH = -1;

    FieldMat() {
        setMouseTransparent(true);
        setManaged(false);
        setVisible(false);
        setArcWidth(ARC);
        setArcHeight(ARC);
    }

    void setImage(final Image value) {
        image = value;
        fitW = -1;
    }

    /** Lo coloca en la franja de las mesas y pone el velo encima, a su medida. */
    void fit(final double x, final double y, final double w, final double h, final Rectangle veil) {
        final double mw = Math.max(0, w - GAP * 2);
        final double mh = Math.max(0, h - GAP * 2);
        setX(x + GAP);
        setY(y + GAP);
        setWidth(mw);
        setHeight(mh);
        veil.setX(x + GAP);
        veil.setY(y + GAP);
        veil.setWidth(mw);
        veil.setHeight(mh);
        veil.setArcWidth(ARC);
        veil.setArcHeight(ARC);
        if (image == null || mw <= 0 || mh <= 0 || (mw == fitW && mh == fitH)) {
            return;
        }
        fitW = mw;
        fitH = mh;
        // Sin deformar, como CoverFit: la imagen llena la franja y sobra por
        // los lados o por arriba y abajo. En proporcion al rectangulo.
        final double k = Math.max(mw / image.getWidth(), mh / image.getHeight());
        final double pw = image.getWidth() * k / mw;
        final double ph = image.getHeight() * k / mh;
        setFill(new ImagePattern(image, (1 - pw) / 2, (1 - ph) / 2, pw, ph, true));
        setStroke(Color.web("#000000", 0.45));
    }

    /** El velo otra vez a pantalla completa, para el tapete de siempre. */
    static void fullVeil(final Rectangle veil, final double w, final double h) {
        veil.setX(0);
        veil.setY(0);
        veil.setWidth(w);
        veil.setHeight(h);
        veil.setArcWidth(0);
        veil.setArcHeight(0);
    }
}
