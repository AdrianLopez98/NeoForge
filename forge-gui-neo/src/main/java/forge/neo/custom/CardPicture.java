package forge.neo.custom;

/**
 * <b>Que trozo de la foto se ve en una carta creada</b> (hugorocha8618, Discord,
 * 29-12-2026: el recorte automatico le cortaba la luna).
 *
 * <p>La foto llena siempre su hueco: lo que se elige es donde se corta lo que sobra y
 * cuanto se acerca. Sin tocar nada, el centro y un poco hacia arriba, que es donde
 * suele estar la cara en un retrato.
 *
 * <p>Java puro, en el jar: el PC y Android recortan con la misma cuenta, asi que una
 * carta se ve igual en los dos.
 */
public final class CardPicture {

    /** El hueco del dibujo en la carta (de {@code CustomFace}). */
    public static final double ART_RATIO = 580.0 / 416;
    /** La carta entera, para una imagen que ya es la carta. */
    public static final double CARD_RATIO = 672.0 / 936;
    /** Mas cerca, la foto se ve a cuadros. */
    public static final double MAX_ZOOM = 4;

    static final double MIDDLE = 0.5;
    static final double HIGH = 0.3;

    private CardPicture() {
    }

    public static double ratio(final CustomCard card) {
        if (card.wholePicture) {
            return CARD_RATIO;
        }
        final double[] hole = CardFrame.hole(card);
        return hole[2] / hole[3];
    }

    /** El trozo que se ve de una foto de ese tamanyo: {@code x, y, ancho, alto}, en sus pixeles. */
    public static double[] region(final CustomCard card, final double w, final double h) {
        final double k = Math.max(ratio(card) / w, 1 / h) * card.pictureZoom;
        final double vw = Math.min(w, ratio(card) / k);
        final double vh = Math.min(h, 1 / k);
        return new double[] {(w - vw) * card.pictureX, (h - vh) * card.pictureY, vw, vh};
    }

    /**
     * Lo mismo para un hueco con otra forma (en Android, la carta sin texto lo tiene mas alto): se ve
     * todo el ancho elegido y, si sobra sitio, mas foto por arriba y por abajo.
     */
    public static double[] slot(final CustomCard card, final double w, final double h, final double ratio) {
        final double[] r = region(card, w, h);
        final double sh = Math.min(h, r[2] / ratio);
        final double sw = Math.min(w, sh * ratio);
        final double x = r[0] + (r[2] - sw) / 2;
        final double y = r[1] + (r[3] - sh) / 2;
        return new double[] {Math.max(0, Math.min(w - sw, x)), Math.max(0, Math.min(h - sh, y)), sw, sh};
    }

    /** Arrastrar la foto: {@code dx} y {@code dy}, en tanto por uno del hueco. */
    public static void drag(final CustomCard card, final double w, final double h, final double dx, final double dy) {
        final double[] r = region(card, w, h);
        place(card, w, h, r[0] - dx * r[2], r[1] - dy * r[3], r);
    }

    /** La acerca o la aleja sin mover lo que esta en el centro. */
    public static void zoom(final CustomCard card, final double w, final double h, final double zoom) {
        final double[] a = region(card, w, h);
        card.pictureZoom = Math.max(1, Math.min(MAX_ZOOM, zoom));
        final double[] b = region(card, w, h);
        place(card, w, h, a[0] + (a[2] - b[2]) / 2, a[1] + (a[3] - b[3]) / 2, b);
    }

    private static void place(final CustomCard card, final double w, final double h, final double x, final double y,
                              final double[] r) {
        // Por donde la foto cabe justa no hay nada que mover: se queda como estaba.
        if (w - r[2] > 0.01) {
            card.pictureX = Math.max(0, Math.min(1, x / (w - r[2])));
        }
        if (h - r[3] > 0.01) {
            card.pictureY = Math.max(0, Math.min(1, y / (h - r[3])));
        }
    }

    /** Como sale sin tocar nada. */
    public static void reset(final CustomCard card) {
        card.pictureX = MIDDLE;
        card.pictureY = HIGH;
        card.pictureZoom = 1;
    }

    public static boolean isMoved(final CustomCard card) {
        return card.pictureX != MIDDLE || card.pictureY != HIGH || card.pictureZoom != 1;
    }

    static void copy(final CustomCard from, final CustomCard to) {
        to.pictureX = from.pictureX;
        to.pictureY = from.pictureY;
        to.pictureZoom = from.pictureZoom;
    }

    static String encode(final CustomCard card) {
        return String.format(java.util.Locale.ROOT, "%.4f %.4f %.4f", card.pictureX, card.pictureY, card.pictureZoom);
    }

    /** Lo de {@link #encode}; si alguien lo ha estropeado, como sale sin tocar nada. */
    static void decode(final CustomCard card, final String s) {
        try {
            final String[] p = s.trim().split(" ");
            final double x = Double.parseDouble(p[0]);
            final double y = Double.parseDouble(p[1]);
            final double z = Double.parseDouble(p[2]);
            if (x >= 0 && x <= 1 && y >= 0 && y <= 1 && z >= 1 && z <= MAX_ZOOM) {
                card.pictureX = x;
                card.pictureY = y;
                card.pictureZoom = z;
            }
        } catch (final RuntimeException e) {
            reset(card);
        }
    }
}
