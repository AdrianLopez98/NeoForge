package forge.neo.draft;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import forge.deck.Deck;
import forge.deck.DeckGroup;
import forge.deck.DeckSection;
import forge.gamemodes.limited.CustomLimited;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.deck.DeckEditor;

/**
 * {@code cubecheck}: las opciones de un cubo ({@link CubeOptions}) sin ventana
 * (Discord, 29-11-2026): mesas de 2 a 8, y sin basicas gratis.
 *
 * <p>Lo importante de lo segundo no es que no reviente sino que <b>los rivales
 * puedan jugar</b>: un mazo de 40 sin tierras de sus colores "funciona" y no
 * lanza una carta. Se mide mazo a mazo y, al final, jugando.
 *
 * <p>{@code -Dneo.cubecheck.games=N} cuantas partidas (3 de fabrica).
 * {@code -Dneo.cubecheck.stats=N}: en vez de lo demas, N drafts sin basicas y
 * cuantos rivales salen flojos, para afinar {@link NoBasicsDeck}.
 */
public final class CubeOptionsCheck {

    private static final String NAME = "neo-cubecheck";
    private static int bad;

    private CubeOptionsCheck() {
    }

    private static void check(final boolean ok, final String what) {
        System.out.println((ok ? "  OK - " : "  FALLO - ") + what);
        if (!ok) {
            bad++;
        }
    }

    public static void run() {
        bad = 0;
        final File dir;
        try {
            dir = java.nio.file.Files.createTempDirectory("neo-cubecheck").toFile();
        } catch (final java.io.IOException e) {
            System.out.println("  FALLO - sin carpeta temporal: " + e);
            return;
        }
        final String before = System.getProperty("neo.cubes.dir");
        System.setProperty("neo.cubes.dir", dir.getPath());
        try {
            final int stats = Integer.getInteger("neo.cubecheck.stats", 0);
            if (stats > 0) {
                stats(stats);
                return;
            }
            checkFlags();
            checkPlayers();
            checkNoBasics();
        } finally {
            if (before == null) {
                System.clearProperty("neo.cubes.dir");
            } else {
                System.setProperty("neo.cubes.dir", before);
            }
            final File[] files = dir.listFiles();
            for (final File f : files == null ? new File[0] : files) {
                f.delete();
            }
            dir.delete();
            forget();
        }
        System.out.println(bad == 0 ? "  TODO BIEN" : "  FALLO: " + bad + " cosas mal");
    }

    private static void forget() {
        if (FModel.getDecks().getDraft().contains(NAME)) {
            DraftRun.of(NAME).discard();
        }
    }

    /** Lo que guarda una temporada, y que las de antes se sigan leyendo. */
    private static void checkFlags() {
        final CubeOptions old = CubeOptions.fromFlags("0");
        final CubeOptions oldCmd = CubeOptions.fromFlags("1");
        final CubeOptions two = CubeOptions.fromFlags(new CubeOptions(false, 2, true).flags());
        check(!old.commander && old.players == 0 && !old.noBasics && oldCmd.commander && "0".equals(old.flags())
                        && "1".equals(oldCmd.flags()) && two.players == 2 && two.noBasics && !two.commander
                        && !new CubeOptions(true, 4, true).noBasics,
                "las opciones se guardan con la temporada y las de antes se leen igual");
        final NeoDraft d = DraftSeason.startDraft(DraftSeason.specOfCube("Legacy prueba", two));
        check(d == null, "una temporada de un cubo que ya no esta no abre nada");
    }

    private static CustomLimited cube(final String name) {
        for (final CustomLimited c : NeoDraft.cubes()) {
            if (c.getName().equals(name)) {
                return c;
            }
        }
        return null;
    }

    /** Guarda un cubo como si viniera de CubeCobra. */
    private static String saveCube(final String id, final String name, final List<PaperCard> cards) {
        final StringBuilder dck = new StringBuilder("[metadata]\nName=" + name + "\n[Main]\n");
        for (final PaperCard c : cards) {
            dck.append("1 ").append(c.getName()).append('\n');
        }
        try {
            return CubeCobra.save(id, dck.toString().getBytes(StandardCharsets.UTF_8));
        } catch (final CubeCobra.ImportException e) {
            check(false, "guardar el cubo de prueba: " + e);
            return null;
        }
    }

    private static List<PaperCard> cardsOf(final String cubeName) {
        return new ArrayList<>(cube(cubeName).getCardPool().toFlatList());
    }

    /** Draftea entero, cogiendo siempre la primera o, sin basicas, algo razonable. */
    private static DeckGroup draft(final NeoDraft draft, final boolean lands) {
        int guard = 0;
        while (!draft.isDone() && guard++ < 400) {
            final List<PaperCard> pack = draft.currentCards();
            PaperCard pick = pack.get(0);
            if (lands && draft.picked().size() % 5 < 2) {
                for (final PaperCard c : pack) {
                    if (NoBasicsDeck.isLand(c)) {
                        pick = c;
                        break;
                    }
                }
            }
            draft.pick(pick);
        }
        final PickedPool pool = new PickedPool();
        pool.planInto(draft, draft.picked());
        forget();
        final DeckGroup saved = draft.save(NAME);
        // La lista decia una expansion cualquiera del cubo (Discord, 22-12-2026).
        check(draft.productName().equals(DraftRun.of(NAME).product()) && !draft.productName().isBlank(),
                "el evento sabe que era el cubo " + DraftRun.of(NAME).product());
        return saved;
    }

    private static int total(final Deck deck) {
        int n = deck.getMain().countAll();
        for (final DeckSection s : new DeckSection[] {DeckSection.Sideboard, DeckSection.Conspiracy}) {
            n += deck.has(s) ? deck.get(s).countAll() : 0;
        }
        return n;
    }

    private static void checkPlayers() {
        final String twobert = "The Original Recipe Twobert";
        final CustomLimited t = cube(twobert);
        check(t != null && CubeOptions.defaultPlayers(t) == 4, "el Twobert es de cuatro de fabrica");

        // Un importado de 180 cartas: antes se abria para ocho y reventaba.
        final List<PaperCard> all = cardsOf("MTGO Legacy Cube");
        final String small = saveCube("zz-180", "Cubo de 180", all.subList(0, 180));
        final CustomLimited s = cube(small);
        check(CubeOptions.defaultPlayers(s) == 4 && CubeOptions.maxPlayers(s) == 4,
                "un importado de 180 cartas es de cuatro (" + CubeOptions.defaultPlayers(s) + ")");
        final NeoDraft five = NeoDraft.startCube(twobert, new CubeOptions(false, 2, false));
        check(five != null && five.packs() == 5 && draft(five, false).getHumanDeck() != null && five.round() == 5,
                "y reparte cinco sobres, que es lo que dice la pantalla");
        check(CubeOptions.defaultPlayers(cube("MTGO Legacy Cube")) == 8, "un cubo grande sigue siendo de ocho");

        for (final int players : new int[] {0, 2, 3, 4, 8}) {
            final NeoDraft d = NeoDraft.startCube(small, new CubeOptions(false, players, false));
            if (d == null) {
                check(false, "mesa de " + players + ": no arranca");
                continue;
            }
            final int seats = d.seats().size();
            final DeckGroup g = draft(d, false);
            final int expected = players == 0 || players > 4 ? 4 : players;
            final int mine = total(g.getHumanDeck());
            check(g.getAiDecks().size() == expected - 1 && seats == expected - 1 && mine == 45,
                    "pedida de " + players + ": " + g.getAiDecks().size() + " rivales con asiento y " + mine
                            + " cartas tuyas");
            final DraftRun run = DraftRun.of(NAME);
            int games = 0;
            while (!run.isOver() && games < 20) {
                if (run.nextOpponents().size() != 1 || DraftSeats.neighborsLine(seats).isEmpty()) {
                    break;
                }
                run.record(true);
                games++;
            }
            check(games == expected - 1 && run.isCompleted(), "  la tanda son " + games + " partidas y se completa");
            for (int i = 0; i < seats; i++) {
                DraftSeats.whereSits(i, seats);
            }
        }
        // Y un Commander Draft de cuatro.
        final NeoDraft cmd = NeoDraft.startCube("Legendary Cube", new CubeOptions(true, 4, false));
        final DeckGroup cg = cmd == null ? null : draft(cmd, false);
        check(cg != null && cg.getAiDecks().size() == 3 && CommanderDraft.is(cg.getHumanDeck())
                && !NoBasicsDeck.is(cg.getHumanDeck()), "un Commander Draft de cuatro tambien");
    }

    // ------------------------------------------------------------------
    //  Sin basicas gratis
    // ------------------------------------------------------------------

    /** Un cubo desierto: 360 cartas, {@code landShare} de ellas tierras de colores, con {@code basics} basicas. */
    private static List<PaperCard> desert(final double landShare, final int basics) {
        final List<PaperCard> spells = new ArrayList<>();
        for (final PaperCard c : cardsOf("MTGO Legacy Cube")) {
            if (!NoBasicsDeck.isLand(c)) {
                spells.add(c);
            }
        }
        java.util.Collections.shuffle(spells, new java.util.Random(7));
        final Set<String> seen = new HashSet<>();
        final List<PaperCard> lands = new ArrayList<>();
        for (final PaperCard c : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            if (NoBasicsDeck.isLand(c) && !c.getRules().getType().isBasicLand()
                    && Integer.bitCount(NoBasicsDeck.produces(c)) == 2 && seen.add(c.getName())) {
                lands.add(c);
            }
        }
        java.util.Collections.shuffle(lands, new java.util.Random(7));
        final int count = (int) Math.round(360 * landShare);
        final List<PaperCard> out = new ArrayList<>(lands.subList(0, count - basics));
        for (int i = 0; i < basics; i++) {
            out.add(FModel.getMagicDb().getCommonCards().getCard(forge.card.MagicColor.Constant.BASIC_LANDS.get(i % 5)));
        }
        out.addAll(spells.subList(0, 360 - out.size()));
        return out;
    }

    private static void stats(final int drafts) {
        for (final double share : new double[] {0.45, 0.40, 0.33}) {
            final String name = saveCube("zz-desierto", "Cubo desierto", desert(share, 40));
            final Map<PaperCard, Integer> cube = count(cube(name).getCardPool());
            int poor = 0;
            int decks = 0;
            int unpaid = 0;
            for (int i = 0; i < drafts; i++) {
                final DeckGroup g = draft(NeoDraft.startCube(name, new CubeOptions(false, 8, true)), true);
                for (final Deck deck : g.getAiDecks()) {
                    final int off = unpaid(deck);
                    decks++;
                    unpaid += off;
                    poor += off > 3 || landsIn(deck) < 14 ? 1 : 0;
                }
            }
            System.out.printf(Locale.ROOT, "  ESTADISTICA %.0f%% tierras: %d mazos, %d flojos, %.2f cartas impagables por mazo%n",
                    share * 100, decks, poor, unpaid / (double) decks);
        }
    }

    private static int landsIn(final Deck deck) {
        int n = 0;
        for (final PaperCard c : deck.getMain().toFlatList()) {
            n += NoBasicsDeck.isLand(c) ? 1 : 0;
        }
        return n;
    }

    /** Cuantas fuentes hay de cada color. */
    private static int[] sourcesOf(final Deck deck) {
        final int[] sources = new int[5];
        for (final PaperCard c : deck.getMain().toFlatList()) {
            final int p = NoBasicsDeck.isLand(c) ? NoBasicsDeck.produces(c) : 0;
            for (int k = 0; k < 5; k++) {
                sources[k] += p >> k & 1;
            }
        }
        return sources;
    }

    /** Cuantas cartas piden un color con menos de cinco fuentes. Una hibrida se paga con cualquiera. */
    private static int unpaid(final Deck deck) {
        final int[] sources = sourcesOf(deck);
        int n = 0;
        for (final PaperCard c : deck.getMain().toFlatList()) {
            if (NoBasicsDeck.isLand(c)) {
                continue;
            }
            boolean ok = true;
            for (final forge.card.mana.ManaCostShard s : c.getRules().getManaCost()) {
                final int m = s.getColorMask() & 31;
                boolean any = m == 0;
                for (int k = 0; k < 5; k++) {
                    any |= (m >> k & 1) != 0 && sources[k] >= 5;
                }
                ok &= any;
            }
            n += ok ? 0 : 1;
        }
        return n;
    }

    private static void checkNoBasics() {
        final String name = saveCube("zz-desierto", "Cubo desierto", desert(0.40, 40));
        final CustomLimited c = cube(name);
        check(c != null && c.getCardPool().countAll() == 360 && CubeOptions.landPercent(c) == 40,
                "el cubo conserva las basicas repetidas (" + (c == null ? 0 : c.getCardPool().countAll()) + " cartas, "
                        + CubeOptions.landPercent(c) + "% tierras)");
        for (final int players : new int[] {8, 4, 2}) {
            final NeoDraft d = NeoDraft.startCube(name, new CubeOptions(false, players, true));
            if (d == null) {
                check(false, "sin basicas, mesa de " + players + ": no arranca");
                continue;
            }
            final DeckGroup g = draft(d, true);
            final Map<PaperCard, Integer> cube = count(c.getCardPool());
            rivals(g, cube, players);
            if (players == 8) {
                editor();
                play();
            }
        }
        // Con pocas tierras no hay milagros, pero no puede reventar ni regalar basicas.
        final String dry = saveCube("zz-seco", "Cubo seco", desert(0.10, 0));
        final NeoDraft d = NeoDraft.startCube(dry, new CubeOptions(false, 0, true));
        final DeckGroup g = d == null ? null : draft(d, true);
        boolean sane = g != null;
        for (final Deck deck : g == null ? List.<Deck>of() : g.getAiDecks()) {
            sane &= deck.getMain().countAll() == 40 && basics(deck) == 0;
        }
        check(sane, "con un cubo de un 10% de tierras los rivales llevan 40 cartas y ninguna basica regalada");
    }

    private static Map<PaperCard, Integer> count(final Iterable<Map.Entry<PaperCard, Integer>> pool) {
        final Map<PaperCard, Integer> out = new HashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : pool) {
            out.merge(e.getKey(), e.getValue(), Integer::sum);
        }
        return out;
    }

    private static int basics(final Deck deck) {
        int n = 0;
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            n += DeckEditor.isFreeBasic(e.getKey()) ? e.getValue() : 0;
        }
        return n;
    }

    /** Cada mazo rival: 40 cartas, todas del cubo, y con tierras para lanzarlas. */
    private static void rivals(final DeckGroup g, final Map<PaperCard, Integer> cube, final int players) {
        int i = 0;
        int poor = 0;
        int off = 0;
        for (final Deck deck : g.getAiDecks()) {
            i++;
            final int lands = landsIn(deck);
            final int[] sources = sourcesOf(deck);
            final int spells = deck.getMain().countAll() - lands;
            final int payable = spells - unpaid(deck);
            boolean fromCube = true;
            for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
                fromCube &= cube.getOrDefault(e.getKey(), 0) >= e.getValue();
            }
            // Se roban 45 cartas para un mazo de 40: casi todo se juega, y alguna
            // no se paga nunca (a ti te pasa igual). Lo que no vale es un mazo
            // sin tierras o con media mano muerta.
            final boolean good = lands >= 13 && payable >= 12;
            poor += good ? 0 : 1;
            off += spells - payable;
            System.out.printf(Locale.ROOT, "    rival %d: %d cartas, %d tierras, fuentes %s, %d de %d se pagan%s%n",
                    i, deck.getMain().countAll(), lands, java.util.Arrays.toString(sources), payable, spells,
                    good ? "" : "   <- flojo");
            if (deck.getMain().countAll() != 40 || total(deck) != 45 || !fromCube) {
                check(false, "rival " + i + ": mazo o pool que no cuadra (" + deck.getMain().countAll() + "/"
                        + total(deck) + ")");
            }
        }
        check(poor == 0 && (players < 8 || off <= 5 * i), "mesa de " + players
                + " sin basicas: todos los rivales pueden jugar su mazo (" + off + " cartas impagables entre "
                + i + " mazos)");
    }

    /** El editor: no ofrece basicas, las tuyas salen y vuelven al pool, y "Montar solo" no las regala. */
    private static void editor() {
        final DraftRun run = DraftRun.of(NAME);
        final Deck deck = run.getDeck();
        check(NoBasicsDeck.is(deck), "el evento lleva la marca");
        final DraftDeckContext context = new DraftDeckContext(run);
        final DeckEditor editor = DeckEditor.copyOf(context, deck);
        boolean free = false;
        PaperCard forest = null;
        for (final PaperCard c : context.pool()) {
            free |= context.owned(c) == Integer.MAX_VALUE;
            if (DeckEditor.isFreeBasic(c)) {
                forest = c;
            }
        }
        check(!free, "el editor no ofrece ninguna carta sin limite");
        final int before = total(editor.getDeck());
        if (forest != null) {
            final int owned = context.owned(forest);
            editor.add(forest, 60);
            final int in = editor.getDeck().getMain().count(forest);
            editor.remove(forest, 60);
            check(in <= owned && editor.getDeck().getMain().count(forest) == 0 && total(editor.getDeck()) == before,
                    "una basica drafteada sale del pool y vuelve (" + in + " de " + owned + ")");
        } else {
            System.out.println("    (no ha salido ninguna basica en tu pool)");
        }
        editor.autoBuildFromPool();
        editor.save();
        final Deck saved = DraftRun.of(NAME).getDeck();
        final Map<PaperCard, Integer> mine = count(saved.getMain());
        check(saved.getMain().countAll() == 40 && total(saved) == before && NoBasicsDeck.is(saved),
                "Montar solo: 40 cartas, " + total(saved) + " en total y la marca sigue (" + mine.size() + " distintas)");
        check(context.conformanceProblem(saved) == null, "y el mazo es legal");
    }

    private static void play() {
        final DraftRun run = DraftRun.of(NAME);
        final int games = Integer.getInteger("neo.cubecheck.games", 3);
        int done = 0;
        for (int i = 0; i < games; i++) {
            final List<Deck> rivals = run.opponents();
            try {
                final forge.neo.match.NeoGame.Result r = forge.neo.match.NeoGame.play(run.getDeck(), 1,
                        forge.neo.match.NeoMatchUI.Mode.AUTO_PLAY, 240, false, null, null, true,
                        forge.neo.match.NeoFormat.DRAFT, List.of(rivals.get(i % rivals.size())), 1);
                done += r != null && r.completed && r.turns > 0 ? 1 : 0;
                System.out.println("    partida " + (i + 1) + ": " + (r == null ? "REVENTADA"
                        : r.turns + " turnos, gana " + r.winner));
            } catch (final Exception e) {
                System.out.println("    partida " + (i + 1) + ": " + e);
            }
        }
        check(done == games, "las partidas se juegan (" + done + " de " + games + ")");
    }
}
