package forge.neo.ui;

import java.util.List;
import java.util.Locale;

import forge.game.card.CardView;
import forge.neo.card.CardNode;
import forge.neo.match.CommanderSignature;
import forge.neo.match.Element;
import forge.neo.match.EntranceStage;
import forge.neo.match.SignatureMotion;
import javafx.animation.AnimationTimer;
import javafx.geometry.Bounds;
import javafx.geometry.Rectangle2D;
import javafx.scene.CacheHint;
import javafx.scene.Group;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.transform.Affine;
import javafx.scene.transform.Scale;

/**
 * <b>La entrada de tu comandante</b>: un momento de cine cuando tu comandante
 * entra en la mesa. Pedido por Ana el 18-10-2026, despues de los destellos
 * ({@link ImpactLayer}): <i>"algo epico ... que no sean particulas"</i>.
 *
 * <p>Aqui solo se PINTA. Que pasa y cuando lo dice {@link EntranceStage}, que es la
 * misma de Android: la carta cae de golpe en el centro, se luce con la corona de
 * sus colores detras y su nombre en oro, vuela en arco a su sitio y se posa con
 * peso. Los comandantes famosos llevan ademas su firma
 * ({@link CommanderSignature}): Sephiroth su ala negra, Cloud su Omnislash.
 *
 * <p><b>Lo que cuesta.</b> Cada pieza se pinta una vez en una imagen, en otro hilo
 * ({@link SpriteImages}), y luego la tarjeta mueve rectangulos
 * ({@link MotionPainter}); la carta grande se guarda como imagen
 * ({@code cache}) y el nombre tambien ({@link Lettering}). Ningun {@code Effect}
 * (sombras, desenfoques), que es lo que de verdad reserva texturas. Un reloj
 * propio que solo corre mientras dura, y todo se quita al acabar o al salir de la
 * escena.
 *
 * <p>De todos los jugadores (Ana, 18-10-2026: "que te enteres cuando saca el
 * comandante el rival tambien"): el del rival dice de quien es. Se apaga en
 * Ajustes ("Entrada de los comandantes") y con las animaciones. Nunca coge el
 * raton.
 */
final class CommanderEntrance {

    private final ImpactLayer layer;
    private final CardView card;
    private final List<Element> elements;
    private final Runnable onStart;
    private final Runnable onDone;
    private final CommanderSignature signature;
    /** Lo que dura esta: un poco mas si lleva firma. */
    private final double duration;
    /** "Comandante", o "Comandante de Laura" si es de un rival. */
    private final String subtitleText;
    private final Group root = new Group();
    private long startNs = -1;
    private long builtNs;

    private EntranceStage stage;
    private MotionPainter stagePieces;
    /** Null si no lleva firma. */
    private SignatureMotion motion;
    private MotionPainter signaturePieces;

    private Rectangle vignette;
    private final Group cardBox = new Group();
    private final Affine cardPlace = new Affine();
    private ImageView gloss;
    private Group band;
    private final Scale bandOpen = new Scale(0, 1);
    private Group title;
    private Text subtitle;

    /** Donde se posa: el ultimo sitio conocido de la carta en la mesa. */
    private Bounds slot;
    private double bigW;
    private double bigH;
    private boolean shown;

    private final AnimationTimer timer = new AnimationTimer() {
        @Override
        public void handle(final long now) {
            step(now);
        }
    };

    CommanderEntrance(final ImpactLayer layer, final CardView card, final List<Color> colors,
            final String subtitleText, final CommanderSignature signature, final Runnable onStart, final Runnable onDone) {
        this.subtitleText = subtitleText;
        this.layer = layer;
        this.card = card;
        this.elements = colors == null || colors.isEmpty() ? List.of(Element.GOLD) : ImpactLayer.elementsOf(colors);
        this.onStart = onStart;
        this.onDone = onDone;
        this.signature = signature == null ? CommanderSignature.NONE : signature;
        this.duration = EntranceStage.seconds(this.signature);
        root.setMouseTransparent(true);
        root.setManaged(false);
    }

    private static final double FREEZE_AT = freezeAt();

    private static double freezeAt() {
        try {
            final String v = System.getProperty("neo.entrance.freezeAt");
            return v == null ? Double.MAX_VALUE : Double.parseDouble(v);
        } catch (final NumberFormatException e) {
            return Double.MAX_VALUE;
        }
    }

    void start() {
        layer.getChildren().add(root);
        timer.start();
    }

    /** Lo que se espera por sus piezas, como mucho: que quepa entera antes del tope de {@link ImpactLayer}. */
    private double patience() {
        return Math.min(0.4, ImpactLayer.MAX_ENTRANCE_SECONDS - 0.15 - duration * signature.slowdown());
    }

    /** Fuera de la escena, o se ha apagado. */
    void stop() {
        timer.stop();
        layer.getChildren().remove(root);
    }

    private void step(final long now) {
        if (layer.getScene() == null || layer.getWidth() < 10 || layer.getHeight() < 10) {
            finish();
            return;
        }
        final Bounds b = layer.locate(card);
        if (b != null && b.getWidth() > 1 && b.getHeight() > 1) {
            slot = b;
        }
        if (stage == null) {
            // Montarla y pintar sus piezas lleva un momento la primera vez: el
            // reloj no anda hasta que esta todo, o se comeria el principio. La
            // carta ya se deja puesta, casi invisible, para que se guarde como imagen.
            build();
            paint(0);
            builtNs = now;
            return;
        }
        if (startNs < 0) {
            final boolean ready = stagePieces.ready() && (signaturePieces == null || signaturePieces.ready());
            if (!ready && (now - builtNs) / 1e9 < patience()) {
                return;
            }
            startNs = now;
            onStart.run();
            // Con su sonido (los de Neo Forge, 24-10-2026): Forge no tiene ninguno para esto.
            forge.neo.platform.NeoSfx.play(forge.neo.sound.NeoSounds.COMMANDER_ENTRANCE);
        }
        // -Dneo.entrance.freezeAt=S: se queda quieta en ese instante, para capturarla.
        // Mas despacio si la firma lo pide (Isshin): todo se estira a la vez.
        final double t = Math.min((now - startNs) / 1e9 / signature.slowdown(), FREEZE_AT);
        if (t >= duration) {
            finish();
            return;
        }
        paint(t);
    }

    private void finish() {
        stop();
        if (onDone != null) {
            onDone.run();
        }
    }

    // ---------------------------------------------------------------

    /**
     * Un instante entero, en los dos juegos de piezas. Lo usan la entrada y el
     * calentamiento ({@link #warm}), que asi piden exactamente las mismas imagenes.
     */
    private static void at(final EntranceStage stage, final SignatureMotion motion, final double t, final double duration,
            final double sx, final double sy, final double sw, final double sh, final double[] stageOut, final double[] motionOut) {
        stage.pose(t, sx, sy, sw, sh);
        if (stageOut != null) {
            stage.frame(t, duration, 0, 0, 0, 0, EntranceStage.LAND_AT, sx, sy, sh, stageOut);
        }
        if (motionOut != null) {
            stage.signature(motion, t, duration, sx, sy, sh, motionOut);
        }
    }

    /** Para saber lo grande que se vera cada pieza antes de tener su sitio: uno corriente. */
    private static MotionPainter.Moment sample(final EntranceStage stage, final SignatureMotion motion, final double w, final double h,
            final double duration, final boolean ofStage) {
        final double sh = h * 0.17;
        return (t, out) -> at(stage, motion, t, duration, w / 2, h * 0.7, sh * 5 / 7, sh, ofStage ? out : null, ofStage ? null : out);
    }

    /** Pide las piezas de la entrada de ese comandante, para que esten hechas cuando entre. */
    static void warm(final double w, final double h, final List<Color> colors, final CommanderSignature signature) {
        final List<Element> es = colors.isEmpty() ? List.of(Element.GOLD) : ImpactLayer.elementsOf(colors);
        final double seconds = EntranceStage.seconds(signature);
        final EntranceStage stage = new EntranceStage(w, h, es, signature);
        MotionPainter.warm(stage, sample(stage, null, w, h, seconds, true), seconds);
        final SignatureMotion motion = signature.motion(w, h);
        if (motion != null) {
            MotionPainter.warm(motion, sample(stage, motion, w, h, seconds, false), seconds);
        }
    }

    private void build() {
        final double w = layer.getWidth();
        final double h = layer.getHeight();
        stage = new EntranceStage(w, h, elements, signature);
        bigH = stage.cardHeight();
        bigW = bigH * 5 / 7;
        stagePieces = new MotionPainter(stage, sample(stage, null, w, h, duration, true), duration);
        motion = signature.motion(w, h);
        if (motion != null) {
            signaturePieces = new MotionPainter(motion, sample(stage, motion, w, h, duration, false), duration);
        }

        // Un foco de cine: los bordes a oscuras y el centro casi limpio.
        vignette = new Rectangle(0, 0, w, h);
        vignette.setFill(new RadialGradient(0, 0, 0.5, 0.46, 0.75, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.rgb(0, 0, 0, EntranceStage.vignette(0))),
                new Stop(0.45, Color.rgb(0, 0, 0, EntranceStage.vignette(0.45))),
                new Stop(1, Color.rgb(0, 0, 0, EntranceStage.vignette(1)))));
        vignette.setOpacity(0);

        final CardNode big = new CardNode(bigW);
        big.setCard(card);
        big.setMouseTransparent(true);
        // Una imagen que se mueve, no una carta que se vuelve a dibujar en cada fotograma.
        big.setCache(true);
        big.setCacheHint(CacheHint.SCALE_AND_ROTATE);
        gloss = new ImageView(gloss());
        gloss.setSmooth(true);
        // Un pelo mas pequenyo que la carta: es un rectangulo, y asomaba por fuera de su esquina redonda.
        final double inset = bigW * 0.016;
        gloss.setX(inset);
        gloss.setY(inset);
        gloss.setFitWidth(bigW - 2 * inset);
        gloss.setFitHeight(bigH - 2 * inset);
        gloss.setVisible(false);
        cardBox.getChildren().addAll(big, gloss);
        cardBox.setManaged(false);
        cardBox.getTransforms().add(cardPlace);
        cardBox.setOpacity(0);

        buildName(w, h);

        root.getChildren().add(vignette);
        root.getChildren().add(stagePieces.back);
        if (signaturePieces != null) {
            root.getChildren().add(signaturePieces.back);
        }
        root.getChildren().add(cardBox);
        if (signaturePieces != null) {
            root.getChildren().add(signaturePieces.front);
        }
        root.getChildren().addAll(band, title, subtitle, stagePieces.front);
    }

    /** LA BANDA DEL NOMBRE, como un rotulo de cine: se abre del centro hacia los lados, entre dos filos de oro. */
    private void buildName(final double w, final double h) {
        final double bandH = Math.max(46, h * 0.1);
        final double bandY = Math.min(h - bandH - 6, stage.bandTop());
        final Rectangle dark = new Rectangle(-w / 2, bandY, w, bandH);
        dark.setFill(new LinearGradient(0, 0, 1, 0, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.rgb(8, 10, 14, 0)),
                new Stop(0.24, Color.rgb(8, 10, 14, 0.82)),
                new Stop(0.76, Color.rgb(8, 10, 14, 0.82)),
                new Stop(1, Color.rgb(8, 10, 14, 0))));
        final LinearGradient gold = new LinearGradient(0, 0, 1, 0, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#F2C66D", 0)),
                new Stop(0.3, Color.web("#C99A48", 0.9)),
                new Stop(0.5, Color.web("#FFF0C0")),
                new Stop(0.7, Color.web("#C99A48", 0.9)),
                new Stop(1, Color.web("#F2C66D", 0)));
        final double thin = Math.max(1, h * 0.0018);
        final Rectangle top = new Rectangle(-w * 0.36, bandY, w * 0.72, thin);
        final Rectangle bottom = new Rectangle(-w * 0.36, bandY + bandH - thin, w * 0.72, thin);
        top.setFill(gold);
        bottom.setFill(gold);
        band = new Group(dark, top, bottom);
        band.setManaged(false);
        band.setLayoutX(w / 2);
        band.getTransforms().add(bandOpen);
        band.setOpacity(0);

        title = Lettering.name(forge.neo.card.CardText.nameOf(card).toUpperCase(Locale.ROOT), Math.max(22, bandH * 0.46), w * 0.62);
        title.setManaged(false);
        title.setLayoutX(w / 2);
        title.setLayoutY(bandY + bandH * 0.40);
        title.setOpacity(0);

        subtitle = new Text((subtitleText == null ? forge.neo.NeoText.get("entrance.commander") : subtitleText)
                .toUpperCase(Locale.ROOT));
        subtitle.setFont(Font.font(null, FontWeight.SEMI_BOLD, Math.max(11, bandH * 0.18)));
        subtitle.setFill(Color.web("#E6EBF2", 0.85));
        subtitle.setManaged(false);
        subtitle.setOpacity(0);
        subtitle.setX(w / 2 - subtitle.getLayoutBounds().getWidth() / 2);
        subtitle.setY(bandY + bandH * 0.86);
    }

    private static WritableImage glossImage;

    /** El brillo que cruza la carta: una franja en diagonal, tres cartas de ancho; se mueve la ventana. */
    private static WritableImage gloss() {
        if (glossImage == null) {
            final int h = 84;
            final int w = 180;
            final int[] px = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    final double d = x - w / 2.0 + (y - h / 2.0) * 0.42;
                    final double a = 0.46 * Math.exp(-d * d / 130) + 0.30 * Math.exp(-(d - 15) * (d - 15) / 9);
                    px[y * w + x] = (int) (Math.min(1, a) * 255) << 24 | 0xFFF8E2;
                }
            }
            glossImage = new WritableImage(w, h);
            glossImage.getPixelWriter().setPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(), px, 0, w);
        }
        return glossImage;
    }

    private void paint(final double t) {
        final double sx = slot == null ? Double.NaN : slot.getCenterX();
        final double sy = slot == null ? 0 : slot.getCenterY();
        final double sw = slot == null ? 0 : slot.getWidth();
        final double sh = slot == null ? 0 : slot.getHeight();
        at(stage, motion, t, duration, sx, sy, sw, sh, stagePieces.pose, signaturePieces == null ? null : signaturePieces.pose);
        stagePieces.paint();
        if (signaturePieces != null) {
            signaturePieces.paint();
        }
        vignette.setOpacity(stage.shade);

        // La primera vez se guarda como imagen al tamanyo que se va a lucir, no
        // al que trae al caer (casi el doble: serian cuatro veces mas puntos).
        final double scale = shown ? stage.cardScale : 1.05;
        shown = true;
        final double rad = Math.toRadians(stage.cardTilt);
        final double cos = Math.cos(rad) * scale;
        final double sin = Math.sin(rad) * scale;
        cardPlace.setToTransform(cos, -sin, stage.cardX - cos * bigW / 2 + sin * bigH / 2,
                sin, cos, stage.cardY - sin * bigW / 2 - cos * bigH / 2);
        cardBox.setOpacity(Math.max(t < EntranceStage.SLAM_AT ? 0.01 : 0, stage.cardAlpha));
        cardBox.setVisible(cardBox.getOpacity() > 0.004);
        final boolean shining = stage.glossAlpha > 0.01;
        gloss.setVisible(shining);
        if (shining) {
            gloss.setOpacity(stage.glossAlpha);
            gloss.setViewport(new Rectangle2D(120 * (1 - stage.gloss), 0, 60, 84));
        }

        bandOpen.setX(Math.max(0.001, stage.bandOpen));
        band.setOpacity(stage.bandAlpha);
        title.setOpacity(stage.nameAlpha);
        title.setScaleX(stage.nameScale);
        title.setScaleY(stage.nameScale);
        subtitle.setOpacity(stage.nameAlpha);
    }
}
