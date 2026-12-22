package forge.neo.ui;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import forge.neo.fx.SpriteBaker;
import forge.neo.match.SignatureSprite;
import javafx.application.Platform;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;

/**
 * <b>Las piezas de los efectos en JavaFX</b> ({@link SpriteBaker}): cada una se
 * pinta <b>una vez</b>, en otro hilo, y luego es una imagen que se mueve.
 *
 * <p>Quien la pide la recibe ya, con la imagen todavia a null si no estaba: esa
 * pieza no se ve hasta que llega, unas centesimas despues, y el hilo de interfaz
 * no espera nunca. Lo que se sabe que va a hacer falta (las piezas de los
 * comandantes de la mesa, las de un hechizo que espera en el stack) se pide
 * antes, sin prisa: ver {@code warm} en {@link ImpactLayer}.
 *
 * <p><b>Por tamanyos.</b> JavaFX no guarda versiones reducidas de una imagen: una
 * grande encogida a la decima parte parpadea, y una pequenya agrandada se ve
 * borrosa. Se pinta en el escalon que toca a lo mas grande que se va a ver.
 */
final class SpriteImages {

    private SpriteImages() {
    }

    /** Una pieza a un tamanyo. Los numeros valen cuando {@link #image} ya no es null. */
    static final class Piece {
        WritableImage image;
        /** Donde cae la base del dibujo (su 0,0) dentro de la imagen. */
        double baseX;
        double baseY;
        /** Pixeles de la imagen por unidad del dibujo: lo que es todo degradado se pinta a menos de lo pedido. */
        double pxPerUnit;
        /** Si ya la ha cogido alguien para pintarla: se puede pedir dos veces, con y sin prisa. */
        private final AtomicBoolean taken = new AtomicBoolean();
        private Runnable painting;
        private boolean hurried;
        private boolean failed;
    }

    /** Un encargo. Lo que se esta esperando ya va delante de lo que se prepara por si acaso. */
    private static final class Job implements Runnable, Comparable<Job> {
        private static final AtomicLong ORDER = new AtomicLong();
        private final Piece piece;
        private final boolean urgent;
        private final long order = ORDER.incrementAndGet();

        Job(final Piece piece, final boolean urgent) {
            this.piece = piece;
            this.urgent = urgent;
        }

        @Override
        public void run() {
            if (piece.taken.compareAndSet(false, true)) {
                piece.painting.run();
            }
        }

        @Override
        public int compareTo(final Job o) {
            return urgent != o.urgent ? urgent ? -1 : 1 : Long.compare(order, o.order);
        }
    }

    private static final ThreadPoolExecutor PAINTERS;

    static {
        final int n = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
        PAINTERS = new ThreadPoolExecutor(n, n, 15, TimeUnit.SECONDS, new PriorityBlockingQueue<>(), r -> {
            final Thread t = new Thread(r, "neo-piezas");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY + 1);
            return t;
        });
        PAINTERS.allowCoreThreadTimeOut(true);
    }

    private static final double[] STEPS = {0.5, 1, 1.9, 3.4, 5.2};

    /**
     * Lo que se guarda como mucho: 12 millones de puntos son 48 MB. Es lo que
     * ocupan los destellos y cuatro comandantes en 4K; a 1080p, la mitad. Con menos,
     * la entrada que se habia preparado al empezar se tiraba antes de usarse.
     */
    private static final long LIMIT = 12_000_000;

    private static final Map<String, Piece> CACHE = new LinkedHashMap<>(64, 0.75f, true);
    private static long held;

    /**
     * Solo desde el hilo de interfaz.
     *
     * @param pxPerUnit pixeles de pantalla por unidad del dibujo cuando mas grande se va a ver
     * @param urgent    si se va a ver ya; si no, es por adelantar trabajo
     */
    static Piece get(final SignatureSprite sprite, final double pxPerUnit, final boolean urgent) {
        double step = STEPS[STEPS.length - 1];
        for (final double s : STEPS) {
            // Un poco mas grande que su imagen no se nota; el doble, si.
            if (s * 1.15 >= pxPerUnit) {
                step = s;
                break;
            }
        }
        step = SpriteBaker.scaleOf(sprite, step);
        final String key = sprite.name + "@" + step;
        final Piece old = CACHE.get(key);
        if (old != null) {
            if (urgent && !old.hurried && old.image == null) {
                old.hurried = true;
                PAINTERS.execute(new Job(old, true));
            }
            return old;
        }
        final Piece piece = new Piece();
        CACHE.put(key, piece);
        final double size = step;
        piece.hurried = urgent;
        piece.painting = () -> {
            final SpriteBaker.Baked b;
            try {
                b = SpriteBaker.bake(sprite, size);
            } catch (final RuntimeException | OutOfMemoryError e) {
                Platform.runLater(() -> fail(key, piece, e));
                return;
            }
            Platform.runLater(() -> {
                final WritableImage img;
                try {
                    img = new WritableImage(b.width, b.height);
                    img.getPixelWriter().setPixels(0, 0, b.width, b.height, PixelFormat.getIntArgbInstance(), b.argb, 0, b.width);
                } catch (final RuntimeException | OutOfMemoryError e) {
                    fail(key, piece, e);
                    return;
                }
                piece.baseX = b.baseX;
                piece.baseY = b.baseY;
                piece.pxPerUnit = b.pxPerUnit;
                piece.image = img;
                if (CACHE.get(key) == piece) {
                    held += (long) b.width * b.height;
                    trim(piece);
                }
            });
        };
        PAINTERS.execute(new Job(piece, urgent));
        return piece;
    }

    /** Una pieza que falla no se ve: nunca para el juego. La proxima vez que se pida, se vuelve a intentar. */
    private static void fail(final String key, final Piece piece, final Throwable e) {
        System.err.println("[piezas] " + key + ": " + e);
        piece.failed = true;
        CACHE.remove(key, piece);
    }

    /** Si esa pieza ya esta (o no va a estar nunca, y no hay que esperarla). */
    static boolean settled(final Piece p) {
        return p.image != null || p.failed;
    }

    /** Suelta lo que lleva mas tiempo sin pedirse. Si un efecto lo esta usando, sigue vivo hasta que acabe. */
    private static void trim(final Piece keep) {
        for (final Iterator<Piece> it = CACHE.values().iterator(); held > LIMIT && it.hasNext();) {
            final Piece out = it.next();
            if (out == keep || out.image == null) {
                continue;
            }
            held -= (long) (out.image.getWidth() * out.image.getHeight());
            it.remove();
        }
    }

    /** Cuantas hay y cuantos millones de puntos ocupan. Para las pruebas. */
    static String usage() {
        return CACHE.size() + " piezas, " + held / 1000 + " mil puntos";
    }
}
