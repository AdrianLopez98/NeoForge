package forge.neo.stats;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** The games of one deck, through all its names and versions. */
public final class DeckStats {

    /** The deck as it was between two changes. */
    public static final class Version {
        public final String fingerprint;
        public final Tally tally = new Tally();
        /** Index in {@link DeckStats#games} of its first game. */
        public final int firstGame;
        /** Against the version before: "+Card" and "-Card" with copies. Empty in the first one. */
        public final List<String> added = new ArrayList<>();
        public final List<String> removed = new ArrayList<>();
        final Map<String, Integer> cards;

        Version(final GameLog g, final int firstGame) {
            this.fingerprint = g.deck.version;
            this.firstGame = firstGame;
            this.cards = g.deck.cards;
        }
    }

    public final String id;
    /** Oldest first. */
    public final List<GameLog> games = new ArrayList<>();
    public final Tally tally = new Tally();
    public final Tally onThePlay = new Tally();
    public final Tally onTheDraw = new Tally();
    public final List<Version> versions = new ArrayList<>();

    private DeckStats(final String id) {
        this.id = id;
    }

    /** Its latest name. */
    public String name() {
        return games.get(games.size() - 1).deck.name;
    }

    public List<String> commanders() {
        return games.get(games.size() - 1).deck.commanders;
    }

    public GameLog last() {
        return games.get(games.size() - 1);
    }

    /** Most played first. */
    public static List<DeckStats> of(final Collection<GameLog> games) {
        final Map<String, DeckStats> all = new LinkedHashMap<>();
        for (final GameLog g : games) {
            final DeckStats d = all.computeIfAbsent(g.deck.id, DeckStats::new);
            // The version of a guessed deck is today's list, not the one played.
            if (!g.deck.guessed && !g.deck.version.isEmpty()
                    && (d.versions.isEmpty()
                    || !d.versions.get(d.versions.size() - 1).fingerprint.equals(g.deck.version))) {
                final Version v = new Version(g, d.games.size());
                if (!d.versions.isEmpty()) {
                    diff(d.versions.get(d.versions.size() - 1).cards, v);
                }
                d.versions.add(v);
            }
            d.games.add(g);
            d.tally.add(g);
            if (!g.deck.guessed && !d.versions.isEmpty()) {
                d.versions.get(d.versions.size() - 1).tally.add(g);
            }
            final GameLog.Seat me = g.mySeat();
            if (g.detailed && me != null) {
                (me.first ? d.onThePlay : d.onTheDraw).add(g);
            }
        }
        final List<DeckStats> out = new ArrayList<>(all.values());
        out.sort(Comparator.comparingInt((DeckStats d) -> d.tally.games()).reversed()
                .thenComparing(d -> d.name().toLowerCase(java.util.Locale.ROOT)));
        return out;
    }

    private static void diff(final Map<String, Integer> before, final Version now) {
        final Set<String> names = new TreeSet<>(before.keySet());
        names.addAll(now.cards.keySet());
        for (final String n : names) {
            final int change = now.cards.getOrDefault(n, 0) - before.getOrDefault(n, 0);
            if (change > 0) {
                now.added.add(change == 1 ? n : change + " " + n);
            } else if (change < 0) {
                now.removed.add(change == -1 ? n : -change + " " + n);
            }
        }
    }

    /** Games with at least one mulligan, 0..1. */
    public double mulliganRate() {
        int n = 0;
        int all = 0;
        for (final GameLog g : games) {
            if (g.detailed) {
                all++;
                n += g.mulligans > 0 ? 1 : 0;
            }
        }
        return all == 0 ? 0 : n / (double) all;
    }

    /** Average lands in the hands you kept, or -1. */
    public double landsKept() {
        int lands = 0;
        int hands = 0;
        for (final GameLog g : games) {
            final Set<String> land = new HashSet<>(g.deck.lands);
            boolean any = false;
            for (final GameLog.Event e : g.events) {
                if (e.k == GameLog.Kind.OPENING) {
                    any = true;
                    lands += land.contains(e.c) ? 1 : 0;
                }
            }
            hands += any ? 1 : 0;
        }
        return hands == 0 ? -1 : lands / (double) hands;
    }

    /** Average lands played by the end of your turn {@code turn}, over the games that got that far; -1 if none. */
    public double landsBy(final int turn) {
        int lands = 0;
        int n = 0;
        for (final GameLog g : games) {
            if (!g.detailed || g.myTurns < turn) {
                continue;
            }
            n++;
            final TurnOrder order = TurnOrder.of(g);
            for (final GameLog.Event e : g.events) {
                if (e.k == GameLog.Kind.LAND && e.p == g.me && order.round(e.t) <= turn) {
                    lands++;
                }
            }
        }
        return n == 0 ? -1 : lands / (double) n;
    }

    /** Average casts of its commander per game; -1 without commander. */
    public double commanderCasts() {
        int casts = 0;
        int n = 0;
        for (final GameLog g : games) {
            if (!g.detailed || g.deck.commanders.isEmpty()) {
                continue;
            }
            n++;
            for (final GameLog.Event e : g.events) {
                if (e.k == GameLog.Kind.CAST && e.p == g.me && g.deck.commanders.contains(e.c)) {
                    casts++;
                }
            }
        }
        return n == 0 ? -1 : casts / (double) n;
    }

    /** Against which commander or deck, most faced first; those not known are left out. A game counts for each opponent. */
    public Map<String, Tally> matchups() {
        return matchups(games);
    }

    public static Map<String, Tally> matchups(final Collection<GameLog> games) {
        return faced(games, s -> !s.commanders.isEmpty() || s.knowsDeck());
    }

    /** The commanders you played against. */
    public static Map<String, Tally> commandersFaced(final Collection<GameLog> games) {
        return faced(games, s -> !s.commanders.isEmpty());
    }

    /** The decks you played against where there are no commanders; only those known. */
    public static Map<String, Tally> decksFaced(final Collection<GameLog> games) {
        return faced(games, s -> s.commanders.isEmpty() && s.knowsDeck());
    }

    private static String facing(final GameLog.Seat s) {
        return s.commanders.isEmpty() ? s.deck : s.label();
    }

    private static Map<String, Tally> faced(final Collection<GameLog> games,
                                            final java.util.function.Predicate<GameLog.Seat> which) {
        final Map<String, Tally> all = new LinkedHashMap<>();
        for (final GameLog g : games) {
            final Set<String> met = new HashSet<>();
            for (final GameLog.Seat s : g.opponents()) {
                if (which.test(s) && met.add(facing(s))) {
                    all.computeIfAbsent(facing(s), k -> new Tally()).add(g);
                }
            }
        }
        final Map<String, Tally> out = new LinkedHashMap<>();
        all.entrySet().stream()
                .sorted((a, b) -> b.getValue().games() - a.getValue().games())
                .forEach(e -> out.put(e.getKey(), e.getValue()));
        return out;
    }
}
