package forge.neo.ui;

import forge.neo.match.SignatureMotion;
import forge.neo.match.SpellSignature;
import javafx.animation.AnimationTimer;
import javafx.geometry.Bounds;
import javafx.scene.Group;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

/**
 * <b>El efecto de un hechizo famoso al resolverse</b> ({@link SpellSignature}):
 * el meteorito de Blasphemous Act, las columnas de luz de Wrath of God... Sin
 * carta en medio y sin parar la mesa: la capa sigue dejando pasar el raton.
 *
 * <p>Lo mismo que la firma de {@link CommanderEntrance} — piezas pintadas una vez
 * que solo se mueven ({@link MotionPainter}) — mas un fogonazo (UN rectangulo que
 * sube y baja de opacidad) y el temblor de la mesa al golpe. Un solo temporizador
 * mientras dura, y se quita solo.
 */
final class SpellBlast {

    private final ImpactLayer layer;
    private final SpellSignature signature;
    /** Sobre que: la carta objetivo, o null para la mesa entera. */
    private final Bounds target;
    private final Runnable onStart;
    private final Runnable onImpact;
    private final Runnable onDone;

    private final Group root = new Group();
    private Rectangle flash;
    private SignatureMotion motion;
    private MotionPainter pieces;
    private long startNs = -1;
    private long builtNs = -1;
    private boolean struck;

    private final AnimationTimer timer = new AnimationTimer() {
        @Override
        public void handle(final long now) {
            step(now);
        }
    };

    /** Lo que espera por sus piezas, como mucho. */
    static final long PATIENCE_MS = 350;

    /** -Dneo.spell.freezeAt=S: se queda quieto en ese instante, para capturarlo. */
    private static final double FREEZE_AT = freezeAt();

    private static double freezeAt() {
        try {
            final String v = System.getProperty("neo.spell.freezeAt");
            return v == null ? Double.MAX_VALUE : Double.parseDouble(v);
        } catch (final NumberFormatException e) {
            return Double.MAX_VALUE;
        }
    }

    SpellBlast(final ImpactLayer layer, final SpellSignature signature, final Bounds target,
            final Runnable onStart, final Runnable onImpact, final Runnable onDone) {
        this.layer = layer;
        this.signature = signature;
        this.target = target;
        this.onStart = onStart;
        this.onImpact = onImpact;
        this.onDone = onDone;
        root.setMouseTransparent(true);
        root.setManaged(false);
    }

    void start() {
        final double w = layer.getWidth();
        final double h = layer.getHeight();
        motion = signature.motion(w, h);
        if (motion == null || w < 10 || h < 10) {
            onDone.run();
            return;
        }
        if (signature.flashColor != 0) {
            final int c = signature.flashColor;
            flash = new Rectangle(w, h, Color.rgb((c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF));
            flash.setOpacity(0);
            root.getChildren().add(flash);
        }
        pieces = new MotionPainter(motion, this::at, SpellSignature.DURATION);
        root.getChildren().addAll(pieces.back, pieces.front);
        layer.getChildren().add(root);
        timer.start();
    }

    /** Pide las piezas de ese hechizo, para que esten hechas cuando se resuelva. */
    static void warm(final SpellSignature signature, final double w, final double h, final double cardHeight) {
        final SignatureMotion motion = signature.motion(w, h);
        if (motion != null) {
            MotionPainter.warm(motion, (t, out) -> SpellSignature.frame(motion, t, w, h, w / 2, h / 2, signature.atTarget ? cardHeight : 0, out),
                    SpellSignature.DURATION);
        }
    }

    void stop() {
        timer.stop();
        layer.getChildren().remove(root);
    }

    private void at(final double t, final double[] out) {
        SpellSignature.frame(motion, t, layer.getWidth(), layer.getHeight(), target == null ? 0 : target.getCenterX(),
                target == null ? 0 : target.getCenterY(), target == null ? 0 : target.getHeight(), out);
    }

    private void step(final long now) {
        if (layer.getScene() == null || !ImpactLayer.isEnabled()) {
            finish();
            return;
        }
        if (builtNs < 0) {
            builtNs = now;
        }
        if (startNs < 0) {
            // Casi siempre estan ya: se piden cuando el hechizo va al stack ({@link #warm}).
            if (!pieces.ready() && (now - builtNs) / 1_000_000L < PATIENCE_MS) {
                return;
            }
            startNs = now;
            if (Boolean.getBoolean("neo.impact.log")) {
                System.out.printf("[hechizo] %d arranca %s tras %d ms%n", now / 1_000_000L, signature, (now - builtNs) / 1_000_000L);
            }
            if (onStart != null) {
                onStart.run();
            }
        }
        final double t = Math.min((now - startNs) / 1e9, FREEZE_AT);
        if (t >= SpellSignature.DURATION) {
            finish();
            return;
        }
        at(t, pieces.pose);
        pieces.paint();
        if (flash != null) {
            final double a = signature.flashAt(t);
            flash.setWidth(layer.getWidth());
            flash.setHeight(layer.getHeight());
            flash.setOpacity(a);
            flash.setVisible(a > 0.002);
        }
        if (!struck && t >= SpellSignature.IMPACT_AT) {
            struck = true;
            if (signature.shake && onImpact != null) {
                onImpact.run();
            }
        }
    }

    private void finish() {
        stop();
        onDone.run();
    }
}
