package forge.neo.league;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import forge.card.CardEdition;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.ascent.AscentPool;
import forge.neo.ascent.AscentSeedDeck;
import forge.neo.league.LeagueSeason.Fixture;
import forge.neo.league.LeagueSeason.Row;

/**
 * <b>La Liga, sin ventana</b>: cientos de temporadas para ver que las cuentas cuadran
 * (ocho por liga, todos contra todos, suben dos y bajan dos), y una liga de cada
 * formato con sus sobres, sus mazos, sus misiones y lo que se guarda.
 *
 * <p>{@code run.cmd leaguecheck}. Con {@code -Dneo.league.measure=N} juega N partidas
 * de verdad entre IAs por cada diferencia de fuerza: de ahi sale {@link League#SPREAD}.
 */
public final class LeagueCheck {

    private static int passed;
    private static int failed;

    private LeagueCheck() {
    }

    /** El editor: ni cartas ni ARTES que no tengas (Ana, 25-12-2026), tampoco importando una lista. */
    private static void ownedOnly(final League l) {
        final forge.neo.deck.DeckEditor ed =
                forge.neo.deck.DeckEditor.createNew(new LeagueDeckContext(l), "prueba");
        int offered = 0;
        int foreign = 0;
        PaperCard mine = null;
        PaperCard other = null;
        for (final PaperCard c : l.cards().toFlatList()) {
            for (final PaperCard p : ed.printingsOf(c)) {
                offered++;
                foreign += l.cards().count(p) > 0 || p.isVeryBasicLand() ? 0 : 1;
            }
            if (other == null && !c.isVeryBasicLand()) {
                for (final PaperCard p : forge.model.FModel.getMagicDb().getCommonCards().getAllCards(c.getName())) {
                    if (l.cards().count(p) == 0) {
                        mine = c;
                        other = p;
                    }
                }
            }
        }
        check(offered > 0 && foreign == 0, "el editor ofrece " + offered + " artes y " + foreign + " son de los que no tienes");
        final PaperCard asked = other;
        ed.addAnyway(asked, 1);
        check(asked != null && ed.getDeck().getMain().toFlatList().stream().allMatch(p -> l.cards().count(p) > 0),
                "importar " + mine + " con otro arte (" + asked + ") pone el tuyo");
        final PaperCard none = LeagueCraft.craftable(l, "", c -> l.cards().countByName(c.getName()) == 0).get(0);
        ed.addAnyway(none, 1);
        check(new LeagueDeckContext(l).conformanceProblem(ed.getDeck()) != null, "con " + none + ", que no tienes, no se puede jugar");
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
        if (Integer.getInteger("neo.league.measure", 0) > 0) {
            LeagueMeasure.run(Integer.getInteger("neo.league.measure"));
            return;
        }
        final Set<String> before = ids();
        final List<League> mine = new ArrayList<>();
        try {
            seasons();
            ties();
            scores();
            missionsAreAllReachable(mine);
            standard(mine);
            commander(mine);
        } finally {
            mine.forEach(League::delete);
        }
        check(before.equals(ids()), "no deja nada suyo guardado");
        System.out.printf(java.util.Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static Set<String> ids() {
        final Set<String> out = new HashSet<>();
        League.all().forEach(l -> out.add(l.id()));
        return out;
    }

    // ------------------------------------------------------------------
    //  Las cuentas
    // ------------------------------------------------------------------

    private static void seasons() {
        final Random rnd = new Random(7);
        int[][] seats = new int[LeagueSeason.DIVISIONS][LeagueSeason.SEATS];
        for (int i = 0; i < LeagueSeason.DIVISIONS * LeagueSeason.SEATS; i++) {
            seats[i / LeagueSeason.SEATS][i % LeagueSeason.SEATS] = i;
        }
        boolean everyone = true;
        boolean once = true;
        boolean points = true;
        boolean moves = true;
        boolean saved = true;
        boolean sorted = true;
        boolean playoffs = true;
        for (int n = 0; n < 400; n++) {
            final LeagueSeason s = new LeagueSeason(seats, rnd.nextLong());
            for (int d = 0; d < LeagueSeason.DIVISIONS; d++) {
                final Set<String> pairs = new HashSet<>();
                int given = 0;
                for (int day = 0; day < LeagueSeason.DAYS; day++) {
                    final Set<Integer> today = new HashSet<>();
                    for (final Fixture f : s.day(d, day)) {
                        today.add(f.home());
                        today.add(f.away());
                        pairs.add(Math.min(f.home(), f.away()) + "-" + Math.max(f.home(), f.away()));
                        final int r = rnd.nextInt(10);
                        s.record(f, r == 0 ? 1 : r % 2 == 0 ? 2 : rnd.nextInt(2), r == 0 ? 1 : r % 2 == 0 ? rnd.nextInt(2) : 2);
                        given += r == 0 ? 2 : 3;
                    }
                    once &= today.size() == LeagueSeason.SEATS;
                }
                once &= pairs.size() == LeagueSeason.SEATS * LeagueSeason.DAYS / 2;
                final List<Row> t = s.table(d);
                points &= t.stream().mapToInt(Row::points).sum() == given;
                for (int i = 1; i < t.size(); i++) {
                    sorted &= t.get(i - 1).points() >= t.get(i).points();
                }
            }
            playoffs &= !s.complete();
            for (int d = 0; d < LeagueSeason.DIVISIONS; d++) {
                playoffs &= playoff(s, d, rnd);
            }
            final Map<String, String> m = new TreeMap<>();
            s.write(m);
            final Map<String, String> again = new TreeMap<>();
            LeagueSeason.read(m).write(again);
            saved &= m.equals(again) && s.complete();
            final int[][] next = s.nextSeats();
            final Set<Integer> all = new HashSet<>();
            for (int d = 0; d < LeagueSeason.DIVISIONS; d++) {
                everyone &= next[d].length == LeagueSeason.SEATS;
                Arrays.stream(next[d]).forEach(all::add);
                final List<Row> t = s.table(d);
                int up = 0;
                int down = 0;
                for (int i = 0; i < t.size(); i++) {
                    final int id = t.get(i).id;
                    int to = 0;
                    while (Arrays.stream(next[to]).noneMatch(x -> x == id)) {
                        to++;
                    }
                    up += to == d + 1 ? 1 : 0;
                    down += to == d - 1 ? 1 : 0;
                    moves &= Math.abs(to - d) <= 1 && (i > 0 || d == LeagueSeason.DIVISIONS - 1 || to == d + 1)
                            && (i < 7 || d == 0 || to == d - 1) && (i < 5 || to <= d) && (i > 4 || to >= d);
                }
                moves &= up == (d < LeagueSeason.DIVISIONS - 1 ? 2 : 0) && down == (d > 0 ? 2 : 0);
            }
            everyone &= all.size() == LeagueSeason.DIVISIONS * LeagueSeason.SEATS;
            seats = next;
        }
        check(once, "400 temporadas: cada dia juegan los ocho, y todos contra todos una sola vez");
        check(points && sorted, "los puntos repartidos cuadran y la tabla va por puntos");
        check(playoffs, "la promocion: 2 contra 5, 3 contra 4, 6 contra 7 y la final; en empate pasa el de mas arriba");
        check(moves, "suben dos (el primero siempre) y bajan dos (el ultimo siempre); de Bronce no se baja ni de Leyenda se sube");
        check(everyone, "siempre ocho por liga y nadie se pierde");
        check(saved, "guardada y releida es la misma");
    }

    /** Juega la promocion de una liga, con empates, y mira que juegue y pase quien toca. */
    private static boolean playoff(final LeagueSeason s, final int d, final Random rnd) {
        final boolean top = d == LeagueSeason.DIVISIONS - 1;
        final List<Row> t = s.table(d);
        final List<Fixture> first = s.day(d, LeagueSeason.DAYS);
        boolean ok = first.size() == (top || d == 0 ? top ? 1 : 2 : 3) && s.day(d, LeagueSeason.DAYS + 1).isEmpty();
        for (final Fixture f : first) {
            final int a = place(t, f.home());
            final int b = place(t, f.away());
            ok &= f.toStay() ? a == 6 && b == 7 : a + b == 7 && a < b && a > 1;
        }
        final Set<Integer> winners = new HashSet<>();
        for (int round = LeagueSeason.DAYS; round < LeagueSeason.ROUNDS; round++) {
            for (final Fixture f : s.day(d, round)) {
                ok &= f.playoff() && !f.played() && f.through() < 0
                        && s.fate(f.home()) == LeagueSeason.Fate.OPEN && s.fate(f.away()) == LeagueSeason.Fate.OPEN;
                final int r = rnd.nextInt(5);
                ok &= s.record(f, r == 0 ? 1 : r < 3 ? 2 : 1, r == 0 ? 1 : r < 3 ? 0 : 2) && !s.record(f, 2, 0);
                final Fixture done = s.matchOf(f.home(), round);
                final int through = r < 3 ? f.home() : f.away();
                ok &= done.through() == through && s.fate(done.other(through))
                        == (f.toStay() ? LeagueSeason.Fate.DOWN : LeagueSeason.Fate.STAYS);
                if (f.isFinal()) {
                    ok &= winners.contains(f.home()) && winners.contains(f.away()) && place(t, f.home()) < place(t, f.away())
                            && s.fate(through) == LeagueSeason.Fate.UP;
                } else if (!f.toStay()) {
                    winners.add(through);
                }
            }
        }
        // Y la tabla no se entera: es la de las siete jornadas.
        final List<Row> after = s.table(d);
        for (int i = 0; i < t.size(); i++) {
            ok &= t.get(i).id == after.get(i).id && t.get(i).points() == after.get(i).points() && after.get(i).played == 7;
        }
        return ok;
    }

    private static int place(final List<Row> t, final int id) {
        int i = 0;
        while (t.get(i).id != id) {
            i++;
        }
        return i + 1;
    }

    /** A igualdad de puntos manda lo que hicieron entre ellos, no la diferencia. */
    private static void ties() {
        final int[][] seats = new int[LeagueSeason.DIVISIONS][LeagueSeason.SEATS];
        for (int i = 0; i < LeagueSeason.DIVISIONS * LeagueSeason.SEATS; i++) {
            seats[i / LeagueSeason.SEATS][i % LeagueSeason.SEATS] = i;
        }
        boolean ok = true;
        for (int seed = 0; seed < 50; seed++) {
            final LeagueSeason s = new LeagueSeason(seats, seed);
            // El 1 le gana al 2 y pierde con el 3; el 2 gana a todos los demas por mas partidas.
            for (int day = 0; day < LeagueSeason.DAYS; day++) {
                for (final Fixture f : s.day(0, day)) {
                    final int a = Math.min(f.home(), f.away());
                    final int b = Math.max(f.home(), f.away());
                    final int w = a == 1 && b == 2 ? 1 : a == 1 && b == 3 ? 3 : a == 0 && b <= 2 ? b : a == 0 ? 0 : a;
                    final boolean clean = w != 1;
                    final int l = clean ? 0 : 1;
                    s.record(f, f.home() == w ? 2 : l, f.away() == w ? 2 : l);
                }
            }
            final List<Row> t = s.table(0);
            ok &= t.get(0).id == 1 && t.get(1).id == 2 && t.get(0).points() == t.get(1).points()
                    && t.get(0).difference() < t.get(1).difference();
        }
        check(ok, "a igualdad de puntos manda el partido entre ellos");
    }

    /** Que marcador sale de cada forma de acabar un partido, y de cada forma de irse. */
    private static void scores() {
        check(score(true, Boolean.TRUE, 2, 1, 3, true).equals("2-1 won") && score(true, Boolean.TRUE, 1, 0, 1, false).equals("1-0 won"),
                "ganar");
        check(score(true, Boolean.FALSE, 1, 1, 3, true).equals("1-2 lost"), "rendirse con 1-1 es perder");
        check(score(true, null, 0, 1, 1, true).equals("0-2 lost") && score(true, null, 0, 0, 1, true).equals("0-2 lost")
                && score(true, null, 1, 0, 1, true).equals("1-2 lost"), "irse entre dos partidas es perder, tambien ganando");
        check(score(true, null, 0, 0, 1, false).equals("0-0 drawn") && score(true, null, 1, 1, 3, true).equals("1-1 drawn"),
                "un empate de verdad es un empate");
        check(LeagueMatch.score(false, null, 0, 0, 1, false) == null, "si lo rompe el motor no cuenta");
    }

    private static String score(final boolean completed, final Boolean won, final int mine, final int theirs,
            final int games, final boolean bestOfThree) {
        final LeagueMatch m = LeagueMatch.score(completed, won, mine, theirs, games, bestOfThree);
        return m.yourGames + "-" + m.theirGames + (m.won ? " won" : m.drawn ? " drawn" : " lost");
    }

    /** Que todas las misiones salgan, se puedan guardar y se cumplan con un partido que las cumpla. */
    private static void missionsAreAllReachable(final List<League> mine) {
        final Set<LeagueMission.Kind> seen = new HashSet<>();
        boolean saved = true;
        final League l = League.create(AscentPool.sets(List.of("M10", "ISD")), true, null);
        mine.add(l);
        final Random rnd = new Random(3);
        for (int i = 0; i < 4000; i++) {
            final LeagueMission m = i % 4 == 0 ? LeagueMission.drawSeason(l, rnd) : LeagueMission.draw(l, List.of(), null, rnd);
            seen.add(m.kind);
            saved &= LeagueMission.read(m.write()).write().equals(m.write());
        }
        check(saved, "las misiones se guardan y se releen igual");
        System.out.println("  tipos que salen el primer dia: " + seen.size() + " de " + LeagueMission.Kind.values().length);
        check(seen.size() >= 24, "hay misiones de sobra desde el primer dia (" + seen.size() + " tipos)");

        int done = 0;
        int all = 0;
        for (final LeagueMission.Kind k : LeagueMission.Kind.values()) {
            final String arg = k == LeagueMission.Kind.COLOUR ? "R" : k == LeagueMission.Kind.SET ? "M10" : "";
            final LeagueMission q = new LeagueMission(k, k.min, arg, LeagueMission.Prize.PACKS, 1, 0);
            all++;
            for (int i = 1; i <= 10 && !q.done(); i++) {
                final LeagueMatch m = new LeagueMatch(2, 0);
                m.turns = k == LeagueMission.Kind.LONG ? 20 : 5;
                m.life = k == LeagueMission.Kind.CLOSE ? 2 : 40;
                m.damage = m.spells = m.kills = m.lifeGained = m.countered = 9;
                m.colours = "R";
                m.creatures = k == LeagueMission.Kind.FEW_CREATURES ? 5 : 30;
                m.sets.put("M10", 20);
                m.craftedInDeck = m.rivalAbove = m.rivalLeads = m.owed = true;
                q.match(l, m, i);
                q.happened(k, k.season() || k == LeagueMission.Kind.OPEN || k == LeagueMission.Kind.CRAFT
                        || k == LeagueMission.Kind.WATCH || k == LeagueMission.Kind.TOP_TWO ? 1 : 0);
            }
            done += q.done() ? 1 : 0;
            if (!q.done()) {
                System.out.println("    no se cumple: " + k);
            }
        }
        check(done == all, "las " + all + " se pueden cumplir");
        boolean none = true;
        for (final LeagueMission.Kind k : LeagueMission.Kind.values()) {
            final LeagueMission q = new LeagueMission(k, k.min, "R", LeagueMission.Prize.PACKS, 1, 0);
            final LeagueMatch lost = new LeagueMatch(0, 2);
            lost.life = -3;
            lost.turns = 5;
            none &= !q.match(l, lost, 0);
        }
        check(none, "perder sin hacer nada no completa ninguna");
    }

    // ------------------------------------------------------------------
    //  Una liga entera
    // ------------------------------------------------------------------

    private static void standard(final List<League> mine) {
        final AscentPool pool = AscentPool.sets(List.of("M10", "ISD"));
        check(League.problem(pool, false) == null && League.problem(AscentPool.sets(List.of()), false) != null,
                "sin expansiones no se puede empezar");
        final League l = League.create(pool, false, null);
        mine.add(l);
        final Set<String> names = new HashSet<>();
        for (int id = 0; id < 48; id++) {
            names.add(l.nameOf(id));
        }
        check(names.size() == 48, "los 48 se llaman distinto");
        final String before = l.title();
        l.rename("  Mi = liga\n de prueba con un nombre larguisimo  ");
        final League named = League.byId(l.id());
        check(named != null && named.title().startsWith("Mi = liga") && named.title().length() <= League.MAX_NAME
                && named.label().equals(named.title()) && named.day() == l.day(), "el nombre se guarda: " + l.title());
        l.rename(" ");
        check(l.title().equals(before) && League.byId(l.id()).title().equals(before), "vacio, vuelve a ser " + before);
        check(l.division() == 0 && l.day() == 0 && l.packs() == League.START_PACKS && l.deck() == null,
                "empiezas en Bronce, con tus sobres y sin mazo");
        final CardEdition m10 = FModel.getMagicDb().getEditions().get("M10");
        check(l.open(FModel.getMagicDb().getEditions().get("KTK"), 1).cards().isEmpty() && l.packs() == League.START_PACKS,
                "un sobre de fuera de tus expansiones no se abre ni se gasta");
        final League.Opened six = l.open(m10, 6);
        final League.Opened rest = l.open(FModel.getMagicDb().getEditions().get("ISD"), 99);
        final int got = six.cards().size() + rest.cards().size();
        // Los de una mision de abrir sobres llegan al acabar: esos son los que quedan.
        check(got == l.cards().countAll() && l.packs() == packsFrom(rest), "se abren los diez y todo va a la coleccion (" + got + ")");
        check(l.autoDeck() && l.deckProblem() == null, "Montar solo: " + describe(l.deck()) + problem(l));

        long worst = 0;
        final long all = System.currentTimeMillis();
        boolean legal = true;
        for (final int id : l.season().members(0)) {
            if (id != LeagueSeason.YOU) {
                final long t = System.currentTimeMillis();
                final Deck d = l.deckOf(l.rival(id));
                worst = Math.max(worst, System.currentTimeMillis() - t);
                legal &= d != null && l.format().getGameType().getDeckFormat().getDeckConformanceProblem(d) == null;
                System.out.println("    " + l.nameOf(id) + " (" + l.rival(id).style() + ", "
                        + Math.round(l.rival(id).power()) + "): " + describe(d));
            }
        }
        check(legal && l.rivalsReady(), "los siete rivales tienen mazo legal, en "
                + (System.currentTimeMillis() - all) + " ms (el que mas, " + worst + ")");

        reload(l, "recien empezada");
        craft(l);
        craftWithoutPacks(mine);
        printings(mine);
        finding();
        final int first = playSeasons(l, WINS.length, new Random(11));
        System.out.println("  " + l.career().size() + " temporadas: " + l.career() + " | " + l);
        check(l.career().size() >= WINS.length && l.seasonNumber() == l.career().size() + 1, l.career().size() + " temporadas enteras");
        check(first > 0, "salen noticias (" + first + ")");
        reload(l, "tras " + l.career().size() + " temporadas");
        boolean career = true;
        for (int id = 1; id < 48; id++) {
            career &= l.rival(id).career().size() == l.career().size();
        }
        check(career, "los rivales llevan su propia carrera");
        newSet(l);
    }

    /** Sumar una expansion entre temporadas: solo entonces, una, y con ella mazos nuevos. */
    private static void newSet(final League l) {
        final CardEdition ktk = FModel.getMagicDb().getEditions().get("KTK");
        final CardEdition isd = FModel.getMagicDb().getEditions().get("ISD");
        l.setNextSet(ktk);
        check(l.nextSet() == null && l.newSets().contains(ktk) && !l.newSets().contains(isd),
                "a mitad de temporada no se suma nada, y las que ya tienes no se ofrecen (" + l.newSets().size() + ")");
        while (l.step() != League.Step.SEASON_OVER) {
            if (l.step() == League.Step.MATCH) {
                l.finish(LeagueMatch.lost(0, l.bestOfThree(l.myMatch())), l.deck());
            }
            l.closeDay();
        }
        l.setNextSet(isd);
        final boolean refused = l.nextSet() == null;
        l.setNextSet(ktk);
        final int before = l.boosterSets().size();
        check(refused && ktk.equals(l.nextSet()) && ktk.equals(League.byId(l.id()).nextSet()) && before == 2,
                "elegida, y se guarda, pero aun no ha entrado");
        for (final int id : l.season().members(0)) {
            if (id != LeagueSeason.YOU) {
                l.deckOf(l.rival(id));
            }
        }
        l.nextSeason();
        final League again = League.byId(l.id());
        int with = 0;
        int without = 0;
        for (int id = 1; id < 48; id++) {
            final Deck d = again.deckOf(again.rival(id));
            if (LeagueDecks.cardsOf(d).stream().anyMatch(c -> c.getEdition().equals("KTK"))) {
                with++;
            } else {
                without++;
            }
        }
        check(l.nextSet() == null && l.boosterSets().contains(ktk) && again.boosterSets().size() == before + 1
                && again.pool().allows(FModel.getMagicDb().getCommonCards().getCard("Siege Rhino")),
                "con la temporada nueva entra, y sigue al volver");
        check(l.rotation().isEmpty(), "a mitad de temporada no se retira nada");
        check(with > 5, with + " rivales ya juegan con ella y " + without + " no");
        final int had = l.packs();
        l.buyPacks(1);
        check(l.packs() == 0 || !l.open(ktk, 1).cards().isEmpty(), "y sus sobres se abren (tenias " + had + ")");
        rotation(l);
    }

    /** Retirar expansiones al acabar la temporada (Discord, 30-12-2026). */
    private static void rotation(final League l) {
        toSeasonEnd(l);
        final long t = System.currentTimeMillis();
        final List<forge.neo.deck.SetRotation.Option> options = l.rotation();
        final Set<String> marked = l.suggestedRotation();
        final long ms = System.currentTimeMillis() - t;
        check(options.size() == 3 && options.get(0).owned() >= options.get(1).owned() && marked.size() == 1
                && marked.contains(options.get(0).edition().getCode()),
                "de tres expansiones propone la que mas tienes: " + marked + " (" + ms + " ms)");
        final Set<String> every = new TreeSet<>();
        options.forEach(o -> every.add(o.edition().getCode()));
        check(l.rotationProblem(every) != null && l.rotationProblem(Set.of()) == null, "todas no se pueden, ninguna si");
        final String gone = options.get(0).edition().getCode();
        final int cards = l.cards().countAll();
        final int lost = l.rotationLoss(Set.of(gone));
        // Una reimpresa en otra que sigue no se pierde; una solo de la retirada, si.
        final Set<String> left = new TreeSet<>(every);
        left.remove(gone);
        PaperCard kept = null;
        PaperCard out = null;
        for (final Map.Entry<PaperCard, Integer> e : l.cards()) {
            final PaperCard c = e.getKey();
            if (c.getEdition().equals(gone) && !c.getRules().getType().isBasicLand()) {
                final boolean again = left.stream().anyMatch(s -> FModel.getMagicDb().getCommonCards().getAllCards(c.getName())
                        .stream().anyMatch(p -> p.getEdition().equals(s)));
                kept = again ? c : kept;
                out = again ? out : c;
            }
        }
        l.nextSeason(Set.of(gone));
        final League again = League.byId(l.id());
        check(again.retired().equals(Set.of(gone)) && again.pool().codes().equals(left) && l.cards().countAll() == cards,
                "retirada " + gone + ", se guarda, y no pierdes ninguna carta");
        check(out != null && l.isOut(out) && !l.pool().allows(out), "ya no se juega " + (out == null ? "-" : out.getName()));
        check(kept == null || !l.isOut(kept), "la reimpresa en otra si se juega: " + (kept == null ? "(ninguna)" : kept.getName()));
        check(lost == 0 ? l.deckProblem() == null : l.deckProblem() != null,
                "tu mazo perdia " + lost + problem(l));
        check(new LeagueDeckContext(l).pool().stream().noneMatch(l::isOut), "el editor no las ofrece");
        check(l.autoDeck() && l.deckProblem() == null && LeagueDecks.cardsOf(l.deck()).stream().noneMatch(l::isOut),
                "Montar solo hace uno sin ellas: " + describe(l.deck()) + problem(l));
        int bad = 0;
        for (int id = 1; id < 48; id++) {
            bad += LeagueDecks.cardsOf(again.deckOf(again.rival(id))).stream().anyMatch(again::isOut) ? 1 : 0;
        }
        check(bad == 0, bad + " rivales de 47 siguen con cartas retiradas");
        check(LeagueCraft.craftable(l, "", null).stream().noneMatch(l::isOut)
                && l.boosterSets().stream().noneMatch(e -> e.getCode().equals(gone)), "ni se abre ni se fabrica");
        toSeasonEnd(l);
        final CardEdition back = FModel.getMagicDb().getEditions().get(gone);
        check(l.newSets().contains(back), "se puede volver a sumar");
        l.setNextSet(back);
        l.nextSeason();
        check(l.retired().isEmpty() && out != null && !l.isOut(out), "y al volver, sus cartas se juegan otra vez");
    }

    /** La busqueda de los sobres dice lo mismo que el sobre, y no tarda una eternidad. */
    private static void finding() {
        final List<CardEdition> sets = League.boosterSets(AscentPool.ALL);
        long t = System.nanoTime();
        final List<LeagueFinder.Hit> bolt = LeagueFinder.find(sets, "lightning bolt");
        final long first = (System.nanoTime() - t) / 1_000_000;
        t = System.nanoTime();
        LeagueFinder.find(sets, "dragon");
        final long next = (System.nanoTime() - t) / 1_000_000;
        final Set<String> here = new HashSet<>();
        bolt.forEach(h -> here.add(h.set().getCode()));
        final Set<String> want = new HashSet<>();
        forge.neo.quest.PackContents.whereIs("Lightning Bolt", sets, null).forEach(s -> want.add(s.getEdition().getCode()));
        check(want.size() > 5 && here.equals(want) && bolt.stream().allMatch(h -> h.card().getName().equals("Lightning Bolt")),
                "Lightning Bolt sale en " + here.size() + " de " + sets.size() + " sobres (" + first + " ms, luego " + next + ")");
        boolean sorted = true;
        for (int i = 1; i < bolt.size(); i++) {
            sorted &= bolt.get(i - 1).perPack() >= bolt.get(i).perPack();
        }
        check(sorted, "delante, donde sale mas: " + bolt.get(0).set().getName() + ", 1 de cada " + bolt.get(0).oneIn());
        final List<LeagueFinder.Hit> both = LeagueFinder.find(sets, "innistrad");
        check(both.get(0).card() == null && both.get(both.size() - 1).card() != null
                && LeagueFinder.find(sets, "innistrad").stream().map(LeagueFinder.Hit::set).distinct().count() == both.size(),
                "\"innistrad\": primero las expansiones, luego las cartas, y ninguna dos veces");
        check(LeagueFinder.find(sets, "").size() == sets.size() && LeagueFinder.find(sets, "xqzw").isEmpty(), "sin texto, todas; sin nada, ninguna");
    }

    private static void toSeasonEnd(final League l) {
        while (l.step() != League.Step.SEASON_OVER) {
            if (l.step() == League.Step.MATCH) {
                l.finish(LeagueMatch.lost(0, l.bestOfThree(l.myMatch())), l.deck());
            }
            l.closeDay();
        }
    }

    /** Los sobres que han dado las misiones cumplidas al abrir. */
    private static int packsFrom(final League.Opened o) {
        return o.missions().stream().filter(q -> q.prize == LeagueMission.Prize.PACKS).mapToInt(q -> q.amount).sum();
    }

    private static String problem(final League l) {
        return l.deckProblem() == null ? "" : " → " + l.deckProblem();
    }

    /** Deshacer varias de golpe (Discord, 30-12-2026): solo lo marcado, lo que dice, y nunca lo de un mazo. */
    private static void marks(final League l, final PaperCard used) {
        final LeagueMarks m = new LeagueMarks();
        final List<PaperCard> free = l.cards().toFlatList().stream().distinct()
                .filter(c -> !c.equals(used) && LeagueCraft.spare(l, c) > 0).limit(5).toList();
        free.forEach(c -> m.toggle(c, LeagueCraft.spare(l, c)));
        m.toggle(free.get(4), LeagueCraft.spare(l, free.get(4)));
        check(m.of(free.get(4)) == 0 && m.of(free.get(0)) > 0 && !m.detail().isEmpty(), "tocarla otra vez la desmarca");
        m.set(used, 99, 99);
        final int wrong = 99 - LeagueCraft.spare(l, used);
        final int[] would = {m.cards() - wrong, m.dust() - wrong * LeagueCraft.gain(used.getRarity())};
        final int dust = l.dust();
        final int count = l.cards().countAll();
        final int kept = l.cards().count(free.get(4));
        final int[] did = m.breakAll(l);
        check(Arrays.equals(would, did) && l.dust() == dust + did[1] && l.cards().countAll() == count - did[0]
                && l.cards().count(free.get(4)) == kept && m.isEmpty() && l.deckProblem() == null,
                "deshace de golpe las marcadas: " + did[0] + " cartas, " + did[1] + " de polvo, y ninguna de tu mazo");
    }

    /** Lo que se deshace no puede romper un mazo, y fabricar cuesta lo que dice. */
    private static void craft(final League l) {
        final PaperCard used = LeagueDecks.cardsOf(l.deck()).get(0);
        final int have = l.cards().count(used);
        final int spare = LeagueCraft.spare(l, used);
        check(LeagueCraft.breakUp(l, used, spare + 1) == 0 && l.cards().count(used) == have,
                "no deja deshacer una carta de tu mazo (" + used.getName() + ", " + have + ")");
        final int[] would = LeagueCraft.extras(l);
        final int dust = l.dust();
        final int count = l.cards().countAll();
        final int[] did = LeagueCraft.breakExtras(l);
        check(Arrays.equals(would, did) && l.dust() == dust + did[1] && l.cards().countAll() == count - did[0]
                && l.deckProblem() == null, "lo que sobra: " + did[0] + " cartas, " + did[1] + " de polvo");
        marks(l, used);
        final List<PaperCard> can = LeagueCraft.craftable(l, "", null);
        check(can.size() > 400 && can.stream().allMatch(c -> l.pool().allows(c)), can.size() + " cartas que se pueden fabricar");
        ownedOnly(l);
        int typed = 0;
        for (final LeagueFinder.Kind k : LeagueFinder.Kind.values()) {
            final int n = (int) can.stream().filter(k::is).count();
            typed += k == LeagueFinder.Kind.ALL ? 0 : n;
            check(n > 0 && n <= can.size(), k + ": " + n + " cartas");
        }
        check(typed >= can.stream().filter(c -> !c.getRules().getType().isBattle()).count(), "y ninguna se queda sin tipo");
        int costed = 0;
        for (int i = 0; i <= LeagueFinder.TOP_COST; i++) {
            final int at = i;
            costed += (int) can.stream().filter(c -> LeagueFinder.costs(c, at)).count();
        }
        final long lands = can.stream().filter(c -> c.getRules().getType().isLand() && c.getRules().getManaCost().isNoCost()).count();
        check(costed == can.size() - lands, "por coste: " + costed + " cartas y " + lands + " tierras aparte");
        // Buscando, delante las que empiezan asi ("Opt" salia la duodecima).
        final List<String> names = LeagueCraft.craftable(l, "li", null).stream()
                .map(c -> c.getName().toLowerCase(java.util.Locale.ROOT)).filter(n -> n.contains("li")).toList();
        final long starts = names.stream().filter(n -> n.startsWith("li")).count();
        check(starts > 0 && starts < names.size() && names.stream().limit(starts).allMatch(n -> n.startsWith("li")),
                "buscando \"li\", delante las " + starts + " que empiezan asi, de " + names.size());
        final PaperCard want = LeagueCraft.craftable(l, "lightning bolt", null).get(0);
        while (l.dust() < LeagueCraft.cost(want.getRarity())) {
            final PaperCard any = l.cards().toFlatList().stream().filter(c -> LeagueCraft.spare(l, c) > 0).findFirst().get();
            LeagueCraft.breakUp(l, any, 1);
        }
        final int now = l.dust();
        final int bolts = l.cards().count(want);
        check(LeagueCraft.craft(l, want) != null && l.cards().count(want) == bolts + 1
                && now - l.dust() <= LeagueCraft.cost(want.getRarity()), "fabrica un " + want);
        final PaperCard mythic = can.stream().filter(c -> c.getRarity() == forge.card.CardRarity.MythicRare).findFirst().get();
        check(l.dust() >= LeagueCraft.cost(mythic.getRarity()) || LeagueCraft.craft(l, mythic) == null, "sin polvo no se fabrica");
    }

    /** Elegir con que impresion se fabrica: solo las de tu liga, la normal delante, y se cobra la que eliges. */
    private static void printings(final List<League> mine) {
        final League l = League.create(AscentPool.sets(List.of("FIN", "FIC")), false, null);
        mine.add(l);
        final List<PaperCard> can = LeagueCraft.craftable(l, "", null);
        final Set<String> codes = new HashSet<>();
        l.craftSets().forEach(e -> codes.add(e.getCode()));
        int several = 0;
        int wrong = 0;
        PaperCard other = null;
        for (final PaperCard c : can) {
            final List<PaperCard> all = LeagueCraft.printings(l, c);
            if (!all.get(0).equals(c) || new HashSet<>(all).size() != all.size()
                    || all.stream().anyMatch(p -> !codes.contains(p.getEdition()) || !p.getName().equals(c.getName()))) {
                wrong++;
            }
            if (all.size() > 1) {
                several++;
                if (other == null && c.getRarity() == forge.card.CardRarity.Common) {
                    other = all.get(all.size() - 1);
                }
            }
        }
        check(wrong == 0 && several > 100, "impresiones: la de siempre delante y todas de tu liga (" + several + " con varias, "
                + wrong + " mal)");
        if (other == null) {
            other = can.stream().map(c -> LeagueCraft.printings(l, c)).filter(p -> p.size() > 1).findFirst().get().get(1);
        }
        l.open(FModel.getMagicDb().getEditions().get("FIN"), 99);
        for (final PaperCard c : l.cards().toFlatList()) {
            if (l.dust() >= LeagueCraft.cost(other.getRarity())) {
                break;
            }
            LeagueCraft.breakUp(l, c, 1);
        }
        final int dust = l.dust();
        final int had = l.cards().count(other);
        LeagueCraft.craft(l, other);
        check(l.cards().count(other) == had + 1 && l.dust() == dust - LeagueCraft.cost(other.getRarity()),
                "te llevas justo esa impresion, al precio de su rareza: " + other.getName() + " " + other.getEdition() + " #"
                        + other.getCollectorNumber());
    }

    /** Una expansion elegida que no vende sobres: sus cartas salen al fabricar, y solo ahi. */
    private static void craftWithoutPacks(final List<League> mine) {
        final League l = League.create(AscentPool.sets(List.of("FIN", "FIC")), false, null);
        mine.add(l);
        final Set<String> packs = new HashSet<>();
        l.boosterSets().forEach(e -> packs.add(e.getCode()));
        final List<PaperCard> can = LeagueCraft.craftable(l, "", null);
        final List<PaperCard> only = can.stream().filter(c -> "FIC".equals(c.getEdition())).toList();
        check(packs.equals(Set.of("FIN")) && only.size() > 50, "de FIC, que no tiene sobres, se fabrican " + only.size());
        final Set<String> seen = new HashSet<>();
        final Set<String> fin = new HashSet<>();
        FModel.getMagicDb().getEditions().get("FIN").getObtainableCards().forEach(e -> fin.add(e.name()));
        check(can.stream().allMatch(c -> seen.add(c.getName()) && l.pool().allows(c)
                && !(fin.contains(c.getName()) && !"FIN".equals(c.getEdition()))),
                "sin repetir, y lo que sale en los sobres sigue siendo el de los sobres");
        final PaperCard want = only.stream().filter(c -> c.getRarity() == forge.card.CardRarity.Uncommon).findFirst().orElse(only.get(0));
        l.open(FModel.getMagicDb().getEditions().get("FIN"), 99);
        for (final PaperCard c : l.cards().toFlatList()) {
            if (l.dust() >= LeagueCraft.cost(want.getRarity())) {
                break;
            }
            LeagueCraft.breakUp(l, c, 1);
        }
        check(LeagueCraft.craft(l, want) != null && l.cards().count(want) == 1, "fabrica " + want + ", de FIC");
        reload(l, "con una carta de una expansion sin sobres");

        final League any = League.create(AscentPool.ALL, false, null);
        mine.add(any);
        final long t = System.currentTimeMillis();
        final List<PaperCard> all = LeagueCraft.craftable(any, "", null);
        final long ms = System.currentTimeMillis() - t;
        check(all.stream().anyMatch(c -> "FIC".equals(c.getEdition()))
                && all.stream().allMatch(c -> {
                    final CardEdition e = FModel.getMagicDb().getEditions().get(c.getEdition());
                    return any.boosterSets().contains(e) || AscentPool.COUNTED.contains(e.getType());
                }), "con todas las expansiones: " + all.size() + " cartas, sin promos, en " + ms + " ms");
    }

    /** De cada diez partidos, cuantos ganas en cada temporada. */
    private static final int[] WINS = {10, 6, 10, 7, 10, 10, 10, 7, 4, 4, 3, 6, 4, 7};
    /** Todo lo que puede pasar al acabar la liga: se juega hasta haberlo visto entero. */
    private static final int SIGHTS = 8;

    /** Temporadas enteras a mano, sin partidas. Devuelve cuantas noticias han salido. */
    private static int playSeasons(final League l, final int howMany, final Random rnd) {
        int news = 0;
        boolean seeded = true;
        boolean paid = true;
        boolean rounds = true;
        boolean kept = true;
        final Set<String> seen = new TreeSet<>();
        for (int s = 0; s < howMany || howMany > 1 && seen.size() < SIGHTS && s < 60; s++) {
            int closed = 0;
            while (l.step() != League.Step.SEASON_OVER) {
                if (l.day() >= LeagueSeason.DAYS) {
                    final League again = League.byId(l.id());
                    kept &= again.step() == l.step() && again.toString().equals(l.toString())
                            && again.season().fate(LeagueSeason.YOU) == l.season().fate(LeagueSeason.YOU);
                    rounds &= !l.season().day(l.division(), l.day()).isEmpty() && LeagueText.day(l.day()) != null;
                    if (l.step() == League.Step.DAY_OVER) {
                        // Sin partido: no se puede jugar ni cobrar, pero si pasar.
                        rounds &= l.myMatch() == null && l.opponent() == null
                                && l.season().fate(LeagueSeason.YOU) != LeagueSeason.Fate.OPEN
                                && l.finish(new LeagueMatch(2, 0), l.deck()) == null;
                        seen.add("sin partido");
                    } else {
                        rounds &= l.bestOfThree(l.myMatch());
                        seen.add(l.myMatch().isFinal() ? "final" : l.myMatch().toStay() ? "no bajar" : "semifinal");
                    }
                }
                closed++;
                for (final Fixture f : l.season().day(l.division(), l.day())) {
                    if (!f.has(LeagueSeason.YOU)) {
                        seeded &= Arrays.equals(l.simulated(f), l.simulated(f));
                    }
                }
                final int credits = l.credits();
                // De Bronce a Leyenda y vuelta a bajar, para pasar por cada puesto.
                final boolean won = rnd.nextInt(10) < WINS[s % WINS.length];
                final int need = l.bestOfThree(l.myMatch()) ? 2 : 1;
                final LeagueMatch m = won ? new LeagueMatch(need, 0) : LeagueMatch.lost(0, need == 2);
                m.life = won ? 12 : 0;
                m.turns = 9;
                m.damage = 20;
                if (l.step() == League.Step.MATCH) {
                    final League.Payout p = l.finish(m, l.deck());
                    paid &= p != null && l.credits() >= credits + p.credits() && l.finish(m, l.deck()) == null;
                }
                l.closeDay();
                news += l.news().size();
            }
            rounds &= closed == LeagueSeason.ROUNDS || closed == LeagueSeason.DAYS + 1 && l.division() == LeagueSeason.DIVISIONS - 1;
            rounds &= l.season().complete() && l.season().zoneOf(l.division(), l.position(), LeagueSeason.YOU) != null;
            final int d = l.division();
            final League.SeasonEnd end = l.lastEnd();
            seen.add(end.newDivision() > d ? "sube" : end.newDivision() < d ? "baja" : "sigue");
            if (d == LeagueSeason.DIVISIONS - 1) {
                seen.add("leyenda");
            }
            paid &= end != null && end.division() == d;
            l.nextSeason();
            check(l.division() == end.newDivision() && l.day() == 0, "temporada " + (s + 1) + ": " + (d + 1) + "ª liga, puesto "
                    + end.position() + ", sigue en la " + (l.division() + 1) + "ª");
        }
        check(seeded, "un partido simulado sale siempre igual");
        check(paid, "cada partido paga una vez y solo una");
        if (howMany > 1) {
            check(seen.size() == SIGHTS, "se ha pasado por todo: " + seen);
        }
        check(rounds, "la promocion se pasa jugando o sin jugar, y en Leyenda es una ronda sola");
        check(kept, "cerrar a mitad de la promocion y volver: en el mismo punto");
        return news;
    }

    private static void reload(final League l, final String when) {
        final League again = League.byId(l.id());
        boolean same = again != null && again.toString().equals(l.toString()) && again.cards().equals(l.cards())
                && again.news().equals(l.news()) && again.career().equals(l.career())
                && (l.deck() == null || again.deck() != null && again.deck().getMain().equals(l.deck().getMain()));
        for (int i = 0; same && i < League.MISSIONS; i++) {
            same = again.openMissions().get(i).write().equals(l.openMissions().get(i).write());
        }
        for (int id = 1; same && id < 48; id++) {
            same = again.rival(id).name().equals(l.rival(id).name()) && again.rival(id).power() == l.rival(id).power()
                    && again.rival(id).career().equals(l.rival(id).career());
        }
        check(same, "cerrar y volver a entrar, " + when + ": todo igual");
    }

    private static void commander(final List<League> mine) {
        final AscentPool pool = AscentPool.ALL;
        final PaperCard cmd = AscentSeedDeck.commanderPool().stream().filter(c -> c.getName().equals("Krenko, Mob Boss"))
                .findFirst().orElseGet(AscentSeedDeck::randomCommander);
        final League l = League.create(pool, false, cmd);
        check(l != null, "una de Commander con " + cmd.getName());
        final List<PaperCard> offered = League.commanders(forge.neo.ascent.AscentPool.ALL);
        check(offered.size() > 1500 && offered.stream().noneMatch(c -> c.getName().equals("1996 World Champion")
                || c.getName().equals("Emrakul, the Aeons Torn")), "ni comandantes de broma ni prohibidos ("
                + offered.size() + " para elegir)");
        if (l == null) {
            return;
        }
        mine.add(l);
        check(l.deckProblem() == null && l.cards().countAll() > 50, "sales con mazo legal: " + describe(l.deck()) + problem(l));
        boolean legal = true;
        long worst = 0;
        int n = 0;
        for (final int id : l.season().members(0)) {
            if (id != LeagueSeason.YOU && n++ < 4) {
                final long t = System.currentTimeMillis();
                final Deck d = l.deckOf(l.rival(id));
                worst = Math.max(worst, System.currentTimeMillis() - t);
                final String why = d == null ? "sin mazo" : l.format().getGameType().getDeckFormat().getDeckConformanceProblem(d);
                legal &= why == null;
                System.out.println("    " + l.nameOf(id) + ": " + l.rival(id).commander() + (why == null ? "" : " → " + why));
            }
        }
        check(legal, "los rivales de Commander tienen mazo legal (el que mas tarda, " + worst + " ms)");
        l.open(FModel.getMagicDb().getEditions().get("M10"), 4);
        check(l.autoDeck() && l.deckProblem() == null, "Montar solo respeta al comandante: " + describe(l.deck()) + problem(l));
        reload(l, "en Commander");
    }

    private static String describe(final Deck d) {
        if (d == null) {
            return "sin mazo";
        }
        int lands = 0;
        int creatures = 0;
        double value = 0;
        int spells = 0;
        final byte[] mask = new byte[1];
        for (final Map.Entry<PaperCard, Integer> e : d.getMain()) {
            if (e.getKey().getRules().getType().isLand()) {
                lands += e.getValue();
            } else {
                spells += e.getValue();
                value += LeagueDecks.value(e.getKey()) * e.getValue();
                creatures += e.getKey().getRules().getType().isCreature() ? e.getValue() : 0;
                mask[0] |= e.getKey().getRules().getColor().getColor();
            }
        }
        return d.getMain().countAll() + " cartas, " + lands + " tierras, " + creatures + " criaturas, "
                + Integer.bitCount(mask[0] & 0xFF) + " colores, nota " + Math.round(value / Math.max(1, spells));
    }
}
