package forge.neo.ui;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntFunction;

import forge.neo.fx.Relief;
import javafx.application.Platform;
import javafx.scene.Group;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;

/**
 * <b>Los dibujos de {@code forge.neo.fx} en JavaFX.</b>
 *
 * <p>Pintar uno cuesta unos 40 ms: poco para uno, demasiado para las 97
 * reliquias de una vez en el hilo de interfaz. Asi que la imagen se devuelve
 * <b>ya y vacia</b>, se pinta en otro hilo y aparece sola al terminar. Cada
 * dibujo se pinta una vez por tamanyo; despues es una imagen como cualquier otra
 * y moverla no cuesta nada.
 */
public final class ReliefImages {

    private ReliefImages() {
    }

    /** Lo que se guarda como mucho: 12 millones de puntos son 48 MB. */
    private static final long LIMIT = 12_000_000;
    private static final int STEP = 16;
    private static final int BIGGEST = 768;

    private static final Map<String, WritableImage> CACHE = new LinkedHashMap<>(64, 0.75f, true);
    private static long held;

    private static final ExecutorService PAINTERS = Executors.newFixedThreadPool(2, r -> {
        final Thread t = new Thread(r, "neo-dibujos");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });

    /**
     * Ese dibujo a ese tamanyo. Solo desde el hilo de interfaz.
     *
     * @param key  quien es (dos dibujos distintos, dos claves)
     * @param size lo que va a medir en pantalla, en unidades de la escena
     * @param bake quien lo pinta, a tantos pixeles de lado
     */
    public static Image get(final String key, final double size, final IntFunction<Relief.Baked> bake) {
        final int px = pixels(size);
        final String k = key + "@" + px;
        final WritableImage old = CACHE.get(k);
        if (old != null) {
            return old;
        }
        final WritableImage img = new WritableImage(px, px);
        CACHE.put(k, img);
        held += (long) px * px;
        // Lo que lleva mas tiempo sin pedirse se suelta; si alguien lo tiene en
        // pantalla, sigue vivo hasta que deje de usarlo.
        for (final Iterator<WritableImage> it = CACHE.values().iterator(); held > LIMIT && it.hasNext();) {
            final WritableImage out = it.next();
            if (out == img) {
                break;
            }
            held -= (long) (out.getWidth() * out.getHeight());
            it.remove();
        }
        PAINTERS.execute(() -> {
            try {
                final Relief.Baked b = bake.apply(px);
                Platform.runLater(() -> img.getPixelWriter().setPixels(0, 0, b.width, b.height,
                        PixelFormat.getIntArgbInstance(), b.argb, 0, b.width));
            } catch (final RuntimeException | OutOfMemoryError e) {
                // Un dibujo que falla se queda en blanco: nunca para el juego. Y no se
                // guarda: la proxima vez que se pida, se vuelve a intentar.
                System.err.println("[dibujos] " + key + ": " + e);
                Platform.runLater(() -> {
                    if (CACHE.remove(k, img)) {
                        held -= (long) px * px;
                    }
                });
            }
        });
        return img;
    }

    /** Para lo que se pinta aparte del hilo de interfaz ({@link SpriteImages}). */
    static void later(final Runnable painting) {
        PAINTERS.execute(painting);
    }

    /** Lo mismo, en un nodo centrado en el (0,0): colocarlo es poner el centro. */
    public static Group centred(final String key, final double size, final IntFunction<Relief.Baked> bake) {
        final ImageView v = new ImageView(get(key, size, bake));
        v.setFitWidth(size);
        v.setFitHeight(size);
        v.setX(-size / 2);
        v.setY(-size / 2);
        v.setSmooth(true);
        final Group g = new Group(v);
        g.setMouseTransparent(true);
        return g;
    }

    /** De unidades de escena a pixeles de pantalla, en escalones: que cambiar 3 px no lo repinte. */
    private static int pixels(final double size) {
        final int px = (int) Math.ceil(size * MotionPainter.outputScale() / STEP) * STEP;
        return Math.max(2 * STEP, Math.min(BIGGEST, px));
    }
}
