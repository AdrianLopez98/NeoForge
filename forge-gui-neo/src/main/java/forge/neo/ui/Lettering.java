package forge.neo.ui;

import forge.neo.fx.Letters;
import forge.neo.fx.Mat;
import forge.neo.fx.Relief;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.transform.Scale;

/**
 * <b>Letras con volumen en JavaFX</b> ({@link Letters}): el nombre del comandante
 * que entra y los numeros del dano. La letra la pinta JavaFX una vez, la luz se
 * la pone el motor de dibujo en otro hilo, y lo que se anima despues es una
 * imagen: un {@code Text} con su trazo y su degradado se volvia a dibujar entero
 * en la CPU cada vez que cambiaba de tamanyo.
 */
final class Lettering {

    private Lettering() {
    }

    /** El rotulo de un nombre: una letra de cine si la hay, y si no la del sistema en negrita. */
    private static Font display(final double size) {
        for (final String family : new String[] {"Palatino Linotype", "Palatino", "Book Antiqua", "Georgia"}) {
            final Font f = Font.font(family, FontWeight.BOLD, size);
            if (f.getFamily().equalsIgnoreCase(family)) {
                return f;
            }
        }
        return Font.font(null, FontWeight.BOLD, size);
    }

    /** Cifras gordas, que se lean de un vistazo sobre cualquier ilustracion. */
    private static Font heavy(final double size) {
        for (final String family : new String[] {"Segoe UI Black", "Arial Black"}) {
            final Font f = Font.font(family, FontWeight.BLACK, size);
            if (f.getFamily().equalsIgnoreCase(family)) {
                return f;
            }
        }
        return Font.font(null, FontWeight.EXTRA_BOLD, size);
    }

    /** Un texto en una imagen: donde quedo dentro y a que escala. */
    private static final class Shot {
        int width;
        int height;
        int[] argb;
        double scale;
    }

    /** Pinta ese nodo una vez, a la resolucion de la pantalla. */
    private static Shot shoot(final Node node) {
        final Shot s = new Shot();
        s.scale = MotionPainter.outputScale();
        final SnapshotParameters params = new SnapshotParameters();
        params.setFill(Color.TRANSPARENT);
        params.setTransform(new Scale(s.scale, s.scale));
        final WritableImage img = node.snapshot(params, null);
        s.width = (int) img.getWidth();
        s.height = (int) img.getHeight();
        s.argb = new int[s.width * s.height];
        img.getPixelReader().getPixels(0, 0, s.width, s.height, PixelFormat.getIntArgbInstance(), s.argb, 0, s.width);
        return s;
    }

    private static WritableImage image(final Relief.Baked b) {
        final WritableImage img = new WritableImage(b.width, b.height);
        img.getPixelWriter().setPixels(0, 0, b.width, b.height, PixelFormat.getIntArgbInstance(), b.argb, 0, b.width);
        return img;
    }

    /**
     * Un nombre en letras de oro, con el centro en el (0,0). Aparece unas
     * centesimas despues, cuando esta pintado.
     *
     * @param widest si no cabe en ese ancho, la letra se hace mas pequenya
     */
    static Group name(final String text, final double size, final double widest) {
        double fs = size;
        Text t = new Text(text);
        t.setFont(display(fs));
        final double natural = t.getLayoutBounds().getWidth();
        if (natural > widest) {
            fs = Math.max(12, size * widest / natural);
            t.setFont(display(fs));
        }
        final double pad = fs * Letters.MARGIN;
        final Bounds b = t.getLayoutBounds();
        final double w = b.getWidth() + 2 * pad;
        final double h = b.getHeight() + 2 * pad;
        // Un rectangulo invisible manda en el tamanyo: el texto queda siempre en el mismo sitio.
        final javafx.scene.shape.Rectangle box = new javafx.scene.shape.Rectangle(w, h, Color.TRANSPARENT);
        t.setX(pad);
        t.setY(pad - b.getMinY());
        final ImageView v = new ImageView();
        v.setSmooth(true);
        v.setFitWidth(w);
        v.setFitHeight(h);
        v.setX(-w / 2);
        v.setY(-h / 2);
        final Group out = new Group(v);
        out.setMouseTransparent(true);
        final Shot shot = shoot(new Group(box, t));
        final double px = fs * shot.scale;
        ReliefImages.later(() -> {
            final Relief.Baked baked = Letters.emboss(shot.argb, shot.width, shot.height, Mat.GOLD, px);
            Platform.runLater(() -> v.setImage(image(baked)));
        });
        return out;
    }

    // ------------------------------------------------------------------
    //  Los numeros del dano: once cifras pintadas una vez para toda la partida
    // ------------------------------------------------------------------

    private static final String GLYPHS = "-0123456789";
    /** El tamanyo al que estan pintadas. El que las usa las escala. */
    static final double DIGITS = 66;

    private static final WritableImage[] ATLAS = new WritableImage[2];
    private static final double[] CELL_X = new double[GLYPHS.length()];
    private static final double[] CELL_W = new double[GLYPHS.length()];
    private static double cellH;
    private static double middle;
    private static double atlasScale;
    private static boolean asked;

    /** Pide las cifras, si no se han pedido ya. Solo desde el hilo de interfaz. */
    static void warmDigits() {
        if (asked) {
            return;
        }
        asked = true;
        final double pad = DIGITS * Letters.MARGIN;
        final Group row = new Group();
        final Font font = heavy(DIGITS);
        double x = 0;
        double ascent = 0;
        double height = 0;
        for (int i = 0; i < GLYPHS.length(); i++) {
            final Text t = new Text(GLYPHS.substring(i, i + 1));
            t.setFont(font);
            final Bounds b = t.getLayoutBounds();
            ascent = -b.getMinY();
            height = b.getHeight();
            CELL_X[i] = x;
            CELL_W[i] = b.getWidth() + 2 * pad;
            t.setX(x + pad);
            t.setY(pad + ascent);
            row.getChildren().add(t);
            x += CELL_W[i];
        }
        cellH = height + 2 * pad;
        // El centro de la cifra, no el de la linea: las cifras no bajan del renglon.
        middle = pad + ascent - DIGITS * 0.36;
        row.getChildren().add(0, new javafx.scene.shape.Rectangle(x, cellH, Color.TRANSPARENT));
        final Shot shot = shoot(row);
        atlasScale = shot.scale;
        final Mat[] mats = {Letters.WOUND, Letters.POISON};
        for (int k = 0; k < mats.length; k++) {
            final int which = k;
            ReliefImages.later(() -> {
                final Relief.Baked baked = Letters.emboss(shot.argb, shot.width, shot.height, mats[which], DIGITS * shot.scale);
                Platform.runLater(() -> ATLAS[which] = image(baked));
            });
        }
    }

    /** "-3" con el centro en el (0,0), a tamanyo {@link #DIGITS}. */
    static Group damage(final int amount, final boolean poison) {
        warmDigits();
        final Group out = new Group();
        out.setMouseTransparent(true);
        final String text = "-" + amount;
        final WritableImage atlas = ATLAS[poison ? 1 : 0];
        if (atlas == null) {
            // Todavia no estan pintadas (el primer golpe nada mas abrir): el texto de siempre.
            final Text t = new Text(text);
            t.setFont(heavy(DIGITS));
            t.setFill(Color.web(poison ? "#9BFF7A" : "#FF5A44"));
            t.setStroke(Color.rgb(25, 0, 0, 0.92));
            t.setStrokeWidth(DIGITS * 0.06);
            t.setX(-t.getLayoutBounds().getWidth() / 2);
            t.setY(DIGITS * 0.36);
            out.getChildren().add(t);
            return out;
        }
        final double pad = DIGITS * Letters.MARGIN;
        double total = 0;
        for (int i = 0; i < text.length(); i++) {
            total += CELL_W[GLYPHS.indexOf(text.charAt(i))] - 2 * pad;
        }
        double pen = -total / 2;
        for (int i = 0; i < text.length(); i++) {
            final int g = GLYPHS.indexOf(text.charAt(i));
            final ImageView v = new ImageView(atlas);
            v.setSmooth(true);
            v.setViewport(new javafx.geometry.Rectangle2D(CELL_X[g] * atlasScale, 0, CELL_W[g] * atlasScale, cellH * atlasScale));
            v.setFitWidth(CELL_W[g]);
            v.setFitHeight(cellH);
            v.setX(pen - pad);
            v.setY(-middle);
            out.getChildren().add(v);
            pen += CELL_W[g] - 2 * pad;
        }
        return out;
    }
}
