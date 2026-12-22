package forge.neo.ui;

import forge.neo.match.SignatureMotion;
import forge.neo.match.SignatureSprite;
import javafx.scene.Group;
import javafx.scene.image.ImageView;
import javafx.scene.transform.Affine;
import javafx.stage.Screen;

/**
 * <b>El pintor de una coreografia</b> ({@link SignatureMotion}): la entrada de un
 * comandante, su firma, un hechizo famoso, un destello. Una imagen por pieza
 * ({@link SpriteImages}), y en cada fotograma solo cambia <b>una matriz</b> y la
 * opacidad: la tarjeta grafica mueve rectangulos y la CPU no dibuja nada.
 *
 * <p>Lo de detras y lo de delante van en dos grupos, para que quien lo use meta la
 * carta en medio.
 */
final class MotionPainter {

    /** El instante {@code t} de lo que se pinta, en {@code out}. */
    interface Moment {
        void at(double t, double[] out);
    }

    final Group back = new Group();
    final Group front = new Group();
    /** Lo que deja {@link SignatureMotion#frame}, para rellenarlo sin crear nada. */
    final double[] pose;

    private final SpriteImages.Piece[] pieces;
    private final ImageView[] views;
    private final Affine[] places;

    /**
     * @param moment  lo mismo que se va a pintar, para saber de antemano lo grande
     *                que se vera cada pieza y pintarla a ese tamanyo
     * @param seconds lo que dura
     */
    MotionPainter(final SignatureMotion motion, final Moment moment, final double seconds) {
        final int n = motion.count();
        pose = new double[n * SignatureMotion.STRIDE];
        pieces = new SpriteImages.Piece[n];
        views = new ImageView[n];
        places = new Affine[n];
        final double[] longest = longest(n, moment, seconds, pose);
        final double screen = outputScale();
        for (int i = 0; i < n; i++) {
            pieces[i] = SpriteImages.get(motion.sprite(i), longest[i] * screen / SignatureSprite.UNIT, true);
            final ImageView v = new ImageView();
            v.setSmooth(true);
            v.setManaged(false);
            v.setVisible(false);
            places[i] = new Affine();
            v.getTransforms().add(places[i]);
            views[i] = v;
            (motion.inFront(i) ? front : back).getChildren().add(v);
        }
        for (final Group g : new Group[] {back, front}) {
            g.setManaged(false);
            g.setMouseTransparent(true);
        }
    }

    /** Lo mas largo que se ve cada pieza en toda su vida. */
    private static double[] longest(final int n, final Moment moment, final double seconds, final double[] pose) {
        final double[] out = new double[n];
        final int looks = 28;
        for (int k = 0; k <= looks; k++) {
            moment.at(seconds * k / looks, pose);
            for (int i = 0; i < n; i++) {
                if (pose[i * SignatureMotion.STRIDE + SignatureMotion.ALPHA] > 0.02) {
                    out[i] = Math.max(out[i], pose[i * SignatureMotion.STRIDE + SignatureMotion.LEN]);
                }
            }
        }
        return out;
    }

    /** Pide las piezas de esa coreografia sin pintarla: para tenerlas listas cuando haga falta. */
    static void warm(final SignatureMotion motion, final Moment moment, final double seconds) {
        final double[] pose = new double[motion.count() * SignatureMotion.STRIDE];
        final double[] longest = longest(motion.count(), moment, seconds, pose);
        final double screen = outputScale();
        for (int i = 0; i < longest.length; i++) {
            SpriteImages.get(motion.sprite(i), longest[i] * screen / SignatureSprite.UNIT, false);
        }
    }

    /** Si ya estan todas pintadas: lo que ocupa la mesa entera espera un momento por ellas en vez de salir a medias. */
    boolean ready() {
        for (final SpriteImages.Piece p : pieces) {
            if (!SpriteImages.settled(p)) {
                return false;
            }
        }
        return true;
    }

    /** Pone cada pieza donde dice {@link #pose}. */
    void paint() {
        for (int i = 0; i < views.length; i++) {
            final int o = i * SignatureMotion.STRIDE;
            final double alpha = pose[o + SignatureMotion.ALPHA];
            final double len = pose[o + SignatureMotion.LEN];
            final SpriteImages.Piece p = pieces[i];
            final ImageView v = views[i];
            if (alpha < 0.004 || len < 1 || p.image == null) {
                v.setVisible(false);
                continue;
            }
            if (v.getImage() == null) {
                v.setImage(p.image);
            }
            final double rad = Math.toRadians(pose[o + SignatureMotion.ROT]);
            final double cos = Math.cos(rad);
            final double sin = Math.sin(rad);
            final double sy = len / (SignatureSprite.UNIT * p.pxPerUnit);
            final double sx = sy * pose[o + SignatureMotion.FLIP];
            // La base del dibujo, en su sitio; girado y escalado alrededor de ella.
            places[i].setToTransform(
                    cos * sx, -sin * sy, pose[o + SignatureMotion.X] - cos * sx * p.baseX + sin * sy * p.baseY,
                    sin * sx, cos * sy, pose[o + SignatureMotion.Y] - sin * sx * p.baseX - cos * sy * p.baseY);
            v.setOpacity(Math.min(1, alpha));
            v.setVisible(true);
        }
    }

    /** Pixeles de verdad por unidad de escena, en la pantalla mas fina que haya. */
    static double outputScale() {
        double scale = 1;
        for (final Screen s : Screen.getScreens()) {
            scale = Math.max(scale, s.getOutputScaleX());
        }
        return scale;
    }
}
