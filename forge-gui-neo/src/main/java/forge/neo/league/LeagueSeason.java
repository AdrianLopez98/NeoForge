package forge.neo.league;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * <b>Una temporada</b>: quien esta en cada liga, contra quien juega cada dia, como
 * ha quedado todo y quien sube y quien baja. Son cuentas y nada mas: no sabe de
 * mazos, ni de pantallas, ni de donde se guarda.
 *
 * <p>Los competidores son numeros. El 0 eres tu ({@link #YOU}); del 1 al 47, los
 * rivales ({@link LeagueRival}).
 */
public final class LeagueSeason {

    /** De Bronce a Leyenda. */
    public static final int DIVISIONS = 6;
    /** Cuantos por liga: ocho dan siete jornadas, una contra cada uno. */
    public static final int SEATS = 8;
    public static final int DAYS = SEATS - 1;
    public static final int GAMES = SEATS / 2;
    /** Las siete jornadas y las dos rondas de la promocion. */
    public static final int ROUNDS = DAYS + 2;
    /** El segundo de los que suben sale de la promocion: del 2 al 5. */
    private static final int LAST_PLAY_UP = 5;

    /** Las eliminatorias de una liga, por el orden en que se guardan. */
    private static final int SEMI_A = 0;
    private static final int SEMI_B = 1;
    private static final int STAY = 2;
    private static final int FINAL = 3;
    private static final int TIES = 4;

    public static final int YOU = 0;

    static final int POINTS_WIN = 3;
    static final int POINTS_DRAW = 1;

    /** Un partido: quien, contra quien, y como ha quedado (-1 = sin jugar). */
    public record Fixture(int division, int day, int game, int home, int away, int homeGames, int awayGames) {

        public boolean played() {
            return homeGames >= 0;
        }

        public boolean has(final int id) {
            return home == id || away == id;
        }

        public int other(final int id) {
            return home == id ? away : home;
        }

        /** Una eliminatoria de la promocion, y no un partido de liga: siempre al mejor de tres. */
        public boolean playoff() {
            return day >= DAYS;
        }

        /** La que decide quien sube. */
        public boolean isFinal() {
            return playoff() && game == FINAL;
        }

        /** La de abajo: el que pierde baja. */
        public boolean toStay() {
            return playoff() && game == STAY;
        }

        /**
         * El que pasa una eliminatoria, o -1 si no se ha jugado. En empate, el de casa,
         * que es siempre el que quedo mejor en la tabla: alguien tiene que pasar.
         */
        public int through() {
            return !played() ? -1 : winner() < 0 ? home : winner();
        }

        /** El que ha ganado, o -1 si han empatado o no se ha jugado. */
        public int winner() {
            return !played() || homeGames == awayGames ? -1 : homeGames > awayGames ? home : away;
        }

        /** Las partidas que ha ganado {@code id}. */
        public int gamesOf(final int id) {
            return home == id ? homeGames : awayGames;
        }
    }

    /** Una fila de la clasificacion. */
    public static final class Row {
        public final int id;
        public int played;
        public int won;
        public int drawn;
        public int lost;
        public int gamesFor;
        public int gamesAgainst;
        /** Lo que suman los rivales a los que ha ganado: ganar a los buenos vale mas en un empate. */
        int beaten;
        int direct;
        final int order;

        Row(final int id, final int order) {
            this.id = id;
            this.order = order;
        }

        public int points() {
            return won * POINTS_WIN + drawn * POINTS_DRAW;
        }

        public int difference() {
            return gamesFor - gamesAgainst;
        }
    }

    /** Que le pasa a cada uno al acabar la temporada. */
    public enum Fate {
        UP, STAYS, DOWN,
        /** Aun le queda algo por jugar. */
        OPEN
    }

    /** Lo que significa un puesto de la tabla. */
    public enum Zone {
        NONE, CHAMPION, UP, PLAY_UP, PLAY_DOWN, DOWN
    }

    /** {@code seats[liga]}: los ocho, en el orden en que quedaron la temporada pasada. */
    private final int[][] seats;
    /** Por liga, en que orden se sientan para el calendario (sorteado). */
    private final int[][] draw;
    /** {@code [liga][jornada][partido]}: 10 * local + visitante, o -1. */
    private final int[][][] results;
    /** {@code [liga][eliminatoria]}, igual. Quien las juega no se guarda: sale de la tabla. */
    private final int[][] playoffs = new int[DIVISIONS][TIES];

    /** Una temporada nueva, con el calendario sorteado por esa semilla. */
    public LeagueSeason(final int[][] seats, final long seed) {
        this.seats = seats;
        this.draw = new int[DIVISIONS][];
        this.results = new int[DIVISIONS][DAYS][GAMES];
        final Random rnd = new Random(seed);
        for (int d = 0; d < DIVISIONS; d++) {
            final List<Integer> order = new ArrayList<>();
            for (final int id : seats[d]) {
                order.add(id);
            }
            Collections.shuffle(order, rnd);
            draw[d] = order.stream().mapToInt(Integer::intValue).toArray();
            for (final int[] day : results[d]) {
                Arrays.fill(day, -1);
            }
            Arrays.fill(playoffs[d], -1);
        }
    }

    // ------------------------------------------------------------------
    //  Quien juega
    // ------------------------------------------------------------------

    public int[] members(final int division) {
        return seats[division].clone();
    }

    /** En que liga esta, o -1. */
    public int divisionOf(final int id) {
        for (int d = 0; d < DIVISIONS; d++) {
            for (final int s : seats[d]) {
                if (s == id) {
                    return d;
                }
            }
        }
        return -1;
    }

    /**
     * Los cuatro partidos de una jornada. Es el metodo del circulo: uno se queda
     * quieto y los otros siete giran, y en siete vueltas todos han jugado con
     * todos una sola vez. Detras de la septima vienen las dos rondas de la promocion.
     */
    public List<Fixture> day(final int division, final int day) {
        if (day >= DAYS) {
            return ties(division, day);
        }
        final List<Fixture> out = new ArrayList<>(GAMES);
        final int n = SEATS - 1;
        for (int g = 0; g < GAMES; g++) {
            final int a = g == 0 ? draw[division][day] : draw[division][(day + g) % n];
            final int b = g == 0 ? draw[division][n] : draw[division][(day - g + n) % n];
            final int r = results[division][day][g];
            out.add(new Fixture(division, day, g, a, b, r < 0 ? -1 : r / 10, r < 0 ? -1 : r % 10));
        }
        return out;
    }

    /**
     * Las eliminatorias de esa ronda. En la primera, el segundo contra el quinto y el
     * tercero contra el cuarto, y el sexto contra el septimo por no bajar; en la
     * segunda, la final. De Leyenda no se sube y de Bronce no se baja, asi que ahi
     * falta esa mitad. Vacia mientras no se sepa quien juega.
     */
    private List<Fixture> ties(final int division, final int round) {
        final List<Fixture> out = new ArrayList<>(3);
        if (!leagueOver(division)) {
            return out;
        }
        final List<Row> t = table(division);
        final boolean canGoUp = division < DIVISIONS - 1;
        if (round == DAYS) {
            if (canGoUp) {
                out.add(tie(division, round, SEMI_A, t.get(1).id, t.get(4).id));
                out.add(tie(division, round, SEMI_B, t.get(2).id, t.get(3).id));
            }
            if (division > 0) {
                out.add(tie(division, round, STAY, t.get(5).id, t.get(6).id));
            }
        } else if (round == DAYS + 1 && canGoUp) {
            final int a = tie(division, DAYS, SEMI_A, t.get(1).id, t.get(4).id).through();
            final int b = tie(division, DAYS, SEMI_B, t.get(2).id, t.get(3).id).through();
            if (a >= 0 && b >= 0) {
                // En casa, el que quedo mejor: solo puede ser el quinto si ha ganado al segundo.
                out.add(a == t.get(4).id ? tie(division, round, FINAL, b, a) : tie(division, round, FINAL, a, b));
            }
        }
        return out;
    }

    private Fixture tie(final int division, final int round, final int which, final int home, final int away) {
        final int r = playoffs[division][which];
        return new Fixture(division, round, which, home, away, r < 0 ? -1 : r / 10, r < 0 ? -1 : r % 10);
    }

    /** Si en esa liga ya se han jugado las siete jornadas. */
    private boolean leagueOver(final int division) {
        for (final int[] day : results[division]) {
            for (final int r : day) {
                if (r < 0) {
                    return false;
                }
            }
        }
        return true;
    }

    /** El partido de ese competidor ese dia, o null si no juega. */
    public Fixture matchOf(final int id, final int day) {
        final int d = divisionOf(id);
        if (d < 0 || day < 0 || day >= ROUNDS) {
            return null;
        }
        for (final Fixture f : day(d, day)) {
            if (f.has(id)) {
                return f;
            }
        }
        return null;
    }

    /** Sus siete partidos de liga, por orden. */
    public List<Fixture> calendarOf(final int id) {
        final List<Fixture> out = new ArrayList<>();
        for (int day = 0; day < DAYS; day++) {
            final Fixture f = matchOf(id, day);
            if (f != null) {
                out.add(f);
            }
        }
        return out;
    }

    /** Apunta un resultado. El primero manda: no se puede repetir un partido jugado. */
    public boolean record(final Fixture f, final int homeGames, final int awayGames) {
        final int[] where = f.playoff() ? playoffs[f.division()] : results[f.division()][f.day()];
        if (where[f.game()] >= 0) {
            return false;
        }
        where[f.game()] = Math.min(9, homeGames) * 10 + Math.min(9, awayGames);
        return true;
    }

    // ------------------------------------------------------------------
    //  La clasificacion
    // ------------------------------------------------------------------

    public List<Row> table(final int division) {
        return table(division, DAYS);
    }

    /**
     * La clasificacion contando solo las {@code days} primeras jornadas. A igualdad
     * de puntos: lo que hicieron entre ellos, la diferencia de partidas, los puntos
     * de aquellos a los que ganaron y, si ni con esas, como quedaron el anyo pasado.
     * La promocion no cuenta aqui.
     */
    public List<Row> table(final int division, final int days) {
        final Map<Integer, Row> rows = new LinkedHashMap<>();
        for (int i = 0; i < SEATS; i++) {
            rows.put(seats[division][i], new Row(seats[division][i], i));
        }
        final List<Fixture> played = new ArrayList<>();
        for (int day = 0; day < Math.min(days, DAYS); day++) {
            for (final Fixture f : day(division, day)) {
                if (f.played()) {
                    played.add(f);
                    add(rows.get(f.home()), f.homeGames(), f.awayGames());
                    add(rows.get(f.away()), f.awayGames(), f.homeGames());
                }
            }
        }
        final Map<Integer, Integer> points = new HashMap<>();
        rows.values().forEach(r -> points.put(r.id, r.points()));
        for (final Fixture f : played) {
            final int w = f.winner();
            if (w >= 0) {
                rows.get(w).beaten += points.get(f.other(w));
            }
            if (points.get(f.home()).equals(points.get(f.away()))) {
                if (w >= 0) {
                    rows.get(w).direct += POINTS_WIN;
                } else {
                    rows.get(f.home()).direct += POINTS_DRAW;
                    rows.get(f.away()).direct += POINTS_DRAW;
                }
            }
        }
        final List<Row> out = new ArrayList<>(rows.values());
        out.sort((a, b) -> {
            final int[] x = {a.points(), a.direct, a.difference(), a.beaten, -a.order};
            final int[] y = {b.points(), b.direct, b.difference(), b.beaten, -b.order};
            for (int i = 0; i < x.length; i++) {
                if (x[i] != y[i]) {
                    return Integer.compare(y[i], x[i]);
                }
            }
            return 0;
        });
        return out;
    }

    private static void add(final Row r, final int mine, final int theirs) {
        r.played++;
        r.gamesFor += mine;
        r.gamesAgainst += theirs;
        if (mine > theirs) {
            r.won++;
        } else if (mine < theirs) {
            r.lost++;
        } else {
            r.drawn++;
        }
    }

    /** El puesto (desde 1) de ese competidor en su liga. */
    public int positionOf(final int id, final int days) {
        final List<Row> t = table(divisionOf(id), days);
        for (int i = 0; i < t.size(); i++) {
            if (t.get(i).id == id) {
                return i + 1;
            }
        }
        return 0;
    }

    /** Lo que se juega quien acabe en ese puesto. En Leyenda no se sube y de Bronce no se baja. */
    public static Zone zone(final int division, final int position) {
        final boolean top = division == DIVISIONS - 1;
        if (position == 1) {
            return top ? Zone.CHAMPION : Zone.UP;
        }
        if (position <= LAST_PLAY_UP) {
            return top ? Zone.NONE : Zone.PLAY_UP;
        }
        return division == 0 ? Zone.NONE : position == SEATS ? Zone.DOWN : Zone.PLAY_DOWN;
    }

    /** Lo mismo, pero en cuanto se sabe como ha acabado el que esta ahi, lo que le ha pasado. */
    public Zone zoneOf(final int division, final int position, final int id) {
        final Zone z = zone(division, position);
        if (z == Zone.CHAMPION) {
            return z;
        }
        switch (fate(id)) {
            case UP:
                return Zone.UP;
            case DOWN:
                return Zone.DOWN;
            case STAYS:
                return Zone.NONE;
            default:
                return z;
        }
    }

    /**
     * Si sube, si baja o si se queda. El primero sube y el ultimo baja sin jugar nada
     * mas; los otros dos sitios salen de la promocion. Siempre suben dos y bajan dos.
     */
    public Fate fate(final int id) {
        final int d = divisionOf(id);
        if (d < 0 || !leagueOver(d)) {
            return Fate.OPEN;
        }
        switch (zone(d, positionOf(id, DAYS))) {
            case UP:
                return Fate.UP;
            case DOWN:
                return Fate.DOWN;
            case PLAY_DOWN: {
                final int won = matchOf(id, DAYS).through();
                return won < 0 ? Fate.OPEN : won == id ? Fate.STAYS : Fate.DOWN;
            }
            case PLAY_UP: {
                final int semi = matchOf(id, DAYS).through();
                if (semi >= 0 && semi != id) {
                    return Fate.STAYS;
                }
                final Fixture last = matchOf(id, DAYS + 1);
                return last == null || !last.played() ? Fate.OPEN : last.through() == id ? Fate.UP : Fate.STAYS;
            }
            default:
                return Fate.STAYS;
        }
    }

    /** Si ya se sabe todo: quien sube y quien baja en las seis. */
    public boolean complete() {
        for (final int[] division : seats) {
            for (final int id : division) {
                if (fate(id) == Fate.OPEN) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Quien juega en cada liga la temporada que viene: los que bajan de arriba, los
     * que se quedan y los que suben de abajo, en ese orden.
     */
    public int[][] nextSeats() {
        final List<List<Integer>> next = new ArrayList<>();
        for (int d = 0; d < DIVISIONS; d++) {
            next.add(new ArrayList<>());
        }
        for (int pass = 0; pass < 3; pass++) {
            for (int d = 0; d < DIVISIONS; d++) {
                final List<Row> t = table(d);
                for (int i = 0; i < t.size(); i++) {
                    final Fate fate = fate(t.get(i).id);
                    final int move = fate == Fate.UP ? 1 : fate == Fate.DOWN ? -1 : 0;
                    if (move == pass - 1) {
                        next.get(d + move).add(t.get(i).id);
                    }
                }
            }
        }
        final int[][] out = new int[DIVISIONS][];
        for (int d = 0; d < DIVISIONS; d++) {
            out[d] = next.get(d).stream().mapToInt(Integer::intValue).toArray();
        }
        return out;
    }

    // ------------------------------------------------------------------
    //  Guardar
    // ------------------------------------------------------------------

    void write(final Map<String, String> to) {
        for (int d = 0; d < DIVISIONS; d++) {
            to.put("season.seats." + d, join(seats[d]));
            to.put("season.draw." + d, join(draw[d]));
            final StringBuilder sb = new StringBuilder();
            for (final int[] day : results[d]) {
                for (final int r : day) {
                    sb.append(r < 0 ? "--" : String.valueOf((char) ('0' + r / 10)) + (char) ('0' + r % 10));
                }
            }
            to.put("season.results." + d, sb.toString());
            to.put("season.playoffs." + d, join(playoffs[d]));
        }
    }

    static LeagueSeason read(final Map<String, String> from) {
        final int[][] seats = new int[DIVISIONS][];
        for (int d = 0; d < DIVISIONS; d++) {
            seats[d] = split(from.get("season.seats." + d));
        }
        final LeagueSeason s = new LeagueSeason(seats, 0);
        for (int d = 0; d < DIVISIONS; d++) {
            s.draw[d] = split(from.get("season.draw." + d));
            final String all = from.get("season.results." + d);
            for (int i = 0; i + 1 < all.length() && i / 2 < DAYS * GAMES; i += 2) {
                s.results[d][i / 2 / GAMES][i / 2 % GAMES] =
                        all.charAt(i) == '-' ? -1 : (all.charAt(i) - '0') * 10 + all.charAt(i + 1) - '0';
            }
            final int[] ties = split(from.get("season.playoffs." + d));
            System.arraycopy(ties, 0, s.playoffs[d], 0, Math.min(TIES, ties.length));
        }
        return s;
    }

    static String join(final int[] a) {
        final StringBuilder sb = new StringBuilder();
        for (final int v : a) {
            sb.append(sb.length() == 0 ? "" : ",").append(v);
        }
        return sb.toString();
    }

    static int[] split(final String s) {
        return s == null || s.isEmpty() ? new int[0]
                : Arrays.stream(s.split(",")).mapToInt(Integer::parseInt).toArray();
    }
}
