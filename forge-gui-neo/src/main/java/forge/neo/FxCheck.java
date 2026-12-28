package forge.neo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Supplier;

import forge.neo.ascent.AscentNode;
import forge.neo.ascent.AscentRelic;
import forge.neo.card.RelicEmblem;
import forge.neo.fx.Letters;
import forge.neo.fx.MapNodes;
import forge.neo.fx.LeagueEmblems;
import forge.neo.fx.Relief;
import forge.neo.fx.SpriteBaker;
import forge.neo.horde.HordeFace;
import forge.neo.match.ArrowShape;
import forge.neo.match.CommanderSignature;
import forge.neo.match.Element;
import forge.neo.match.EntranceStage;
import forge.neo.match.FxScenes;
import forge.neo.match.SignatureMotion;
import forge.neo.match.SignatureSprite;
import forge.neo.match.SpellSignature;
import forge.neo.rogue.RogueEmblems;

/**
 * <b>Los efectos y los dibujos, sin mirarlos</b> ({@code run.cmd fxcheck}). Lo
 * que se rompe al anyadir uno y no da ningun error:
 *
 * <ul>
 *   <li>una coreografia que da un numero imposible en algun instante (la pieza
 *       desaparece, o sale en la otra punta), que lleva mas piezas de las que
 *       aguanta un movil, o que acaba <b>de golpe</b> con algo todavia a la vista;</li>
 *   <li>un dibujo vacio o cortado por el borde de su caja;</li>
 *   <li>dos reliquias con la misma cara;</li>
 *   <li>una luz que no se deja cambiar de color, que es como las lleva Android;</li>
 *   <li>una flecha que no llega a su carta;</li>
 *   <li>el nombre del comandante detras de la mano, en un movil;</li>
 *   <li>una quitada que tapa la mesa entera.</li>
 * </ul>
 */
public final class FxCheck {

    private FxCheck() {
    }

    private static int passed;
    private static int failed;

    public static void run() {
        passed = 0;
        failed = 0;
        final Map<String, SignatureSprite> sprites = scenes();
        sprites(sprites);
        lights();
        emblems();
        arrows();
        letters();
        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de los efectos han fallado");
        }
    }

    private static void check(final boolean ok, final String what) {
        if (ok) {
            passed++;
            System.out.println("  OK   " + what);
        } else {
            failed++;
            System.out.println("  FALLO  " + what);
        }
    }

    /** Lo que queda a la vista en el ultimo fotograma: mas que esto se nota desaparecer. */
    private static final double LEFTOVER = 0.30;

    private static Map<String, SignatureSprite> scenes() {
        final Map<String, SignatureSprite> sprites = new TreeMap<>();
        final List<String> impossible = new ArrayList<>();
        final List<String> crowded = new ArrayList<>();
        final List<String> abrupt = new ArrayList<>();
        final List<String> empty = new ArrayList<>();
        int most = 0;
        String busiest = "";
        int frames = 0;
        // En un monitor y en un movil apaisado: hay coreografias que miden a lo ancho.
        final double[][] tables = {{1920, 1080}, {2400, 1080}, {1280, 800}};
        for (final double[] size : tables) {
            for (final FxScenes.Scene s : FxScenes.all(size[0], size[1])) {
                final int n = s.motion.count();
                if (n > s.cap) {
                    crowded.add(s.name + " (" + n + " de " + s.cap + ")");
                }
                if (n > most) {
                    most = n;
                    busiest = s.name;
                }
                final double[] pose = new double[n * SignatureMotion.STRIDE];
                final double huge = 4 * Math.hypot(size[0], size[1]);
                double seen = 0;
                double last = 0;
                for (double t = 0; t < s.seconds; t += 1 / 60.0) {
                    s.moment.at(t, pose);
                    frames++;
                    double now = 0;
                    for (int i = 0; i < n; i++) {
                        final int o = i * SignatureMotion.STRIDE;
                        final double alpha = pose[o + SignatureMotion.ALPHA];
                        final double len = pose[o + SignatureMotion.LEN];
                        boolean ok = alpha >= 0 && alpha <= 1.0001 && len >= 0 && len < huge;
                        for (int k = 0; k < SignatureMotion.STRIDE; k++) {
                            ok &= Double.isFinite(pose[o + k]);
                        }
                        ok &= Math.abs(pose[o + SignatureMotion.X]) < huge && Math.abs(pose[o + SignatureMotion.Y]) < huge;
                        if (!ok) {
                            impossible.add(String.format(Locale.ROOT, "%s, pieza %d (%s) en %.2f s: %s", s.name, i, s.motion.sprite(i).name, t,
                                    Arrays.toString(Arrays.copyOfRange(pose, o, o + SignatureMotion.STRIDE))));
                        }
                        // Lo que de verdad se ve: dentro de la mesa y con algo de tamanyo.
                        final boolean inside = pose[o] > -len && pose[o] < size[0] + len && pose[o + 1] > -len && pose[o + 1] < size[1] + len;
                        now = Math.max(now, inside && len > 3 ? alpha : 0);
                    }
                    seen = Math.max(seen, now);
                    last = now;
                }
                if (seen < 0.3) {
                    empty.add(s.name);
                }
                if (last > LEFTOVER) {
                    abrupt.add(String.format(Locale.ROOT, "%s (%.2f)", s.name, last));
                }
                for (int i = 0; i < n; i++) {
                    sprites.putIfAbsent(s.motion.sprite(i).base(), s.motion.sprite(i));
                }
            }
        }
        final List<String> wide = spread();
        check(wide.isEmpty(), "una quitada no ocupa la mesa, tampoco en un movil de pie" + first(wide));
        // En un movil la mano va por delante: 220 de los 1080 de alto. Y en un monitor, donde siempre.
        final EntranceStage phone = new EntranceStage(2400, 1080, List.of(Element.FIRE), CommanderSignature.NONE, 860, 108);
        final EntranceStage desk = new EntranceStage(1920, 1080, List.of(Element.FIRE), CommanderSignature.NONE);
        phone.pose(0.95, Double.NaN, 0, 0, 0);
        final double top = phone.cardY - phone.cardHeight() * phone.cardScale / 2;
        check(phone.bandTop() + 108 <= 860 && top >= 0.08 * 1080 && phone.cardHeight() > 0.5 * 1080 && desk.cardHeight() == 0.6 * 1080,
                "en un movil la carta y su nombre salen enteros por encima de la mano (de " + Math.round(top) + " a "
                        + Math.round(phone.bandTop() + 108) + ")");
        final EntranceStage upright = new EntranceStage(1080, 2400, List.of(Element.FIRE), CommanderSignature.NONE, 2000, 240);
        final double wideCard = upright.cardHeight() * 5 / 7 / 1080;
        check(wideCard > 0.45 && wideCard < 0.6, "y de pie la carta deja sitio a los lados para lo suyo (ocupa el "
                + Math.round(100 * wideCard) + "% del ancho)");
        check(impossible.isEmpty(), "ninguna pieza en un sitio imposible, en " + frames + " fotogramas" + first(impossible));
        check(crowded.isEmpty(), "ninguna pasa de sus piezas; la que mas, " + busiest + " con " + most + first(crowded));
        check(empty.isEmpty(), "todas se ven" + first(empty));
        check(abrupt.isEmpty(), "ninguna acaba de golpe" + first(abrupt));
        return sprites;
    }

    /** Los hechizos de un solo objetivo que tapan mas de lo que les toca: quitar una carta no es limpiar la mesa. */
    private static List<String> spread() {
        final List<String> wide = new ArrayList<>();
        for (final double[] size : new double[][] {{1920, 1080}, {2400, 1080}, {1080, 2400}}) {
            final double side = Math.min(size[0], size[1]);
            for (final SpellSignature s : SpellSignature.values()) {
                final SignatureMotion m = s.atTarget ? s.motion(size[0], size[1]) : null;
                if (m == null) {
                    continue;
                }
                final double[] pose = new double[m.count() * SignatureMotion.STRIDE];
                double most = 0;
                for (double t = 0; t < SpellSignature.DURATION; t += 1 / 60.0) {
                    SpellSignature.frame(m, t, size[0], size[1], size[0] * 0.4, size[1] * 0.3, side * 0.14, pose);
                    for (int i = 0; i < m.count(); i++) {
                        final int o = i * SignatureMotion.STRIDE;
                        most = Math.max(most, pose[o + SignatureMotion.ALPHA] > 0.12 ? pose[o + SignatureMotion.LEN] : 0);
                    }
                }
                if (most > 0.62 * side) {
                    wide.add(String.format(Locale.ROOT, "%s en %.0fx%.0f (%.0f %%)", s, size[0], size[1], 100 * most / side));
                }
            }
        }
        return wide;
    }

    private static String first(final List<String> bad) {
        return bad.isEmpty() ? "" : ": " + String.join("; ", bad.subList(0, Math.min(8, bad.size()))) + (bad.size() > 8 ? "... (" + bad.size() + ")" : "");
    }

    private static void sprites(final Map<String, SignatureSprite> all) {
        final List<String> blank = java.util.Collections.synchronizedList(new ArrayList<>());
        final List<String> cut = java.util.Collections.synchronizedList(new ArrayList<>());
        final List<String> broken = java.util.Collections.synchronizedList(new ArrayList<>());
        all.entrySet().parallelStream().forEach(e -> {
            try {
                final SpriteBaker.Baked b = SpriteBaker.bake(e.getValue(), 1.3);
                double ink = 0;
                int edge = 0;
                for (int y = 0; y < b.height; y++) {
                    for (int x = 0; x < b.width; x++) {
                        final int a = b.argb[y * b.width + x] >>> 24;
                        ink += a / 255.0;
                        if (x == 0 || y == 0 || x == b.width - 1 || y == b.height - 1) {
                            edge = Math.max(edge, a);
                        }
                    }
                }
                if (ink < 20) {
                    blank.add(e.getKey());
                }
                if (edge > 26) {
                    cut.add(e.getKey() + " (" + edge + ")");
                }
            } catch (final RuntimeException x) {
                broken.add(e.getKey() + ": " + x);
            }
        });
        check(broken.isEmpty(), all.size() + " piezas se pintan" + first(broken));
        check(blank.isEmpty(), "ninguna sale vacia" + first(blank));
        check(cut.isEmpty(), "ninguna se corta por el borde" + first(cut));
    }

    /** Pintada en negro y coloreada despues tiene que salir igual que pintada de ese color. */
    private static void lights() {
        final int rgb = 0xE05AA0;
        int worst = 0;
        String where = "";
        for (final SignatureSprite s : new SignatureSprite[] {SignatureSprite.RAYS.in(rgb), SignatureSprite.AURA.in(rgb),
                SignatureSprite.SHOCK.in(rgb), SignatureSprite.FRAME.in(rgb), SignatureSprite.VORTEX.in(rgb), SignatureSprite.HIT.in(rgb),
                SignatureSprite.BEAD.in(rgb), SignatureSprite.RAYS.in(0xFFF1D2, 0x8A3FF0, 0xFF3A18)}) {
            final int[] direct = SpriteBaker.bake(s, 1).argb;
            final SpriteBaker.Baked black = SpriteBaker.bake(s.in(0), 1);
            final int[] dyed = black.argb;
            SpriteBaker.colour(dyed, black.width, black.baseX, black.baseY, black.pxPerUnit, s);
            for (int i = 0; i < direct.length; i++) {
                final int a = Math.max(direct[i] >>> 24, dyed[i] >>> 24);
                for (int k = 0; k <= 24; k += 8) {
                    // Lo que se ve: el canal por lo que tapa.
                    final int d = Math.abs((direct[i] >>> k & 0xFF) - (dyed[i] >>> k & 0xFF)) * (k == 24 ? 255 : a) / 255;
                    if (d > worst) {
                        worst = d;
                        where = s.name;
                    }
                }
            }
        }
        check(worst <= 3, "las luces cambian de color sin perder nada (diferencia maxima " + worst + " de 255, en " + where + ")");
    }

    private static void emblems() {
        final Map<String, Supplier<Relief.Baked>> relics = new TreeMap<>();
        for (final AscentRelic r : FxExport.relics()) {
            relics.put(r.getId(), () -> RelicEmblem.bake(r, 64));
        }
        different("reliquias", relics);
        final Map<String, Supplier<Relief.Baked>> rogue = new TreeMap<>();
        for (final RogueEmblems.Emblem e : RogueEmblems.all()) {
            rogue.put(e.key(), () -> RelicEmblem.bake(e, 64));
        }
        different("emblemas de Rogue", rogue);
        final Map<String, Supplier<Relief.Baked>> horde = new TreeMap<>();
        for (final HordeFace f : HordeFace.all()) {
            horde.put(f.id, () -> RelicEmblem.bake(f, 64));
        }
        different("cartas de la Horda", horde);
        final Map<String, Supplier<Relief.Baked>> nodes = new TreeMap<>();
        for (final AscentNode.Kind k : AscentNode.Kind.values()) {
            nodes.put(k.name(), () -> MapNodes.of(k.name()).bake(64, 0));
        }
        different("iconos del mapa", nodes);
        final Map<String, Supplier<Relief.Baked>> league = new TreeMap<>();
        for (int i = 0; i < LeagueEmblems.COUNT; i++) {
            final int d = i;
            league.put("liga " + d, () -> LeagueEmblems.of(d).bake(64, 0));
        }
        different("emblemas de la Liga", league);
        final List<String> out = new ArrayList<>();
        for (final Map.Entry<String, Relief> e : RelicEmblem.drawings().entrySet()) {
            final double far = e.getValue().reach();
            if (far > 54) {
                out.add(String.format(Locale.ROOT, "%s (%.0f)", e.getKey(), far));
            }
        }
        for (final AscentNode.Kind k : AscentNode.Kind.values()) {
            final double far = MapNodes.of(k.name()).reach();
            if (far > 54) {
                out.add(String.format(Locale.ROOT, "mapa %s (%.0f)", k, far));
            }
        }
        for (int i = 0; i < LeagueEmblems.COUNT; i++) {
            final double far = LeagueEmblems.of(i).reach();
            if (far > 54) {
                out.add(String.format(Locale.ROOT, "liga %d (%.0f)", i, far));
            }
        }
        check(out.isEmpty(), "ningun emblema se sale de su caja" + first(out));
    }

    private static void different(final String what, final Map<String, Supplier<Relief.Baked>> all) {
        final Map<Integer, String> faces = new HashMap<>();
        final List<String> same = new ArrayList<>();
        final List<String> blank = new ArrayList<>();
        final List<String> square = new ArrayList<>();
        final Map<String, int[]> baked = new java.util.concurrent.ConcurrentSkipListMap<>();
        all.entrySet().parallelStream().forEach(e -> baked.put(e.getKey(), e.getValue().get().argb));
        for (final Map.Entry<String, int[]> e : baked.entrySet()) {
            double ink = 0;
            for (final int p : e.getValue()) {
                ink += (p >>> 24) / 255.0;
            }
            if (ink < 64 * 64 * 0.06) {
                blank.add(e.getKey());
            }
            // El resplandor y la sombra se apagan antes del filo: cortados, se veia el cuadrado de la imagen.
            double rim = 0;
            for (int i = 0; i < 64; i++) {
                for (final int p : new int[] {i, 63 * 64 + i, i * 64, i * 64 + 63}) {
                    rim += e.getValue()[p] >>> 24;
                }
            }
            if (rim / 256 > 3) {
                square.add(e.getKey());
            }
            final String twin = faces.putIfAbsent(Arrays.hashCode(e.getValue()), e.getKey());
            if (twin != null) {
                same.add(twin + " = " + e.getKey());
            }
        }
        check(same.isEmpty() && blank.isEmpty(), all.size() + " " + what + ", todas con cara y todas distintas" + first(same) + first(blank));
        check(square.isEmpty(), what + ": el resplandor no acaba en un cuadrado" + first(square));
    }

    private static void arrows() {
        final Random dice = new Random(5);
        final List<String> bad = new ArrayList<>();
        final ArrowShape a = new ArrowShape();
        final double[] tip = new double[2];
        for (int i = 0; i < 4000; i++) {
            final double fw = 40 + dice.nextInt(120);
            final double tw = i % 7 == 0 ? 0 : 40 + dice.nextInt(120);
            final double fx = dice.nextInt(1800);
            final double fy = dice.nextInt(900);
            final double tx = i % 11 == 0 ? fx : dice.nextInt(1800);
            final double ty = i % 13 == 0 ? fy : dice.nextInt(900);
            final boolean block = i % 3 == 0;
            final boolean rise = i % 3 == 1;
            a.aim(fx, fy, fw, fw * 1.4, tx, ty, tw, tw * 1.4, block, rise, 3 + dice.nextInt(10), 1);
            if (a.isEmpty()) {
                continue;
            }
            boolean ok = true;
            for (final double[] shape : new double[][] {a.body, a.light, a.shade}) {
                for (final double v : shape) {
                    ok &= Double.isFinite(v) && Math.abs(v) < 6000;
                }
            }
            a.point(1, tip);
            ok &= tip[0] >= tx - 1 && tip[0] <= tx + tw + 1 && tip[1] >= ty - 1 && tip[1] <= ty + tw * 1.4 + 1;
            ok &= !a.aim(fx, fy, fw, fw * 1.4, tx, ty, tw, tw * 1.4, block, rise, a.width(), 1);
            if (!ok) {
                bad.add("flecha " + i);
            }
        }
        check(bad.isEmpty(), "las flechas acaban en su carta, y quietas no se vuelven a calcular" + first(bad));
    }

    private static void letters() {
        // Una letra de mentira: un cuadrado con su margen.
        final int n = 64;
        final int[] text = new int[n * n];
        for (int y = 22; y < 42; y++) {
            Arrays.fill(text, y * n + 22, y * n + 42, 0xFFFFFFFF);
        }
        final Relief.Baked b = Letters.emboss(text, n, n, Letters.WOUND, 32);
        final int middle = b.argb[32 * n + 32];
        check(b.width == n && middle >>> 24 == 255 && (middle >> 16 & 0xFF) > (middle & 0xFF) && b.argb[0] >>> 24 < 40,
                "las letras salen con volumen y con su margen");
    }
}
