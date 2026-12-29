package forge.neo.draft;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import forge.card.CardEdition;
import forge.deck.Deck;
import forge.gamemodes.limited.BoosterDraft;
import forge.gamemodes.limited.CustomLimited;
import forge.gamemodes.limited.LimitedPoolType;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.ascent.AscentSeed;
import forge.util.MyRandom;

/**
 * <b>El mismo codigo, los mismos sobres</b> ({@code run.cmd draftseedcheck}). Ver
 * {@link DraftSeed}.
 *
 * <p>De cada producto (una expansion, una mezcla, un bloque, todas las cartas,
 * cubos con opciones) se draftea entero con el codigo y se compara la
 * <b>huella</b> — todos los sobres que pasan por tus manos y los mazos de los
 * rivales, por nombre — aqui dos veces, en <b>otro proceso</b> y en otro mas con
 * <b>otro arte preferido</b>. Es lo que hace el amigo que pega el codigo.
 */
public final class DraftSeedCheck {

    private DraftSeedCheck() {
    }

    private static final String ART = "neo.draftseed.art";
    /** Lo que pone el codigo: para pasarselo al otro proceso, y a Android con {@code -Dneo.draftseed.codes}. */
    private static final long SEED = 0x1234567890L;

    private static final String CUBES = "neo.cubes.dir";
    private static final String LOOSE = "Cubo sin expansiones";

    private static int passed;
    private static int failed;

    /** Lo que se prueba, escrito como lo guarda una temporada. */
    private static List<String> specs() {
        final List<String> out = new ArrayList<>();
        out.add("set:DOM");
        // Doble primer pick, mesas de cuatro, conspiraciones y una de Commander.
        for (final String code : new String[] {"2X2", "CMR", "LEA"}) {
            if (FModel.getMagicDb().getEditions().get(code) != null) {
                out.add("set:" + code);
            }
        }
        out.add("mix:DOM,DOM,M19");
        // Como Commander: el sobre de comandantes sale de todo Magic y con su arte fijo.
        out.add(DraftSeason.commander("set:LEA"));
        out.add(DraftSeason.commander("mix:DOM,DOM,M19"));
        out.add(DraftSeason.commander(DraftSeason.SPEC_ALL));
        for (final forge.model.CardBlock b : PackMix.blocks()) {
            if ("Innistrad".equals(b.getName())) {
                out.add("mix:ISD,ISD,DKA;" + DraftSeason.encode(b.getName()));
            }
        }
        out.add(DraftSeason.SPEC_ALL);
        final List<CustomLimited> cubes = NeoDraft.cubes();
        final String[] wanted = {"Legendary Cube", "Adam Styborkski's Pauper Cube"};
        for (final CustomLimited c : cubes) {
            for (final String w : wanted) {
                if (w.equals(c.getName())) {
                    out.add(DraftSeason.specOfCube(w, CubeOptions.DEFAULT));
                }
            }
        }
        out.add(DraftSeason.specOfCube("Legendary Cube", new CubeOptions(true, 4, false)));
        // Sin la expansion escrita: su arte es el que prefiera el jugador, y con el
        // cambiaba el orden en que se barajaba (CubeProduct).
        out.add(DraftSeason.specOfCube(LOOSE, new CubeOptions(false, 4, false)));
        return out;
    }

    public static void run() {
        passed = 0;
        failed = 0;
        final File dir = new File(System.getProperty("java.io.tmpdir"), "neo-draftseed-suelto-" + System.nanoTime());
        dir.mkdirs();
        System.setProperty(CUBES, dir.getPath());
        try {
            write(new File(dir, "suelto.dck"), LOOSE, legendary(), 0, false);
            all();
        } finally {
            System.clearProperty(CUBES);
            wipe(dir);
        }
        System.out.println();
        System.out.println("  " + passed + " bien, " + failed + " mal");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void all() {
        final List<String> codes = new ArrayList<>();
        final List<String> here = new ArrayList<>();
        for (final String spec : specs()) {
            final NeoDraft first = DraftSeason.startDraft(spec, SEED);
            if (first == null || first.code() == null) {
                check(false, spec + ": no se ha abierto o no lleva codigo");
                continue;
            }
            final String code = first.code();
            final String a = play(first, 0);
            final String b = fromCode(code, 0);
            check(a.equals(b), "el codigo repite el draft entero y los mazos de los rivales: " + code);
            if (!a.equals(b)) {
                difference(a, b);
            }
            codes.add(code);
            here.add(a);
        }
        writing(codes);
        otherPicks(codes.get(0), here.get(0));
        random(codes.get(0));
        refused(codes);
        moreCubes(codes);
        saved();

        // Los dos a la vez: cada uno carga el juego entero.
        final java.util.concurrent.CompletableFuture<List<String>> old =
                java.util.concurrent.CompletableFuture.supplyAsync(() -> child(codes, "viejo"));
        final List<List<String>> children = List.of(child(codes, ""), old.join());
        check(children.get(0).size() == here.size() + 1 && children.get(1).size() == here.size() + 1
                        && children.get(0).get(here.size()).equals(art() + "\n")
                        && !children.get(1).get(here.size()).equals(art() + "\n"),
                "los dos procesos contestan a todo, y el del otro arte de verdad ve otras impresiones");
        final String[] names = {"otro proceso", "otro proceso con otro arte preferido"};
        for (int k = 0; k < children.size(); k++) {
            final List<String> there = children.get(k);
            for (int i = 0; i < here.size(); i++) {
                final String t = i < there.size() ? there.get(i) : "(nada)";
                if (k == 1 && codes.get(i).contains("Q.suelto")) {
                    // Con otro arte la carta es de otra expansion, y la IA la puntua por la suya:
                    // algun rival coge otra. Los sobres que abres tu, los mismos.
                    check(opened(here.get(i)).size() > 1 && opened(here.get(i)).equals(opened(t)),
                            names[k] + ", los mismos sobres que abres: " + codes.get(i));
                    continue;
                }
                check(here.get(i).equals(t), names[k] + ", los mismos sobres y rivales: " + codes.get(i));
                if (!here.get(i).equals(t)) {
                    difference(here.get(i), t);
                }
            }
        }
    }

    /** El segundo proceso: la huella de cada codigo de {@code -Dneo.draftseed.codes}, separados por espacios. */
    public static void print() {
        final String art = System.getProperty(ART, "");
        if (!art.isEmpty()) {
            FModel.getMagicDb().setCardArtPreference(false, false);
            forge.neo.card.UniquePrints.rebuild();
        }
        for (final String code : System.getProperty("neo.draftseed.codes", "").trim().split("[ ,]+")) {
            System.out.println("FP|" + fromCode(code, 0).replace("\n", "\nFP|"));
            System.out.println("FP-END");
        }
        System.out.println("FP|" + art());
        System.out.println("FP-END");
    }

    /** Las impresiones con las que sale el cubo sin expansiones: para saber que el otro arte cambia algo. */
    private static String art() {
        int h = 0;
        for (final CustomLimited c : NeoDraft.cubes()) {
            if (LOOSE.equals(c.getName())) {
                for (final Map.Entry<PaperCard, Integer> e : c.getCardPool()) {
                    h += (e.getKey().getName() + e.getKey().getEdition()).hashCode();
                }
            }
        }
        return "arte " + h;
    }

    /** Lo que ve quien pega ese codigo cogiendo siempre la misma posicion. Tambien lo usa Android. */
    public static String fromCode(final String code, final int how) {
        if ("comandantes".equals(code)) {
            // Los de todo Magic, para comparar el PC con el movil.
            final StringBuilder all = new StringBuilder();
            CommanderPacks.anywhere().forEach(c -> all.append(c.getName()).append(" @").append(c.getEdition()).append('\n'));
            return all.toString();
        }
        if (code.startsWith("dia:")) {
            // El draft de ese dia (DailyDraft), para compararlo tambien con el movil.
            final java.time.LocalDate day = java.time.LocalDate.ofEpochDay(Long.parseLong(code.substring(4)));
            final NeoDraft daily = DailyDraft.start(day);
            if (daily == null) {
                return "no se abre";
            }
            final StringBuilder who = new StringBuilder("rivales");
            for (final DraftSeats.Seat s : daily.seats()) {
                who.append(' ').append(s.name);
            }
            return daily.code() + "\n" + who + "\n" + play(daily, how);
        }
        final DraftSeed.Parsed p = DraftSeed.parse(code);
        if (!p.ok()) {
            return "no se lee: " + p.error;
        }
        final DraftSeed.Started s = p.recipe.start();
        return s.draft == null ? "no se abre: " + java.util.Arrays.toString(s.problem) : play(s.draft, how);
    }

    /** Todos los sobres, linea a linea, y los mazos de los rivales. Se coge la primera por nombre, o la ultima. */
    private static String play(final NeoDraft d, final int how) {
        final StringBuilder sb = new StringBuilder();
        while (!d.isDone()) {
            final List<PaperCard> cards = new ArrayList<>(d.currentCards());
            cards.sort(java.util.Comparator.comparing(PaperCard::getName));
            sb.append(d.round()).append('.').append(d.pickNumber()).append(' ');
            for (final PaperCard c : cards) {
                sb.append(c.getName()).append(';');
            }
            sb.append('\n');
            d.pick(cards.get(how == 0 ? 0 : cards.size() - 1));
        }
        return sb.append(rivals(d)).toString();
    }

    private static String rivals(final NeoDraft d) {
        final StringBuilder sb = new StringBuilder();
        int n = 0;
        for (final Deck deck : d.toGroup("prueba").getAiDecks()) {
            final List<String> names = new ArrayList<>();
            for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
                names.add(e.getKey().getName() + "x" + e.getValue());
            }
            Collections.sort(names);
            sb.append("rival ").append(++n).append(' ').append(String.join(";", names)).append('\n');
        }
        return sb.toString();
    }

    private static void writing(final List<String> codes) {
        for (final String code : codes) {
            final DraftSeed.Parsed p = DraftSeed.parse(code);
            final DraftSeed.Parsed messy = DraftSeed.parse("  " + code.toLowerCase(java.util.Locale.ROOT)
                    .replace("-v", "\n-v") + " ");
            check(p.ok() && p.recipe.problem() == null && messy.ok() && p.recipe.spec.equals(messy.recipe.spec)
                    && p.recipe.seed == messy.recipe.seed, "se lee, tambien en minusculas y partido en dos lineas: "
                    + (p.ok() ? p.recipe.spec + " «" + p.recipe.productName() + "»" : p.error));
        }
    }

    /** Eligiendo otras cartas, los sobres que abres TU son los mismos. */
    private static void otherPicks(final String code, final String base) {
        final String other = fromCode(code, 1);
        final List<String> a = opened(base);
        check(a.size() == 3 && a.equals(opened(other)) && !base.equals(other),
                "eligiendo otras cartas, los tres sobres que abres tu no cambian y los demas si");
        final DraftSeed.Parsed p = DraftSeed.parse(code);
        check(!opened(play(DraftSeason.startDraft(p.recipe.spec, SEED + 1), 0)).equals(a), "otra semilla, otros sobres");
        check(!DraftSeason.startDraft(p.recipe.spec).code().equals(DraftSeason.startDraft(p.recipe.spec).code()),
                "empezar uno nuevo da cada vez un codigo distinto");
    }

    private static List<String> opened(final String print) {
        final List<String> out = new ArrayList<>();
        for (final String line : print.split("\n")) {
            if (line.matches("\\d\\.1 .*")) {
                out.add(line);
            }
        }
        return out;
    }

    /** El azar del hilo vuelve a ser el que era: lo heredan los hilos que nazcan, y con ellos una partida. */
    private static void random(final String code) {
        final NeoDraft d = DraftSeed.parse(code).recipe.start().draft;
        d.pick(d.currentCards().get(0));
        final int a = MyRandom.getRandom().nextInt();
        final NeoDraft e = DraftSeed.parse(code).recipe.start().draft;
        e.pick(e.currentCards().get(0));
        check(a != MyRandom.getRandom().nextInt(), "despues de draftear con semilla, el azar no se queda sembrado");
        final String once = rivals(d);
        check(once.equals(rivals(d)), "guardar dos veces (Aceptar y Cancelar) da los mismos mazos");
    }

    private static void refused(final List<String> codes) {
        final String v = "V" + AscentSeed.currentVersion();
        final String good = codes.get(0);
        expect("STD-A0-" + v + "-G6D4-557P", "draft.seed.err.ascent", "uno de Ascenso");
        expect("hola", "draft.seed.err.bad", "cualquier cosa");
        expect("", "ascent.seed.err.empty", "nada");
        expect(good.substring(0, good.length() - 5), "ascent.seed.err.noSeed", "sin la mitad de la semilla");
        expect(good.replace(v, "V0.0.1"), "draft.seed.err.version", "de otra version");
        expect(good.replace("S.DOM", "S.NOEXISTE"), "draft.seed.err.set", "una expansion que no hay");
        expect("DRF-C.ZZZZ-H.1-" + v + "-G6D4-557P", "draft.seed.err.cube", "un cubo que no hay");
        expect("DRF-Q.mi~cubo-H.1-" + v + "-G6D4-557P", "draft.seed.err.cobra", "un cubo de CubeCobra sin importar");
        expect(good.replaceAll("H\\.[^-]+", "H.1"), "draft.seed.err.otherCards", "otras cartas en los sobres");
        for (final String c : codes) {
            if (c.contains("-C.")) {
                expect(c.replaceAll("H\\.[^-]+", "H.1"), "draft.seed.err.otherCube", "otra lista del mismo cubo");
                break;
            }
        }
    }

    private static void expect(final String code, final String key, final String what) {
        final DraftSeed.Parsed p = DraftSeed.parse(code);
        final Object[] problem = p.ok() ? p.recipe.start().problem : new Object[] {p.error};
        check(problem != null && key.equals(problem[0]), "se rechaza " + what + ": "
                + (problem == null ? "NO se rechaza" : problem[0] + " «" + text(problem) + "»"));
    }

    private static String text(final Object[] problem) {
        return forge.neo.NeoText.get((String) problem[0],
                java.util.Arrays.copyOfRange(problem, 1, problem.length));
    }

    /**
     * Con mas cubos importados que el amigo, los mismos sobres (cada cubo que se
     * lee gasta azar: hay que sembrar despues). Y uno de CubeCobra se reconoce
     * por su id aunque se llame de otra manera, y se rechaza si su lista cambia.
     */
    private static void moreCubes(final List<String> codes) {
        final File dir = new File(System.getProperty("java.io.tmpdir"), "neo-draftseed-" + System.nanoTime());
        dir.mkdirs();
        final String before = System.getProperty(CUBES);
        System.setProperty(CUBES, dir.getPath());
        try {
            String cube = null;
            String base = null;
            for (final String c : codes) {
                if (cube == null && c.contains("-C.")) {
                    cube = c;
                    base = fromCode(c, 0);
                }
            }
            final CustomLimited source = legendary();
            write(new File(dir, "mi-cubo_1.dck"), "Mi cubo", source, 0, true);
            check(cube != null && base.equals(fromCode(cube, 0)), "con un cubo mas importado, el mismo codigo da lo mismo");
            final NeoDraft mine = NeoDraft.startCube("Mi cubo", CubeOptions.DEFAULT, SEED);
            final String code = mine.code();
            final String a = play(mine, 0);
            write(new File(dir, "mi-cubo_1.dck"), "Otro nombre", source, 0, true);
            check(code.contains("Q.mi~cubo_1") && a.equals(fromCode(code, 0)),
                    "un cubo de CubeCobra viaja por su id, se llame como se llame: " + code);
            write(new File(dir, "mi-cubo_1.dck"), "Mi cubo", source, 1, true);
            expect(code, "draft.seed.err.otherCube", "el mismo cubo con una carta menos");
        } finally {
            System.setProperty(CUBES, before);
            wipe(dir);
        }
    }

    private static CustomLimited legendary() {
        return NeoDraft.cubes().stream()
                .filter(c -> "Legendary Cube".equals(c.getName())).findFirst().orElseThrow();
    }

    private static void wipe(final File dir) {
        final File[] files = dir.listFiles();
        for (final File f : files == null ? new File[0] : files) {
            f.delete();
        }
        dir.delete();
    }

    private static void write(final File f, final String name, final CustomLimited cube, final int skip,
                              final boolean withEdition) {
        final List<String> lines = new ArrayList<>(List.of("[metadata]", "Name=" + name, "[Main]"));
        int n = 0;
        for (final Map.Entry<PaperCard, Integer> e : cube.getCardPool()) {
            if (n++ >= skip) {
                lines.add(e.getValue() + " " + e.getKey().getName()
                        + (withEdition ? "|" + e.getKey().getEdition() : ""));
            }
        }
        forge.util.FileUtil.writeFile(f, lines);
    }

    /** Se guarda con el evento, se borra con el, y cada draft de una temporada lleva el suyo. */
    private static void saved() {
        final String name = "Prueba de semilla " + System.nanoTime();
        final NeoDraft d = DraftSeason.startDraft("set:DOM");
        while (!d.isDone()) {
            d.pick(d.currentCards().get(0));
        }
        d.save(name);
        final DraftRun run = DraftRun.of(name);
        check(d.code() != null && d.code().equals(run.code()), "el codigo se guarda con el draft: " + run.code());
        run.discard();
        check(DraftRun.of(name).code() == null, "y se borra con el");
        final CardEdition dom = FModel.getMagicDb().getEditions().get("DOM");
        final BoosterDraft quest = BoosterDraft.createDraft(LimitedPoolType.Block, NeoDraft.blockFor(dom),
                new String[] {"DOM", "DOM", "DOM"});
        check(NeoDraft.of(quest, "Quest").code() == null, "un torneo de la Quest no lleva codigo");
    }

    private static List<String> child(final List<String> codes, final String art) {
        final List<String> out = new ArrayList<>();
        try {
            final List<String> cmd = new ArrayList<>();
            cmd.add(System.getProperty("java.home") + File.separator + "bin" + File.separator + "java");
            cmd.addAll(java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments());
            cmd.add("-D" + ART + "=" + art);
            cmd.add("-D" + CUBES + "=" + System.getProperty(CUBES));
            cmd.add("-Dneo.draftseed.codes=" + String.join(",", codes));
            cmd.add("-cp");
            cmd.add(System.getProperty("java.class.path"));
            cmd.add("forge.neo.NeoMain");
            cmd.add("draftseedprint");
            final Process proc = new ProcessBuilder(cmd).directory(new File(System.getProperty("user.dir")))
                    .redirectErrorStream(true).start();
            StringBuilder current = new StringBuilder();
            try (BufferedReader in = new BufferedReader(
                    new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    if (line.startsWith("FP|")) {
                        if (line.length() > 3) {
                            current.append(line.substring(3)).append('\n');
                        }
                    } else if ("FP-END".equals(line)) {
                        out.add(current.toString());
                        current = new StringBuilder();
                    }
                }
            }
            proc.waitFor();
        } catch (final Exception e) {
            System.out.println("  no se ha podido lanzar el otro proceso: " + e);
        }
        return out;
    }

    private static void difference(final String a, final String b) {
        final String[] la = a.split("\n");
        final String[] lb = b.split("\n");
        for (int i = 0; i < Math.max(la.length, lb.length); i++) {
            final String x = i < la.length ? la[i] : "(nada)";
            final String y = i < lb.length ? lb[i] : "(nada)";
            if (!x.equals(y)) {
                System.out.println("       una:  " + x.substring(0, Math.min(220, x.length())));
                System.out.println("       otra: " + y.substring(0, Math.min(220, y.length())));
                return;
            }
        }
    }

    private static void check(final boolean ok, final String what) {
        System.out.println((ok ? "  [OK ] " : "  [MAL] ") + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }
}
