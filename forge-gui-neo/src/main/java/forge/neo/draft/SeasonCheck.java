package forge.neo.draft;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import forge.card.CardEdition;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.NeoSettings;

/**
 * <b>Una temporada de drafts entera, sin ventana</b> ({@link DraftSeason}).
 *
 * <p>Dos drafts de verdad de la misma expansion: que el segundo se siente con
 * los mismos rivales, que tus partidas se apunten, que las de la IA se
 * destapen ronda a ronda y que las cuentas cuadren (con ocho jugadores, 28
 * partidas por draft y siete por cabeza). Y lo que no se ve jugando: que un
 * draft borrado a medias deje seguir, que se acabe, que se pueda borrar sin
 * tocar los drafts y que no deje nada en el {@code neo.properties} del
 * jugador.
 *
 * <p>{@code run.cmd seasoncheck}
 */
public final class SeasonCheck {

    private SeasonCheck() {
    }

    private static int passed;
    private static int failed;

    private static final String ONE = "neo-seasoncheck-1";
    private static final String TWO = "neo-seasoncheck-2";

    /** Dejar la temporada a medias, para las capturas (solo con -Dneo.dataDir). */
    private static final boolean KEEP = Boolean.getBoolean("neo.seasoncheck.keep");

    public static void run() {
        final long t0 = System.currentTimeMillis();
        final String madeBefore = NeoSettings.get("seasons.made", null);
        final String indexBefore = NeoSettings.get("seasons", null);
        borrar(ONE);
        borrar(TWO);
        DraftSeason season = null;
        try {
            checkSchedule();

            final CardEdition dom = FModel.getMagicDb().getEditions().get("DOM");
            final String spec = DraftSeason.specOf(dom);
            check("set:DOM".equals(spec), "el producto de una expansion se apunta: " + spec);
            final PackMix mix = PackMix.of(dom, 3);
            check(DraftSeason.specOf(mix).startsWith("mix:DOM,DOM,DOM"),
                    "y el de una mezcla, sobre a sobre: " + DraftSeason.specOf(mix));
            check(DraftSeason.startDraft(DraftSeason.specOf(mix)) != null,
                    "una mezcla apuntada se vuelve a abrir");

            // ---- el primer draft: crea la temporada ----
            final NeoDraft first = DraftSeason.startDraft(spec);
            check(first != null, "el producto apuntado abre sus sobres");
            if (first == null) {
                return;
            }
            final DraftSeason.Pending pending = DraftSeason.Pending.newSeason(spec, first.productName(), 2);
            check(pending.suggestedName().contains(String.valueOf(madeNumber() + 1)),
                    "el nombre propuesto lleva el numero de la temporada: " + pending.suggestedName());
            draftAll(first);
            first.save(ONE);
            season = pending.attach(ONE, first);
            check(season != null, "la temporada se crea al guardar el primer draft");
            if (season == null) {
                return;
            }
            final DraftRun run1 = DraftRun.of(ONE);
            check(run1.season() != null && season.id().equals(run1.season().id()),
                    "el draft sabe de que temporada es");
            check(season.seats().size() == 7, "siete rivales: " + season.seats().size());
            check(!run1.canChangeArena(), "con temporada no hay modo Arena ni partidas de cuatro");
            check(!season.canStartNext() && !season.isOver(), "con la tanda sin jugar no toca el siguiente draft");
            check(season.draftNumber(ONE) == 1 && season.total() == 2, "draft 1 de 2");

            // ---- la tanda: tres partidas y las cuentas ----
            final String plan = "WLWWLLW";
            for (int i = 0; i < 3; i++) {
                run1.record(plan.charAt(i) == 'W');
            }
            check("WLW".equals(season.yourResults(ONE)), "tus partidas se apuntan: " + season.yourResults(ONE));
            checkTotals(season, 3 + 3 * 3, "tras tres rondas: las tuyas y tres cruces de la IA por ronda");

            for (int i = 3; i < plan.length(); i++) {
                run1.record(plan.charAt(i) == 'W');
            }
            check(plan.equals(season.yourResults(ONE)), "la tanda entera apuntada: " + season.yourResults(ONE));
            checkTotals(season, 28, "draft acabado: 28 partidas");
            boolean seven = true;
            for (final DraftSeason.Standing s : season.standings("Tester")) {
                seven &= s.draftWins + s.draftLosses == 7 && s.wins + s.losses == 7;
            }
            check(seven, "cada jugador ha jugado siete partidas, una contra cada uno");
            checkStrongest(season);
            check(plan.equals(versus(season.standings("Tester"))),
                    "y dice a quien le has ganado en este draft: " + versus(season.standings("Tester")));
            check(sameTable(season, DraftSeason.byId(season.id())),
                    "la clasificacion se lee igual al volver a abrirla (resultados fijos)");

            final int winsBefore = run1.getWins();
            run1.restart();
            check(run1.getWins() == winsBefore, "repetir la tanda no hace nada en una temporada");
            check(season.canStartNext(), "con la tanda jugada toca el siguiente draft");

            // ---- el segundo: los mismos rivales ----
            final NeoDraft second = season.startNext();
            check(second != null, "el siguiente draft abre los mismos sobres");
            if (second == null) {
                return;
            }
            check(names(second.seats()).equals(names(season.seats())),
                    "con los mismos rivales en los mismos asientos: " + names(second.seats()));
            draftAll(second);
            second.save(TWO);
            final DraftSeason again = DraftSeason.Pending.next(season).attach(TWO, second);
            check(again != null && again.id().equals(season.id()) && season.draftNumber(TWO) == 2,
                    "el segundo draft entra en la misma temporada");
            check(names(DraftRun.of(TWO).seats()).equals(names(season.seats())),
                    "y el evento guarda esos asientos (son los de la partida)");
            DraftRun.of(TWO).record(true);
            checkTotals(season, 28 + 4, "la primera ronda del segundo draft suma a la temporada");
            boolean draftCols = true;
            for (final DraftSeason.Standing s : season.standings("Tester")) {
                draftCols &= s.draftWins + s.draftLosses == 1;
            }
            check("W......".equals(versus(season.standings("Tester"))),
                    "el que ganaste en el draft anterior vuelve a cero: " + versus(season.standings("Tester")));
            check(draftCols, "y la columna del draft en curso cuenta solo ese draft");
            if (KEEP) {
                // Para capturar las pantallas: la temporada se queda a medias.
                DraftRun.of(TWO).makeCurrent();
                ok("(se deja la temporada a medias: -Dneo.seasoncheck.keep)");
                return;
            }

            // ---- un draft borrado a medias ----
            DraftRun.of(TWO).discard();
            check(season.currentDone(), "borrado a medias, el draft se da por acabado");
            checkTotals(season, 56, "lo que no jugaste cuenta como derrota y la IA juega lo suyo");
            final DraftSeason.Standing me = season.standingOf(-1, "Tester");
            check(me != null && me.wins == 5 && me.losses == 9, "tus 4-3 y 1-6: "
                    + (me == null ? "?" : me.wins + "-" + me.losses));
            check(season.isOver() && !season.canStartNext(), "dos drafts de dos: temporada terminada");
            check(!season.leaders("Tester").isEmpty() && season.leaders("Tester").get(0).position == 1,
                    "y tiene campeon: " + season.leaders("Tester").get(0).name);
        } catch (final RuntimeException e) {
            e.printStackTrace();
            fail("ha reventado: " + e);
        } finally {
            if (KEEP && season != null && !season.isOver()) {
                System.out.printf(Locale.ROOT, "%n  %d bien, %d mal  (se queda guardada)%n", passed, failed);
                return;
            }
            // ---- borrar: la temporada se va, los drafts se quedan ----
            if (season != null) {
                final String id = season.id();
                season.delete();
                check(DraftSeason.byId(id) == null && DraftSeason.ofEvent(ONE) == null,
                        "borrar la temporada la quita del todo");
                final DraftRun alone = DraftRun.of(ONE);
                check(alone.getDeck() != null, "y el draft se queda, como draft normal");
                checkAlone(alone);
            }
            borrar(ONE);
            borrar(TWO);
            NeoSettings.set("seasons.made", madeBefore);
            NeoSettings.set("seasons", indexBefore);
            NeoSettings.save();
        }
        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal  (%ds)%n", passed, failed,
                (System.currentTimeMillis() - t0) / 1000);
    }

    /** Las rondas: en siete, cada par de rivales una vez y nadie dos veces por ronda. */
    private static void checkSchedule() {
        final int n = 7;
        final Set<String> seen = new HashSet<>();
        boolean clean = true;
        for (int r = 0; r < n; r++) {
            final Set<Integer> busy = new HashSet<>();
            busy.add(r); // el que juega contigo
            for (final int[] p : DraftSeason.botPairs(r, n)) {
                clean &= busy.add(p[0]) && busy.add(p[1]);
                clean &= seen.add(Math.min(p[0], p[1]) + "-" + Math.max(p[0], p[1]));
            }
            clean &= busy.size() == n;
        }
        check(clean && seen.size() == 21, "el calendario: 21 cruces, cada uno una vez, todos juegan cada ronda");
    }

    private static void checkTotals(final DraftSeason season, final int games, final String what) {
        int w = 0;
        int l = 0;
        for (final DraftSeason.Standing s : season.standings("Tester")) {
            w += s.wins;
            l += s.losses;
        }
        check(w == games && l == games, what + " (" + w + " victorias, " + l + " derrotas)");
    }

    /** El de mazo mas fuerte gana a los otros seis. */
    private static void checkStrongest(final DraftSeason season) {
        int best = -1;
        double bestPower = -1;
        boolean tie = false;
        final List<forge.deck.Deck> decks = DraftRun.of(ONE).opponents();
        final String[] power = DraftSeason.measure(decks).split(",");
        for (int i = 0; i < power.length; i++) {
            final double p = Double.parseDouble(power[i]);
            if (p > bestPower) {
                bestPower = p;
                best = i;
                tie = false;
            } else if (p == bestPower) {
                tie = true;
            }
        }
        if (tie || best < 0) {
            ok("(sin un mazo mas fuerte claro: la moneda fija decide)");
            return;
        }
        int beaten = 0;
        for (int other = 0; other < power.length; other++) {
            if (other != best && season.botWinner(0, best, other) == best) {
                beaten++;
            }
        }
        check(beaten == power.length - 1, "el mazo mas fuerte (" + season.seats().get(best).name
                + ", " + bestPower + ") gana a los otros " + beaten);
    }

    /** Un draft SUELTO tiene su clasificacion, y se va con lo suyo. */
    private static void checkAlone(final DraftRun run) {
        check(!run.product().isBlank(), "sabe de que eran los sobres: " + run.product());
        final List<DraftSeason.Standing> table = run.standings("Tester");
        int w = 0;
        int l = 0;
        for (final DraftSeason.Standing s : table) {
            w += s.draftWins;
            l += s.draftLosses;
        }
        check(table.size() == 8 && w == 28 && l == 28, "un draft suelto tiene su clasificacion: " + w + "-" + l);
        check("WLWWLLW".equals(versus(table)), "con a quien le ganaste: " + versus(table));
        run.restart();
        run.record(false);
        final List<DraftSeason.Standing> again = run.standings("Tester");
        check("L......".equals(versus(again)), "repetir la tanda la empieza de cero: " + versus(again));
        run.restart();
        run.setArena(true);
        check(run.standings("Tester").isEmpty(), "en modo Arena no hay clasificacion");
        run.setArena(false);
        // Uno de antes de apuntar los resultados, con victorias y derrotas: no se inventa.
        run.record(true);
        run.record(false);
        NeoSettings.set("draft." + ONE + ".results", null);
        check(run.standings("Tester").isEmpty(), "si no se sabe el orden de lo jugado, no se ensenya");
        run.discard();
        check(NeoSettings.get("draft." + ONE + ".power", null) == null
                && NeoSettings.get("draft." + ONE + ".product", null) == null, "borrado, no deja nada apuntado");
    }

    /** "WL....." por asiento: lo que te paso con cada rival en el draft en curso. */
    private static String versus(final List<DraftSeason.Standing> table) {
        final char[] out = new char[7];
        for (final DraftSeason.Standing s : table) {
            if (!s.isYou()) {
                out[s.bot] = s.versusYou > 0 ? 'W' : s.versusYou < 0 ? 'L' : '.';
            }
        }
        return new String(out);
    }

    private static boolean sameTable(final DraftSeason a, final DraftSeason b) {
        if (b == null) {
            return false;
        }
        return describe(a).equals(describe(b));
    }

    private static String describe(final DraftSeason s) {
        final StringBuilder sb = new StringBuilder();
        for (final DraftSeason.Standing x : s.standings("Tester")) {
            sb.append(x.name).append(':').append(x.wins).append('-').append(x.losses).append(';');
        }
        return sb.toString();
    }

    private static List<String> names(final List<DraftSeats.Seat> seats) {
        final List<String> out = new ArrayList<>();
        for (final DraftSeats.Seat s : seats) {
            out.add(s.name);
        }
        return out;
    }

    private static void draftAll(final NeoDraft draft) {
        int guard = 0;
        while (!draft.isDone() && guard++ < 200) {
            final List<PaperCard> pack = draft.currentCards();
            if (pack.isEmpty()) {
                break;
            }
            draft.pick(pack.get(0));
        }
    }

    private static int madeNumber() {
        return NeoSettings.getInt("seasons.made", 0);
    }

    private static void borrar(final String name) {
        if (DraftRun.of(name).getDeck() != null) {
            DraftRun.of(name).discard();
        }
        for (final String field : new String[] {"split", "arena", "wins", "losses", "seats", "season", "pods", "label", "product", "results", "power"}) {
            NeoSettings.set("draft." + name + "." + field, null);
        }
        NeoSettings.save();
    }

    private static void check(final boolean good, final String msg) {
        if (good) {
            ok(msg);
        } else {
            fail(msg);
        }
    }

    private static void ok(final String msg) {
        passed++;
        System.out.println("  [OK]   " + msg);
    }

    private static void fail(final String msg) {
        failed++;
        System.out.println("  [MAL]  " + msg);
    }
}
