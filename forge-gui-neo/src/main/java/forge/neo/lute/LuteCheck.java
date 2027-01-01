package forge.neo.lute;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import forge.deck.Deck;
import forge.item.PaperCard;
import forge.neo.ascent.AscentPool;
import forge.neo.league.LeagueMatch;

/**
 * <b>L.U.T.E., sin ventana</b>: un torneo entero de cada estilo y de cada cuadro, con sus
 * botines, sus apuestas y sus cambios, cerrandolo y abriendolo a cada ronda. Lo que tiene
 * cada uno tiene que salir igual del disco, y en las apuestas no puede aparecer ni
 * desaparecer una carta.
 *
 * <p>{@code run.cmd lutecheck}. Con {@code -Dneo.lute.measure=N} juega N partidas de verdad
 * entre rivales, para {@link LuteQuickResult}.
 */
public final class LuteCheck {

    private static int passed;
    private static int failed;

    private LuteCheck() {
    }

    private static void check(final boolean ok, final String what) {
        System.out.println("  " + (ok ? "[OK ] " : "[MAL] ") + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }

    public static void run() {
        if (Integer.getInteger("neo.lute.measure") != null) {
            measure(Integer.getInteger("neo.lute.measure"));
            return;
        }
        Path root = null;
        try {
            root = Files.createTempDirectory("lutecheck-");
            final LuteEvents home = new LuteEvents(root);
            codes();
            for (final LuteSetup.Style s : LuteSetup.Style.values()) {
                if (!only(s.name())) {
                    continue;
                }
                event(home, s, s.ordinal() + 11);
            }
            if (only("formats") || System.getProperty("neo.lute.only", "").contains("-")) {
                formats(home);
            }
            if (only("series")) {
                series(home);
            }
            few(home);
            for (final LuteEvents.Saved s : home.all()) {
                home.delete(s.id());
            }
            try (var left = Files.list(root.resolve("events"))) {
                check(left.findAny().isEmpty(), "borrarlos todos no deja nada en el disco");
            }
        } catch (final Exception e) {
            e.printStackTrace();
            check(false, "ha reventado: " + e);
        } finally {
            forge.util.FileUtil.deleteDirectory(root == null ? null : root.toFile());
        }
        System.out.println();
        System.out.println("  " + passed + " bien, " + failed + " mal");
    }

    private static void codes() {
        int same = 0;
        int all = 0;
        for (final LuteSetup.Style s : LuteSetup.Style.values()) {
            for (final int n : LuteSetup.PLAYERS) {
                for (final LuteSetup.Format f : LuteSetup.Format.values()) {
                    final LuteSetup a = new LuteSetup();
                    a.style(s);
                    a.format(f);
                    a.players(n);
                    a.packs(3 + n % 7);
                    a.pool(n == 8 ? AscentPool.sets(List.of("DOM", "WAR")) : AscentPool.ALL);
                    a.rivals(LuteSetup.Rivals.HARD);
                    final LuteSetup b = LuteSetup.parse(" " + a.code() + "\n");
                    all++;
                    same += b != null && b.code().equals(a.code()) && b.tournament().equals(a.tournament()) ? 1 : 0;
                }
            }
        }
        check(same == all, same + " de " + all + " codigos dan el mismo torneo");
        check(LuteSetup.parse("LUTE1~NADA") == null && LuteSetup.parse(null) == null && LuteSetup.parse("") == null
                && LuteSetup.parse(new LuteSetup().code().replace("~8~", "~7~")) == null, "un codigo roto no se admite");
    }

    private static LuteSetup setup(final LuteSetup.Style style, final int players, final LuteSetup.Format f,
            final String... sets) {
        final LuteSetup s = new LuteSetup();
        s.style(style);
        s.format(f);
        s.players(players);
        s.pool(sets.length == 0 ? AscentPool.ALL : AscentPool.sets(List.of(sets)));
        return s;
    }

    private static Map<PaperCard, Integer> owned(final LutePracticeSession s) {
        final Map<PaperCard, Integer> out = new HashMap<>();
        for (int i = 0; i < s.players().size(); i++) {
            for (final PaperCard p : s.owned(i)) {
                if (!p.getRules().getType().isBasicLand()) {
                    out.merge(p, 1, Integer::sum);
                }
            }
        }
        return out;
    }

    private static String print(final LutePracticeSession s) {
        final StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.players().size(); i++) {
            b.append(i).append(s.owned(i).stream().map(PaperCard::toString).sorted().toList()).append('\n');
        }
        return b.append(s.tournament().standings()).append(s.tournament().pending())
                .append(s.humanDeck().getMain().toFlatList().stream().map(PaperCard::toString).sorted().toList()).toString();
    }

    private static LuteEvent reopen(final LuteEvents home, final LuteEvent e) {
        return home.open(e.id());
    }

    /** Juega el torneo entero, ganando {@code wins} de cada cien, y mira que todo cuadra. */
    private static LuteEvent play(final LuteEvents home, final LuteEvent from, final String who, final Random rnd,
            final int wins) {
        LuteEvent e = from;
        final Map<PaperCard, Integer> start = owned(e.session());
        int rounds = 0;
        int anted = 0;
        int traded = 0;
        int broken = 0;
        int gained = 0;
        int lost = 0;
        long slowest = 0;
        while (e.step() != LuteEvent.Step.OVER && rounds < 200) {
            switch (e.step()) {
                case DECK -> {
                    if (!e.autoDeck() || !e.ready()) {
                        check(false, who + ": no se puede montar el mazo (" + e.session().deckProblem() + ")");
                        return e;
                    }
                }
                case ANTE -> {
                    final LutePick.Ante pick = new LutePick.Ante(e);
                    if (!pick(pick, rnd) || pick.confirm() == null) {
                        check(false, who + ": no se ha podido pagar la apuesta");
                        return e;
                    }
                    anted++;
                }
                case PLAY -> {
                    final boolean win = rnd.nextInt(100) < wins;
                    final int need = e.bestOfThree() ? 2 : 1;
                    final Deck theirs = e.session().players().get(LuteEvent.rivalIn(e.yours())).deck();
                    final LuteEvent.News n = rnd.nextInt(12) == 0 ? e.concede()
                            : e.finish(new LeagueMatch(win ? need : rnd.nextInt(need), win ? rnd.nextInt(need) : need),
                                    List.of(new Deck(e.deck()), new Deck(theirs)));
                    if (n == null) {
                        check(false, who + ": tu partido no se ha apuntado");
                        return e;
                    }
                }
                default -> {
                    final int before = e.tournament().round().number();
                    final long t = System.currentTimeMillis();
                    final LuteEvent.News n = e.closeRound();
                    slowest = Math.max(slowest, System.currentTimeMillis() - t);
                    for (final LuteRewardCards.Kind k : LuteRewardCards.Kind.values()) {
                        gained += n.gained(k).size();
                    }
                    lost += n.lost().size();
                    if (!e.tournament().finished() && e.tournament().round().number() == before) {
                        check(false, who + ": la ronda " + before + " no se cierra");
                        return e;
                    }
                    rounds++;
                    if (e.tradesLeft() > 0) {
                        traded += trade(e, rnd, who) ? 1 : 0;
                    }
                    final String was = print(e.session());
                    e = reopen(home, e);
                    final String now = print(e.session());
                    if (!was.equals(now)) {
                        broken++;
                        final String[] a = was.split("\\n");
                        final String[] b = now.split("\\n");
                        for (int i = 0; i < a.length && broken == 1; i++) {
                            if (!a[i].equals(b[i])) {
                                System.out.println("        antes  " + a[i]);
                                System.out.println("        ahora  " + b[i]);
                                break;
                            }
                        }
                    }
                }
            }
        }
        final int rows = e.tournament().standings().stream().mapToInt(s -> s.wins() - s.losses()).sum();
        check(e.step() == LuteEvent.Step.OVER && rows == 0 && !e.tournament().champions().isEmpty(),
                who + ": acaba en " + rounds + " rondas, quedas " + e.place() + " de " + e.session().players().size());
        check(broken == 0, who + ": abierto otra vez en cada ronda sale igual");
        System.out.println("        te llevas " + gained + ", entregas " + lost + ", eliges " + anted + " apuestas y haces "
                + traded + " cambios; la ronda mas lenta, " + slowest + " ms");
        if (e.style() == LuteSetup.Style.ANTE) {
            check(start.equals(owned(e.session())), who + ": ni aparece ni desaparece una carta");
        }
        if (e.session().sharedStock()) {
            check(e.session().sharedRemaining().values().stream().allMatch(n -> n >= 0), who + ": el monton no da lo que no tiene");
        }
        return e;
    }

    /** Un cambio tocando cartas al azar, como en la pantalla. Falso si no hay con que. */
    private static boolean trade(final LuteEvent e, final Random rnd, final String who) {
        final LutePick.Trade t = new LutePick.Trade(e);
        t.deal(LutePick.Deal.values()[rnd.nextInt(LutePick.Deal.values().length)]);
        t.colour(LutePick.COLOURS.get(rnd.nextInt(LutePick.COLOURS.size())));
        if (!pick(t, rnd)) {
            return false;
        }
        final int before = e.session().owned(LuteEvent.YOU).size();
        final List<PaperCard> got = t.confirm();
        if (got == null) {
            // Con las cartas que quedan puede no haber ninguna de ese color: entonces no cambia nada.
            check(e.session().owned(LuteEvent.YOU).size() == before, who + ": un cambio que no sale no toca nada");
            return false;
        }
        if (got.size() != t.gives() || e.session().owned(LuteEvent.YOU).size() != before - t.total() + t.gives()) {
            check(false, who + ": el cambio " + t.deal() + " da " + got.size());
        }
        return true;
    }

    /** Toca cartas hasta que basta, soltando alguna por el camino. Falso si no hay bastantes de una rareza. */
    private static boolean pick(final LutePick p, final Random rnd) {
        for (int i = 0; i < 400 && !p.complete(); i++) {
            final List<PaperCard> can = p.cards().stream().filter(p::can).toList();
            if (can.isEmpty()) {
                p.clear();
            } else {
                p.touch(can.get(rnd.nextInt(can.size())));
                if (rnd.nextInt(6) == 0) {
                    final PaperCard back = p.picked().get(0);
                    while (p.count(back) > 0 && p.can(back)) {
                        p.touch(back);
                    }
                    p.touch(back);
                }
            }
        }
        return p.complete();
    }

    /** Que trozo toca: entera pasa de seis minutos, y partida la bateria la reparte. */
    private static boolean only(final String what) {
        final String s = System.getProperty("neo.lute.only");
        return s == null || List.of(s.split(",")).contains(what);
    }

    /** La bateria la llama por trozos: {@code lutecheck}, {@code luteantecheck}, {@code luteseriescheck}... */
    public static void run(final String parts) {
        if (System.getProperty("neo.lute.only") == null) {
            System.setProperty("neo.lute.only", parts);
        }
        run();
    }

    private static void event(final LuteEvents home, final LuteSetup.Style style, final long seed) throws Exception {
        final long t = System.currentTimeMillis();
        final LuteSetup s = setup(style, 8, LuteSetup.Format.DOUBLE);
        final LuteEvent e = home.create(style.name(), s, seed);
        final long made = System.currentTimeMillis() - t;
        final int mine = (int) e.session().owned(0).stream().filter(p -> !LuteTradeCards.basic(p)).count();
        check(mine >= 60 && e.style() == style && e.step() == LuteEvent.Step.DECK,
                style + ": empiezas con " + mine + " cartas de " + e.session().settings().sets() + " (" + made + " ms)");
        check(home.last().code().equals(s.code()), style + ": se acuerda de lo elegido");
        play(home, e, style.name(), new Random(seed), 55);
    }

    private static void formats(final LuteEvents home) throws Exception {
        for (final LuteSetup.Format f : LuteSetup.Format.values()) {
            for (final int n : LuteSetup.PLAYERS) {
                if (!only("formats") && !only(f + "-" + n)) {
                    continue;
                }
                if (f == LuteSetup.Format.ROUND_ROBIN && n > 8 || n == 8 && f == LuteSetup.Format.DOUBLE) {
                    continue;
                }
                final LuteSetup s = setup(n == 16 ? LuteSetup.Style.ANTE : LuteSetup.Style.LOOT, n, f, "DOM");
                s.bestOfThree(n == 4);
                s.chooser(n == 16 ? LuteSetup.Chooser.values()[f.ordinal() % 3] : LuteSetup.Chooser.LOSER);
                play(home, home.create("f", s, 100 + n), f + " de " + n, new Random(n), 60);
            }
        }
        final LuteSetup s = setup(LuteSetup.Style.RESERVE, 16, LuteSetup.Format.SWISS, "M19", "M20", "M21");
        s.chooser(LuteSetup.Chooser.WINNER);
        s.prize(LuteSetup.Prize.ANTE);
        play(home, home.create("r", s, 7), "reserva de 16 con apuesta", new Random(3), 50);
    }

    private static void series(final LuteEvents home) throws Exception {
        final LuteSetup s = setup(LuteSetup.Style.LOOT, 4, LuteSetup.Format.SINGLE, "WAR");
        s.progression(LuteSeries.Mode.CAREER);
        LuteEvent e = play(home, home.create("serie", s, 5), "serie, primero", new Random(5), 50);
        final int all = home.all().size();
        final int mine = e.session().owned(0).size();
        check(e.canContinue(), "una carrera sigue aunque pierdas");
        final LuteEvent two = e.next();
        check(two != null && two.session().series().number() == 2 && two.session().owned(0).size() == mine,
                "el segundo torneo empieza con tus " + mine + " cartas");
        check(home.all().size() == all && home.all().stream().anyMatch(x -> x.id().equals(two.id()) && x.readable()),
                "y en la lista sale solo el ultimo");
        check(two.save() && s(home, two).where().equals(LuteText.where(two)), "la lista dice por donde va");
        check(e.next().id().equals(two.id()), "pedirlo dos veces abre el mismo");
        e = play(home, two, "serie, segundo", new Random(6), 50);
        home.delete(e.id());
        check(home.all().size() == all - 1, "borrar la serie borra los dos");
    }

    private static LuteEvents.Saved s(final LuteEvents home, final LuteEvent e) {
        return home.all().stream().filter(x -> x.id().equals(e.id())).findFirst().get();
    }

    private static void few(final LuteEvents home) throws Exception {
        final LuteSetup s = setup(LuteSetup.Style.RESERVE, 32, LuteSetup.Format.SWISS, "ARN");
        boolean said = false;
        try {
            home.create("no", s, 1);
        } catch (final LuteSetup.NotEnoughCards e) {
            said = true;
        }
        check(said, "una expansion pequenya para 32 no da, y se dice");
    }

    // ------------------------------------------------------------------
    //  Medir
    // ------------------------------------------------------------------

    private static void measure(final int games) {
        try {
            final long seed = Long.getLong("neo.lute.seed", 1);
            final LuteSetup s = setup(LuteSetup.Style.SEALED, 32, LuteSetup.Format.SWISS);
            s.bestOfThree(false);
            s.packs(3 + (int) (seed % 6));
            final LutePracticeSession one = s.create(seed);
            final Random rnd = new Random(seed);
            final long t = System.currentTimeMillis();
            for (int i = 0; i < games; i++) {
                final int a = 1 + rnd.nextInt(31);
                final int b = 1 + (a + rnd.nextInt(30)) % 31;
                final LuteTournament.Result r = a == b ? null
                        : LuteAiSimulation.play(one, new LuteTournament.Match(1, 1, a, b));
                if (r != null && r.decisive()) {
                    System.out.printf(java.util.Locale.ROOT, "medida %.1f %d%n",
                            LuteAiEvaluator.deckScore(one.players().get(a).deck().getMain().toFlatList())
                                    - LuteAiEvaluator.deckScore(one.players().get(b).deck().getMain().toFlatList()),
                            r.outcome() == LuteMatchSeries.Outcome.FIRST ? 1 : 0);
                }
            }
            System.out.println("  " + (System.currentTimeMillis() - t) / Math.max(1, games) + " ms por partida");
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }
}
