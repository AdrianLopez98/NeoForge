package forge.neo;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import javax.imageio.ImageIO;

import forge.item.PaperCard;
import forge.neo.ascent.AscentNode;
import forge.neo.ascent.AscentRelic;
import forge.neo.ascent.AscentRelics;
import forge.neo.ascent.AscentRun;
import forge.neo.card.RelicEmblem;
import forge.neo.fx.LeagueEmblems;
import forge.neo.fx.MapNodes;
import forge.neo.fx.Relief;
import forge.neo.fx.SpriteBaker;
import forge.neo.horde.HordeFace;
import forge.neo.match.FxScenes;
import forge.neo.match.SignatureMotion;
import forge.neo.match.SignatureSprite;
import forge.neo.rogue.RogueEmblems;

/**
 * <b>Todos los dibujos, a PNG</b> ({@code run.cmd fxexport <carpeta>}): lo que
 * lleva NeoForge Android en {@code assets/}. Alli no hay que pintarlos (en un
 * movil modesto costaria medio segundo cada uno): se leen ya hechos, y son los
 * mismos que los del escritorio, punto por punto.
 *
 * <p>No se copian a mano: {@code python tools/dibujos-android.py} llama a esto,
 * los pasa a WebP y los deja en su sitio. Hay que hacerlo cada vez que se anyade
 * o se retoca uno.
 */
public final class FxExport {

    private FxExport() {
    }

    /** A cuanto van: un emblema llena como mucho media carta ampliada. */
    private static final int EMBLEM = 320;
    private static final int NODE = 160;
    /** Pixeles por unidad de las piezas de los efectos (miden 100), como mucho: las luces son todo degradado. */
    private static final double SPRITE = 4.2;
    private static final double LIGHT = 1.6;

    private interface Job {
        void add(String name, Supplier<Relief.Baked> bake);
    }

    public static void run(final File dir) {
        final ExecutorService pool = Executors.newFixedThreadPool(Math.max(2, Runtime.getRuntime().availableProcessors() / 2));
        final AtomicInteger done = new AtomicInteger();
        final AtomicInteger bad = new AtomicInteger();
        final Job job = (name, bake) -> pool.execute(() -> {
            try {
                write(new File(dir, name + ".png"), bake.get());
                done.incrementAndGet();
            } catch (final IOException | RuntimeException e) {
                bad.incrementAndGet();
                System.out.println("  FALLO  " + name + ": " + e);
            }
        });
        for (final AscentRelic r : relics()) {
            job.add("relics/" + r.getId(), () -> RelicEmblem.bake(r, EMBLEM));
        }
        for (final RogueEmblems.Emblem e : RogueEmblems.all()) {
            job.add("rogue/" + e.key(), () -> RelicEmblem.bake(e, EMBLEM));
        }
        for (final HordeFace f : HordeFace.all()) {
            job.add("horde/" + f.id, () -> RelicEmblem.bake(f, EMBLEM));
        }
        for (final AscentNode.Kind k : AscentNode.Kind.values()) {
            job.add("nodes/" + k.name().toLowerCase(Locale.ROOT), () -> MapNodes.of(k.name()).bake(NODE, 0));
        }
        for (int i = 0; i < LeagueEmblems.COUNT; i++) {
            final int d = i;
            job.add("league/" + d, () -> LeagueEmblems.of(d).bake(EMBLEM, 0));
        }
        final Map<String, SignatureSprite> sprites = new TreeMap<>();
        final Map<String, Double> longest = longest(sprites);
        final Map<String, String> index = new ConcurrentSkipListMap<>();
        for (final Map.Entry<String, SignatureSprite> e : sprites.entrySet()) {
            pool.execute(() -> {
                try {
                    final boolean light = SpriteBaker.isLight(e.getValue());
                    final double scale = Math.max(0.8, Math.min(light ? LIGHT : SPRITE, longest.get(e.getKey()) / SignatureSprite.UNIT));
                    final SpriteBaker.Baked b = SpriteBaker.bake(light ? e.getValue().in(0) : e.getValue(), scale);
                    // La luz se tinye en el movil contando desde su centro: esa va entera.
                    final int[] box = light ? new int[] {0, 0, b.width, b.height} : visible(b.width, b.height, b.argb);
                    write(new File(dir, "sprites/" + e.getKey() + ".png"), b.width, b.height, b.argb, box);
                    index.put(e.getKey(), String.format(Locale.ROOT, "%s %.2f %.2f %.4f %s", e.getKey(), b.baseX - box[0], b.baseY - box[1],
                            b.pxPerUnit, light ? "luz" : "-"));
                    done.incrementAndGet();
                } catch (final IOException | RuntimeException x) {
                    bad.incrementAndGet();
                    System.out.println("  FALLO  sprites/" + e.getKey() + ": " + x);
                }
            });
        }
        pool.shutdown();
        try {
            pool.awaitTermination(5, TimeUnit.MINUTES);
            java.nio.file.Files.write(new File(dir, "sprites/indice.txt").toPath(), index.values(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (final IOException e) {
            bad.incrementAndGet();
            System.out.println("  FALLO  el indice: " + e);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        System.out.println("  " + done + " dibujos en " + dir + (bad.get() == 0 ? "" : ", " + bad + " FALLOS"));
    }

    /**
     * Todas las piezas de los efectos y lo mas larga que llega a verse cada una en
     * un movil de 1080: a eso se pinta. Salen de recorrer las coreografias, no de
     * una lista que se quede corta.
     */
    private static Map<String, Double> longest(final Map<String, SignatureSprite> sprites) {
        final Map<String, Double> out = new TreeMap<>();
        for (final FxScenes.Scene s : FxScenes.all(2400, 1080)) {
            final double[] pose = new double[s.motion.count() * SignatureMotion.STRIDE];
            for (int k = 0; k <= 40; k++) {
                s.moment.at(s.seconds * k / 40, pose);
                for (int i = 0; i < s.motion.count(); i++) {
                    final String n = s.motion.sprite(i).base();
                    sprites.putIfAbsent(n, s.motion.sprite(i));
                    if (pose[i * SignatureMotion.STRIDE + SignatureMotion.ALPHA] > 0.02) {
                        out.merge(n, pose[i * SignatureMotion.STRIDE + SignatureMotion.LEN], Math::max);
                    } else {
                        out.putIfAbsent(n, 0.0);
                    }
                }
            }
        }
        // La de las flechas no sale en ninguna coreografia.
        sprites.put(SignatureSprite.BEAD.base(), SignatureSprite.BEAD);
        out.put(SignatureSprite.BEAD.base(), 90.0);
        return out;
    }

    /** Las del catalogo y las dos del jefe del acto 3, que tambien se ven en la mesa. */
    static List<AscentRelic> relics() {
        AscentRelics.install();
        final List<AscentRelic> all = new ArrayList<>(AscentRelics.all());
        for (final AscentRun.Mode mode : AscentRun.Mode.values()) {
            final PaperCard boss = AscentRelics.bossPhaseCard(mode);
            final AscentRelic r = boss == null ? null : AscentRelics.byCardName(boss.getName());
            if (r != null) {
                all.add(r);
            }
        }
        return all;
    }

    /**
     * Donde hay dibujo: x, y, ancho y alto. A la grafica de un movil le cuesta el
     * rectangulo entero, se vea algo o no, y a un rayo le sobraba el 41 %.
     */
    private static int[] visible(final int w, final int h, final int[] argb) {
        int left = w;
        int top = h;
        int right = 0;
        int bottom = 0;
        for (int i = 0; i < argb.length; i++) {
            if (argb[i] >>> 24 > 2) {
                left = Math.min(left, i % w);
                right = Math.max(right, i % w + 1);
                top = Math.min(top, i / w);
                bottom = i / w + 1;
            }
        }
        if (right <= left) {
            return new int[] {0, 0, w, h};
        }
        // Dos puntos de aire: si el dibujo toca el borde, girado se le ve el corte.
        left = Math.max(0, left - 2);
        top = Math.max(0, top - 2);
        return new int[] {left, top, Math.min(w, right + 2) - left, Math.min(h, bottom + 2) - top};
    }

    private static void write(final File f, final Relief.Baked b) throws IOException {
        write(f, b.width, b.height, b.argb, new int[] {0, 0, b.width, b.height});
    }

    /** @param box el trozo que se guarda: x, y, ancho y alto */
    private static void write(final File f, final int w, final int h, final int[] argb, final int[] box) throws IOException {
        if (!f.getParentFile().isDirectory() && !f.getParentFile().mkdirs() && !f.getParentFile().isDirectory()) {
            throw new IOException("no se puede crear " + f.getParentFile());
        }
        final BufferedImage out = new BufferedImage(box[2], box[3], BufferedImage.TYPE_INT_ARGB);
        out.setRGB(0, 0, box[2], box[3], argb, box[1] * w + box[0], w);
        ImageIO.write(out, "png", f);
    }
}
